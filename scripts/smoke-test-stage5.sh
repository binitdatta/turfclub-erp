#!/usr/bin/env bash
# Stage 5 smoke test - run while Keycloak, finance-gl (8102), racing-operations (8105), wagering (8106) and
# prizes-settlement (8107) are up and database/sql/27_stage5.sql has been applied.
# Checks: health, pools + prize schedule APIs, a live ticket sale through the API (idempotent, validated,
# role-checked), database guards, and the WAGERING / PRIZE outbox relays.
# Note: it sells one 2.00 WIN ticket (channel TELEPHONE) on the next race taking bets each time it runs.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
WAGERING=${WAGERING:-http://localhost:8106}
PRIZES=${PRIZES:-http://localhost:8107}
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" -N -B)
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
pass=0; fail=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1 (expected $3, got $2)"; fail=$((fail+1)); fi; }
token() { curl -s -d grant_type=client_credentials -d client_id="$1" -d client_secret="$1-secret" "$KC/token" \
          | python3 -c 'import sys,json; print(json.load(sys.stdin).get("access_token",""))'; }
json() { python3 -c "import sys,json; d=json.load(sys.stdin); print($1)" 2>/dev/null || echo "no-json"; }
get() { curl -s -H "Authorization: Bearer $READ" "$1"; }
post() { curl -s -o /tmp/smoke5.out -w '%{http_code}' -H "Authorization: Bearer $1" -H 'Content-Type: application/json' -d "$3" "$2"; }
sql() { "${MYSQL[@]}" -e "$1"; }

READ=$(token svc-chatbot)
SELLER=$(token svc-wagering)
PRIZESVC=$(token svc-prizes)
ENTITY=$(sql "SELECT id FROM enterprise_core.legal_entity WHERE code='RSTC'")
# the first race still taking bets with an OPEN WIN pool and a runner (27_stage5.sql seeds pools for every upcoming race)
RACE=$(sql "SELECT r.id FROM racing_operations.race r JOIN wagering.betting_pool p ON p.race_id = r.id AND p.bet_type = 'WIN' AND p.status = 'OPEN' WHERE r.status IN ('SCHEDULED','DECLARED') AND r.scheduled_start > NOW() AND EXISTS (SELECT 1 FROM racing_operations.race_entry e WHERE e.race_id = r.id AND e.status <> 'SCRATCHED') ORDER BY r.scheduled_start LIMIT 1")
if [[ -z "$RACE" ]]; then
  echo "No upcoming race with an OPEN WIN pool and a runner - re-run database/sql/27_stage5.sql (it seeds a Stage 5 race day) and try again."
  exit 1
fi
RUNNER=$(sql "SELECT id FROM racing_operations.race_entry WHERE race_id = $RACE AND status <> 'SCRATCHED' ORDER BY saddlecloth_no, id LIMIT 1")
PURSE=$(sql "SELECT purse_amount FROM racing_operations.race WHERE id = $RACE")
LABEL=$(sql "SELECT CONCAT(m.meeting_code, ' R', r.race_no, ' ', r.race_name) FROM racing_operations.race r JOIN racing_operations.race_meeting m ON m.id = r.meeting_id WHERE r.id = $RACE")
echo "      race $RACE ($LABEL), runner entry $RUNNER"

check "wagering health"                           "$(curl -s -o /dev/null -w '%{http_code}' $WAGERING/actuator/health)" 200
check "prizes-settlement health"                  "$(curl -s -o /dev/null -w '%{http_code}' $PRIZES/actuator/health)" 200
check "wagering API without token         -> 401" "$(curl -s -o /dev/null -w '%{http_code}' $WAGERING/api/v1/races/$RACE/pools)" 401
check "race has six pools (SVC_READ)"             "$(get "$WAGERING/api/v1/races/$RACE/pools" | json 'len(d)')" 6
check "WIN pool is OPEN"                          "$(get "$WAGERING/api/v1/races/$RACE/pools" | json "[p['status'] for p in d if p['betType']=='WIN'][0]")" OPEN
check "prize schedule adds up to the purse"       "$(get "$PRIZES/api/v1/races/$RACE/prize-schedule" | json '"%.2f" % sum(x["amount"] for x in d)')" "$PURSE"

# live sale through the API (svc-wagering is an authorised sales channel)
KEY="SMOKE5-$(date +%s)"
SALE="{\"raceId\":$RACE,\"betType\":\"WIN\",\"entryIds\":[$RUNNER],\"stake\":2.00,\"channel\":\"TELEPHONE\",\"idempotencyKey\":\"$KEY\"}"
check "ticket sold                        -> 201" "$(post "$SELLER" "$WAGERING/api/v1/tickets" "$SALE")" 201
TICKET=$(json 'd["ticketNumber"]' < /tmp/smoke5.out); TICKET_ID=$(json 'd["id"]' < /tmp/smoke5.out)
echo "      sold $TICKET (id $TICKET_ID)"
check "same idempotency key               -> 200" "$(post "$SELLER" "$WAGERING/api/v1/tickets" "$SALE")" 200
check "... returns the same ticket"               "$(json 'd["ticketNumber"]' < /tmp/smoke5.out)" "$TICKET"
check "EXACTA with one runner refused     -> 422" "$(post "$SELLER" "$WAGERING/api/v1/tickets" "{\"raceId\":$RACE,\"betType\":\"EXACTA\",\"entryIds\":[$RUNNER],\"stake\":2,\"channel\":\"KIOSK\",\"idempotencyKey\":\"$KEY-X\"}")" 422
check "stake below MIN_STAKE refused      -> 422" "$(post "$SELLER" "$WAGERING/api/v1/tickets" "{\"raceId\":$RACE,\"betType\":\"WIN\",\"entryIds\":[$RUNNER],\"stake\":0.50,\"channel\":\"KIOSK\",\"idempotencyKey\":\"$KEY-S\"}")" 422
check "read-only client cannot sell       -> 403" "$(post "$READ" "$WAGERING/api/v1/tickets" "{\"raceId\":$RACE,\"betType\":\"WIN\",\"entryIds\":[$RUNNER],\"stake\":2,\"channel\":\"KIOSK\",\"idempotencyKey\":\"$KEY-R\"}")" 403
check "unsettled ticket cannot be paid    -> 422" "$(post "$PRIZESVC" "$WAGERING/api/v1/tickets/$TICKET_ID/paid" '{"paymentReference":"SMOKE"}')" 422

# database guards (27_stage5.sql)
POOL=$(sql "SELECT id FROM wagering.betting_pool WHERE race_id=$RACE AND bet_type='WIN'")
OUT=$(sql "INSERT INTO wagering.wager_ticket (pool_id, ticket_number, sold_at, stake_amount, currency, channel, idempotency_key) VALUES ($POOL, 'SMOKE-CUR', UTC_TIMESTAMP(), 2, 'EUR', 'KIOSK', 'SMOKE-CUR-$KEY')" 2>&1)
check "DB guard: ticket in another currency"      "$(echo "$OUT" | grep -c 'must be the pool currency')" 1
OUT=$(sql "UPDATE wagering.wager_ticket SET stake_amount = 99 WHERE id = $TICKET_ID" 2>&1)
check "DB guard: sold ticket is immutable"        "$(echo "$OUT" | grep -c 'cannot be changed')" 1
OUT=$(sql "INSERT INTO prizes_settlement.prize_award (result_id, beneficiary_party_id, award_type, gross_amount, withholding_amount, net_amount, currency) VALUES (999999999, 1, 'OWNER', 1, 0, 1, 'USD')" 2>&1)
check "DB guard: award needs official result"     "$(echo "$OUT" | grep -c 'official result')" 1
OUT=$(sql "INSERT INTO prizes_settlement.ticket_payout (ticket_id, gross_amount, tax_withheld, paid_amount) VALUES ($TICKET_ID, 1, 0, 1)" 2>&1)
check "DB guard: payout needs a WON ticket"       "$(echo "$OUT" | grep -c 'WON ticket')" 1

# outbox relays: the sale's WAGER_HANDLE event, and a PRIZE event (posting rules seeded by 27)
REF="SMOKE5-$(date +%s)"
sql "INSERT INTO integration.accounting_event_outbox (event_uuid, entity_id, source_module, event_code, source_reference, event_date, currency, amount, description, created_by, updated_by) VALUES (UUID(), $ENTITY, 'PRIZE', 'PRIZE_PAYMENT', '$REF', CURDATE(), 'USD', 1.00, 'Stage 5 relay smoke test', 'smoke-test', 'smoke-test')"
echo "      waiting for the wagering and prizes relays (up to 45 s)..."
HANDLE=PENDING; PRIZE=PENDING
for i in $(seq 1 15); do
  HANDLE=$(sql "SELECT status FROM integration.accounting_event_outbox WHERE source_module='WAGERING' AND source_reference='$TICKET'")
  PRIZE=$(sql "SELECT status FROM integration.accounting_event_outbox WHERE source_module='PRIZE' AND source_reference='$REF'")
  [[ ( "$HANDLE" == "POSTED" || "$HANDLE" == "FAILED" ) && ( "$PRIZE" == "POSTED" || "$PRIZE" == "FAILED" ) ]] && break
  sleep 3
done
check "WAGER_HANDLE of the sale posted to the GL" "$HANDLE" POSTED
check "PRIZE outbox event relayed and posted"     "$PRIZE" POSTED

echo
echo "$pass passed, $fail failed"
[[ $fail -eq 0 ]]
