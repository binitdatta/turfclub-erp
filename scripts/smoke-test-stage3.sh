#!/usr/bin/env bash
# Stage 3 smoke test - run while Keycloak (8080), finance-gl-service (8102), horse-registry-service (8103)
# and racing-participants-service (8104) are up and database/sql/25_stage3.sql has been applied.
# Checks: health, horse API + eligibility, licence check, current trainer, participant summary (seed data),
#         database guards, and both services' outbox relays posting their events to the GL.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
HORSE=${HORSE:-http://localhost:8103}
PART=${PART:-http://localhost:8104}
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" -N -B)
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
pass=0; fail=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1 (expected $3, got $2)"; fail=$((fail+1)); fi; }
token() { curl -s -d grant_type=client_credentials -d client_id="$1" -d client_secret="$1-secret" "$KC/token" \
          | python3 -c 'import sys,json; print(json.load(sys.stdin).get("access_token",""))'; }
json() { python3 -c "import sys,json; d=json.load(sys.stdin); print($1)"; }
get() { curl -s -H "Authorization: Bearer $READ" "$1"; }
sql() { "${MYSQL[@]}" -e "$1"; }

READ=$(token svc-chatbot)
ENTITY=$(sql "SELECT id FROM enterprise_core.legal_entity WHERE code='RSTC'")
THUNDER=$(sql "SELECT id FROM horse_registry.horse WHERE registration_no='RSTC-H-0003'")
# a throw-away PENDING horse with no owners (removed at the end) - keeps the test independent of UI changes
TMPREG="SMOKE-$(date +%s)"
sql "INSERT INTO horse_registry.horse (registration_no, registered_name, sex, breed, status, created_by, updated_by) VALUES ('$TMPREG', 'Smoke Test Horse', 'GELDING', 'THOROUGHBRED', 'PENDING', 'smoke-test', 'smoke-test')"
TMPHORSE=$(sql "SELECT id FROM horse_registry.horse WHERE registration_no='$TMPREG'")
ROSE=$(sql "SELECT id FROM horse_registry.horse WHERE registration_no='RSTC-H-0002'")
SOFIA=$(sql "SELECT id FROM enterprise_core.party WHERE external_ref='JKY-0001'")
HANNAH=$(sql "SELECT id FROM enterprise_core.party WHERE external_ref='TRN-0001'")
JOCKEY2=$(sql "SELECT id FROM enterprise_core.party WHERE external_ref='JKY-0002'")

check "horse-registry health"                    "$(curl -s -o /dev/null -w '%{http_code}' $HORSE/actuator/health)" 200
check "racing-participants health"               "$(curl -s -o /dev/null -w '%{http_code}' $PART/actuator/health)" 200
check "horse API without token          -> 401"  "$(curl -s -o /dev/null -w '%{http_code}' $HORSE/api/v1/horses)" 401
check "horse list (SVC_READ) has the 4 demo horses" \
      "$(get "$HORSE/api/v1/horses?q=RSTC-H-000" | json 'd["totalElements"] >= 4')" True
check "Thunder Road pedigree: sire Northern Star" \
      "$(get "$HORSE/api/v1/horses/$THUNDER" | json 'd["sire"]')" "Northern Star (RSTC-H-0001)"
check "Midnight Rose ownership totals 100 %"     "$(get "$HORSE/api/v1/horses/$ROSE" | json 'float(d["ownershipTotal"])')" 100.0
check "Thunder Road eligible to race"            "$(get "$HORSE/api/v1/horses/$THUNDER/eligibility" | json 'd["eligible"]')" True
check "PENDING horse without owners not eligible" \
      "$(get "$HORSE/api/v1/horses/$TMPHORSE/eligibility" | json 'd["eligible"] is False and len(d["reasons"]) == 2')" True
check "Sofia Marquez holds a valid JOCKEY licence" \
      "$(get "$PART/api/v1/licences/check?partyId=$SOFIA&type=JOCKEY" | json 'd["valid"]')" True
check "Hannah Whitfield is not a licensed jockey" \
      "$(get "$PART/api/v1/licences/check?partyId=$HANNAH&type=JOCKEY" | json 'd["valid"]')" False
check "Thunder Road's trainer is Hannah Whitfield" \
      "$(get "$PART/api/v1/horses/$THUNDER/trainer" | json 'd["trainer"]')" "Hannah Whitfield (TRN-0001)"
check "Hannah's profile lists horses in training" "$(get "$PART/api/v1/participants/$HANNAH" | json 'len(d["horsesInTraining"]) >= 1')" True

# database guards (25_stage3.sql) - each statement must be refused
OUT=$(sql "INSERT INTO horse_registry.horse_ownership (horse_id, owner_party_id, ownership_pct, effective_from) VALUES ($ROSE, $SOFIA, 5, CURDATE())" 2>&1)
check "DB guard: shares above 100 % refused"     "$(echo "$OUT" | grep -c 'exceed 100 percent')" 1
OUT=$(sql "INSERT INTO racing_participants.participant_license (party_id, license_type, license_no, issuing_authority, valid_from, valid_to) VALUES ($SOFIA, 'JOCKEY', 'SMOKE-$(date +%s)', 'RSTC_STEWARDS', CURDATE(), DATE_ADD(CURDATE(), INTERVAL 1 MONTH))" 2>&1)
check "DB guard: second active JOCKEY licence refused" "$(echo "$OUT" | grep -c 'already holds an active licence')" 1
OUT=$(sql "INSERT INTO racing_participants.horse_trainer_assignment (horse_id, trainer_party_id, start_date) VALUES ($THUNDER, $JOCKEY2, CURDATE())" 2>&1)
check "DB guard: overlapping trainer assignment refused" "$(echo "$OUT" | grep -c 'overlapping period')" 1

# outbox relays: each service delivers its own module's events (posting rules are seeded)
relay() {   # module event-code
  local ref="SMOKE3-$1-$(date +%s%N | cut -c1-13)"
  sql "INSERT INTO integration.accounting_event_outbox (event_uuid, entity_id, source_module, event_code, source_reference, event_date, currency, amount, description, created_by, updated_by) VALUES (UUID(), $ENTITY, '$1', '$2', '$ref', CURDATE(), 'USD', 1.00, 'Stage 3 relay smoke test', 'smoke-test', 'smoke-test')"
  local status=PENDING
  for i in $(seq 1 15); do
    status=$(sql "SELECT status FROM integration.accounting_event_outbox WHERE source_reference='$ref'")
    [[ "$status" == "POSTED" || "$status" == "FAILED" ]] && break
    sleep 3
  done
  echo "$status"
}
echo "      waiting for the relays (up to 45 s each)..."
check "HORSE outbox event relayed and posted"       "$(relay HORSE HORSE_REGISTRATION_FEE)" POSTED
check "PARTICIPANT outbox event relayed and posted" "$(relay PARTICIPANT LICENCE_FEE)" POSTED

sql "DELETE FROM horse_registry.horse WHERE id = $TMPHORSE"

echo
echo "$pass passed, $fail failed"
[[ $fail -eq 0 ]]
