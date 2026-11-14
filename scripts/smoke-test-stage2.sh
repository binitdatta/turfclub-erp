#!/usr/bin/env bash
# Stage 2 smoke test - run while Keycloak (8080), core-service (8101) and finance-gl-service (8102) are up.
# Checks: GL health, accounting-event API (posted / idempotent / 403 / 422 / 400), trial balance,
#         and the outbox relay in core-service delivering a CORE event to the GL.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
GL=${GL:-http://localhost:8102}
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" -N -B)
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
pass=0; fail=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1 (expected $3, got $2)"; fail=$((fail+1)); fi; }
token() { curl -s -d grant_type=client_credentials -d client_id="$1" -d client_secret="$1-secret" "$KC/token" \
          | python3 -c 'import sys,json; print(json.load(sys.stdin).get("access_token",""))'; }

ENTITY=$("${MYSQL[@]}" -e "SELECT id FROM enterprise_core.legal_entity WHERE code='RSTC'")
TODAY=$(date +%Y-%m-%d)
REF="SMOKE-$(date +%s)"
RACING=$(token svc-racing)
CHATBOT=$(token svc-chatbot)
event() { printf '{"entityId":%s,"sourceModule":"RACING","eventCode":"%s","sourceReference":"%s","eventDate":"%s","currency":"USD","amount":%s,"description":"Stage 2 smoke test"}' "$ENTITY" "$1" "$2" "$TODAY" "$3"; }
post() { curl -s -o /tmp/tc_gl_resp.json -w '%{http_code}' -X POST -H "Authorization: Bearer $1" -H "Content-Type: application/json" -d "$2" "$GL/api/v1/accounting-events"; }

check "GL health"                              "$(curl -s -o /dev/null -w '%{http_code}' $GL/actuator/health)" 200
check "event posted (svc-racing)            -> 201" "$(post "$RACING" "$(event RACE_ENTRY_FEE "$REF" 250.00)")" 201
JOURNAL=$(python3 -c 'import json; print(json.load(open("/tmp/tc_gl_resp.json")).get("journalNo",""))')
echo "      journal $JOURNAL"
check "same event again (idempotent)        -> 200" "$(post "$RACING" "$(event RACE_ENTRY_FEE "$REF" 250.00)")" 200
check "SVC_READ only (svc-chatbot)          -> 403" "$(post "$CHATBOT" "$(event RACE_ENTRY_FEE "$REF-X" 10)")" 403
check "no posting rule for event code       -> 422" "$(post "$RACING" "$(event NO_SUCH_EVENT "$REF-Y" 10)")" 422
check "invalid body (amount 0)              -> 400" "$(post "$RACING" "$(event RACE_ENTRY_FEE "$REF-Z" 0)")" 400

TB=$(curl -s -H "Authorization: Bearer $RACING" "$GL/api/v1/trial-balance?entityId=$ENTITY&currency=USD")
check "trial balance balanced"                 "$(echo "$TB" | python3 -c 'import sys,json; print(json.load(sys.stdin).get("balanced"))')" True

# Outbox relay: core-service delivers CORE events (posting rule CORE / SMOKE_TEST is seeded)
OREF="OUTBOX-$(date +%s)"
"${MYSQL[@]}" -e "INSERT INTO integration.accounting_event_outbox (event_uuid, entity_id, source_module, event_code, source_reference, event_date, currency, amount, description, created_by, updated_by) VALUES (UUID(), $ENTITY, 'CORE', 'SMOKE_TEST', '$OREF', CURDATE(), 'USD', 99.50, 'Outbox relay smoke test', 'smoke-test', 'smoke-test')"
echo "      waiting for core-service relay to deliver $OREF (up to 45s)..."
STATUS=PENDING
for i in $(seq 1 15); do
  STATUS=$("${MYSQL[@]}" -e "SELECT status FROM integration.accounting_event_outbox WHERE source_reference='$OREF'")
  [[ "$STATUS" == "POSTED" || "$STATUS" == "FAILED" ]] && break
  sleep 3
done
check "outbox event relayed and posted"        "$STATUS" POSTED
"${MYSQL[@]}" -e "SELECT CONCAT('      outbox -> journal ', j.journal_no, ' (', j.status, ')') FROM integration.accounting_event_outbox o JOIN financial_gl.journal j ON j.id=o.journal_id WHERE o.source_reference='$OREF'"

echo
echo "$pass passed, $fail failed"
[[ $fail -eq 0 ]]
