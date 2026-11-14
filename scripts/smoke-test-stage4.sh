#!/usr/bin/env bash
# Stage 4 smoke test - run while Keycloak, finance-gl (8102), horse-registry (8103), racing-participants (8104)
# and racing-operations (8105) are up and database/sql/26_stage4.sql has been applied.
# Checks: health, meetings + race card API, live cross-service entry checks (racing -> horse registry and
# participants with svc-racing client credentials), database guards, and the RACING outbox relay.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
RACING=${RACING:-http://localhost:8105}
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" -N -B)
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
pass=0; fail=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1 (expected $3, got $2)"; fail=$((fail+1)); fi; }
token() { curl -s -d grant_type=client_credentials -d client_id="$1" -d client_secret="$1-secret" "$KC/token" \
          | python3 -c 'import sys,json; print(json.load(sys.stdin).get("access_token",""))'; }
json() { python3 -c "import sys,json; d=json.load(sys.stdin); print($1)" 2>/dev/null || echo "no-json"; }
get() { curl -s -H "Authorization: Bearer $READ" "$1"; }
sql() { "${MYSQL[@]}" -e "$1"; }

READ=$(token svc-chatbot)
ENTITY=$(sql "SELECT id FROM enterprise_core.legal_entity WHERE code='RSTC'")
MEETING=$(sql "SELECT MIN(id) FROM racing_operations.race_meeting WHERE meeting_date >= CURDATE() AND status <> 'CANCELLED'")
R1=$(sql "SELECT id FROM racing_operations.race WHERE meeting_id=$MEETING AND race_no=1")
R2=$(sql "SELECT id FROM racing_operations.race WHERE meeting_id=$MEETING AND race_no=2")
THUNDER=$(sql "SELECT id FROM horse_registry.horse WHERE registration_no='RSTC-H-0003'")
ROSE=$(sql "SELECT id FROM horse_registry.horse WHERE registration_no='RSTC-H-0002'")
SOFIA=$(sql "SELECT id FROM enterprise_core.party WHERE external_ref='JKY-0001'")
HANNAH=$(sql "SELECT id FROM enterprise_core.party WHERE external_ref='TRN-0001'")
echo "      meeting id $MEETING, races R1=$R1 R2=$R2"

check "racing-operations health"                 "$(curl -s -o /dev/null -w '%{http_code}' $RACING/actuator/health)" 200
check "racing API without token          -> 401" "$(curl -s -o /dev/null -w '%{http_code}' $RACING/api/v1/meetings)" 401
check "upcoming meetings listed (SVC_READ)"      "$(get "$RACING/api/v1/meetings" | json "any(m['id'] == $MEETING for m in d)")" True
check "race card has 3 races"                    "$(get "$RACING/api/v1/meetings/$MEETING/race-card" | json 'len(d["races"])')" 3
check "Thunder Road runs in R3"                  "$(get "$RACING/api/v1/meetings/$MEETING/race-card" | json "any(r['horse'] == 'Thunder Road' for x in d['races'] for r in x['runners'])")" True

# live entry checks: racing -> horse registry (eligibility, ownership) and participants (trainer, licences)
CHECK=$(get "$RACING/api/v1/races/$R2/entry-check?horseId=$ROSE&jockeyId=$SOFIA")
check "Midnight Rose + Sofia accepted for R2"    "$(echo "$CHECK" | json 'd["eligible"]')" True
check "trainer resolved from participants"       "$(echo "$CHECK" | json 'd["trainer"]')" "Hannah Whitfield"
check "Thunder Road refused in R1 (runs in R3)"  "$(get "$RACING/api/v1/races/$R1/entry-check?horseId=$THUNDER" | json "any('one run per race day' in p for p in d['problems'])")" True
check "Hannah refused as jockey (no licence)"    "$(get "$RACING/api/v1/races/$R2/entry-check?horseId=$ROSE&jockeyId=$HANNAH" | json "any('JOCKEY licence' in p for p in d['problems'])")" True
TMPREG="SMOKE4-$(date +%s)"
sql "INSERT INTO horse_registry.horse (registration_no, registered_name, sex, breed, status, created_by, updated_by) VALUES ('$TMPREG', 'Smoke Test Runner', 'GELDING', 'THOROUGHBRED', 'PENDING', 'smoke-test', 'smoke-test')"
TMPHORSE=$(sql "SELECT id FROM horse_registry.horse WHERE registration_no='$TMPREG'")
check "PENDING horse refused by horse registry"  "$(get "$RACING/api/v1/races/$R2/entry-check?horseId=$TMPHORSE" | json "any('Horse is PENDING' in p for p in d['problems'])")" True
sql "DELETE FROM horse_registry.horse WHERE id = $TMPHORSE"

# database guards (26_stage4.sql)
OUT=$(sql "INSERT INTO racing_operations.race_meeting (venue_id, meeting_code, meeting_date) SELECT venue_id, 'SMOKE-DUP', meeting_date FROM racing_operations.race_meeting WHERE id=$MEETING" 2>&1)
check "DB guard: second meeting same venue/day"  "$(echo "$OUT" | grep -c 'already has a race meeting')" 1
OUT=$(sql "INSERT INTO racing_operations.race (meeting_id, race_no, race_name, scheduled_start, distance_m, surface) SELECT meeting_id, 99, 'Smoke', scheduled_start, 1000, 'TURF' FROM racing_operations.race WHERE id=$R1" 2>&1)
check "DB guard: two races at the same time"     "$(echo "$OUT" | grep -c 'starts at the same time')" 1
OUT=$(sql "INSERT INTO racing_operations.race_entry (race_id, horse_id) VALUES ($R1, $THUNDER)" 2>&1)
check "DB guard: horse twice on one race day"    "$(echo "$OUT" | grep -c 'already has an entry on this race day')" 1

# RACING outbox relay (posting rule RACING / PURSE_COMMITMENT seeded by 26)
REF="SMOKE4-$(date +%s)"
sql "INSERT INTO integration.accounting_event_outbox (event_uuid, entity_id, source_module, event_code, source_reference, event_date, currency, amount, description, created_by, updated_by) VALUES (UUID(), $ENTITY, 'RACING', 'PURSE_COMMITMENT', '$REF', CURDATE(), 'USD', 1.00, 'Stage 4 relay smoke test', 'smoke-test', 'smoke-test')"
echo "      waiting for the racing relay (up to 45 s)..."
STATUS=PENDING
for i in $(seq 1 15); do
  STATUS=$(sql "SELECT status FROM integration.accounting_event_outbox WHERE source_reference='$REF'")
  [[ "$STATUS" == "POSTED" || "$STATUS" == "FAILED" ]] && break
  sleep 3
done
check "RACING outbox event relayed and posted"   "$STATUS" POSTED

echo
echo "$pass passed, $fail failed"
[[ $fail -eq 0 ]]
