#!/usr/bin/env bash
# Stage 6 smoke test - run while Keycloak, finance-gl (8102), membership (8108) and hospitality (8109) are up and
# database/sql/28_stage6.sql has been applied.
# Checks: health, membership and hospitality APIs (member standing incl. dependents), database guards (rolled back),
# and the MEMBERSHIP / HOSPITALITY outbox relays. Nothing is left behind except two 1.00 smoke events in the GL.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
MEMBERSHIP=${MEMBERSHIP:-http://localhost:8108}
HOSPITALITY=${HOSPITALITY:-http://localhost:8109}
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" -N -B)
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
pass=0; fail=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1 (expected $3, got $2)"; fail=$((fail+1)); fi; }
token() { curl -s -d grant_type=client_credentials -d client_id="$1" -d client_secret="$1-secret" "$KC/token" \
          | python3 -c 'import sys,json; print(json.load(sys.stdin).get("access_token",""))'; }
json() { python3 -c "import sys,json; d=json.load(sys.stdin); print($1)" 2>/dev/null || echo "no-json"; }
get() { curl -s -H "Authorization: Bearer $READ" "$1"; }
sql() { "${MYSQL[@]}" -e "$1"; }
guard() { sql "START TRANSACTION; $1; ROLLBACK;" 2>&1; }

READ=$(token svc-chatbot)
ENTITY=$(sql "SELECT id FROM enterprise_core.legal_entity WHERE code='RSTC'")
EVELYN=$(sql "SELECT m.id FROM membership.club_member m JOIN enterprise_core.party p ON p.id = m.party_id WHERE p.external_ref = 'OWN-0002'")
GRACE=$(sql "SELECT m.id FROM membership.club_member m JOIN enterprise_core.party p ON p.id = m.party_id WHERE p.external_ref = 'MEM-0002'")
LUCAS=$(sql "SELECT id FROM enterprise_core.party WHERE external_ref = 'DEP-0001'")
GRILL=$(sql "SELECT id FROM hospitality.outlet WHERE code = 'GRILL'")
echo "      members Evelyn=$EVELYN Grace=$GRACE, dependent party Lucas=$LUCAS, outlet GRILL=$GRILL"

check "membership health"                         "$(curl -s -o /dev/null -w '%{http_code}' $MEMBERSHIP/actuator/health)" 200
check "hospitality health"                        "$(curl -s -o /dev/null -w '%{http_code}' $HOSPITALITY/actuator/health)" 200
check "membership API without token       -> 401" "$(curl -s -o /dev/null -w '%{http_code}' $MEMBERSHIP/api/v1/plans)" 401
check "plans FULL / SOCIAL / JUNIOR listed"       "$(get "$MEMBERSHIP/api/v1/plans" | json "sorted(p['code'] for p in d if p['code'] in ('FULL','SOCIAL','JUNIOR'))")" "['FULL', 'JUNIOR', 'SOCIAL']"
check "Evelyn Hart in good standing"              "$(get "$MEMBERSHIP/api/v1/members/standing?memberId=$EVELYN" | json 'd["inGoodStanding"]')" True
check "dependent Lucas books on Evelyn's account" "$(get "$MEMBERSHIP/api/v1/members/standing?partyId=$LUCAS" | json 'd["memberId"] == '"$EVELYN"' and d["dependentName"] == "Lucas Hart"')" True
check "APPLIED Grace not in good standing"        "$(get "$MEMBERSHIP/api/v1/members/standing?memberId=$GRACE" | json 'd["inGoodStanding"]')" False
check "three outlets"                             "$(get "$HOSPITALITY/api/v1/outlets" | json "len([o for o in d if o['code'] in ('GRILL','BAR','PAVILION')])")" 3
check "Paddock Grill menu has 6 items"            "$(get "$HOSPITALITY/api/v1/outlets/$GRILL/menu" | json 'len(d) >= 6')" True
check "luncheon listed at 85.00 per attendee"     "$(get "$HOSPITALITY/api/v1/events" | json "any(e['title'].startswith('Raceday') and e['price'] == 85.0 for e in d)")" True

# database guards (28_stage6.sql), each inside a rolled-back transaction
OUT=$(guard "INSERT INTO membership.membership_renewal (member_id, period_start, period_end, fee_amount) SELECT id, '2026-06-01', '2027-05-31', 1 FROM membership.club_member WHERE id = $EVELYN")
check "DB guard: overlapping renewal"             "$(echo "$OUT" | grep -c 'overlaps another renewal')" 1
OUT=$(guard "INSERT INTO membership.member_dependent (member_id, dependent_party_id, relationship) SELECT id, party_id, 'SPOUSE' FROM membership.club_member WHERE id = $EVELYN")
check "DB guard: member as own dependent"         "$(echo "$OUT" | grep -c 'own dependent')" 1
OUT=$(guard "SET @t = (SELECT id FROM hospitality.dining_table WHERE outlet_id = $GRILL AND table_code = 'T1'); INSERT INTO hospitality.reservation (outlet_id, table_id, member_id, reservation_start, reservation_end, party_size, status) VALUES ($GRILL, @t, $EVELYN, '2030-01-05 19:00', '2030-01-05 21:00', 2, 'CONFIRMED'); INSERT INTO hospitality.reservation (outlet_id, table_id, member_id, reservation_start, reservation_end, party_size, status) VALUES ($GRILL, @t, $EVELYN, '2030-01-05 20:00', '2030-01-05 22:00', 2, 'HELD')")
check "DB guard: table booked twice"              "$(echo "$OUT" | grep -c 'already booked')" 1
OUT=$(guard "INSERT INTO hospitality.event_booking (event_id, party_id, attendees, status) SELECT id, $LUCAS, capacity + 1, 'PENDING' FROM hospitality.club_event WHERE status = 'PUBLISHED' ORDER BY id LIMIT 1")
check "DB guard: event over capacity"             "$(echo "$OUT" | grep -c 'Not enough places')" 1
OUT=$(guard "INSERT INTO hospitality.pos_order (outlet_id, order_number, ordered_at, currency) VALUES ($GRILL, 'SMOKE6-POS', NOW(), 'USD'); INSERT INTO hospitality.pos_order_line (order_id, menu_item_id, quantity, unit_price, line_total) SELECT LAST_INSERT_ID(), i.id, 1, 8, 8 FROM hospitality.menu_item i JOIN hospitality.outlet o ON o.id = i.outlet_id WHERE o.code = 'BAR' LIMIT 1")
check "DB guard: item of another outlet"          "$(echo "$OUT" | grep -c 'another outlet')" 1

# outbox relays (posting rules seeded by 28)
REF="SMOKE6-$(date +%s)"
for M in "MEMBERSHIP MEMBERSHIP_RECEIPT" "HOSPITALITY POS_SALES_TAX"; do
  set -- $M
  sql "INSERT INTO integration.accounting_event_outbox (event_uuid, entity_id, source_module, event_code, source_reference, event_date, currency, amount, description, created_by, updated_by) VALUES (UUID(), $ENTITY, '$1', '$2', '$REF', CURDATE(), 'USD', 1.00, 'Stage 6 relay smoke test', 'smoke-test', 'smoke-test')"
done
echo "      waiting for the membership and hospitality relays (up to 45 s)..."
MS=PENDING; HS=PENDING
for i in $(seq 1 15); do
  MS=$(sql "SELECT status FROM integration.accounting_event_outbox WHERE source_module='MEMBERSHIP' AND source_reference='$REF'")
  HS=$(sql "SELECT status FROM integration.accounting_event_outbox WHERE source_module='HOSPITALITY' AND source_reference='$REF'")
  [[ ( "$MS" == "POSTED" || "$MS" == "FAILED" ) && ( "$HS" == "POSTED" || "$HS" == "FAILED" ) ]] && break
  sleep 3
done
check "MEMBERSHIP outbox event relayed and posted"  "$MS" POSTED
check "HOSPITALITY outbox event relayed and posted" "$HS" POSTED

echo
echo "$pass passed, $fail failed"
[[ $fail -eq 0 ]]
