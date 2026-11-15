#!/usr/bin/env bash
# Stage 9 smoke test - run while Keycloak, core-service (8101) and TurfBot (8120) are up and
# database/sql/31_stage9.sql has been applied. Other services are checked only if they answer.
# Checks: TurfBot health, the public landing page and the sign-in redirect (PKCE S256), the core audit API's access rule (svc-chatbot yes,
# other service accounts no), svc-chatbot read access to every running module, and the chatbot audit-trail guards.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
CORE=${CORE:-http://localhost:8101}
BOT=${BOT:-http://localhost:8120}
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" -N -B)
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
pass=0; fail=0; skip=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1 (expected $3, got $2)"; fail=$((fail+1)); fi; }
token() { curl -s -d grant_type=client_credentials -d client_id="$1" -d client_secret="$1-secret" "$KC/token" \
          | python3 -c 'import sys,json; print(json.load(sys.stdin).get("access_token",""))'; }
json() { python3 -c "import sys,json; d=json.load(sys.stdin); print($1)" 2>/dev/null || echo "no-json"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
sql() { "${MYSQL[@]}" -e "$1" 2>&1; }

BOTTOKEN=$(token svc-chatbot)
OTHER=$(token svc-racing)
BLUE=$(sql "SELECT id FROM enterprise_core.party WHERE external_ref = 'OWN-0001'")

check "TurfBot health"                               "$(curl -s $BOT/health | json 'd["status"]')" UP
check "TurfBot landing page / is public"            "$(code $BOT/)" 200
check "TurfBot /chat without sign-in -> 302 /login"  "$(curl -s -o /dev/null -w '%{http_code} %{redirect_url}' $BOT/chat | sed 's#http://[^/]*##')" "302 /login?next=/chat"
check "TurfBot chat API without sign-in -> 401"      "$(code -X POST -H 'Content-Type: application/json' -d '{"message":"hi"}' $BOT/api/chat)" 401
LOC=$(curl -s -o /dev/null -w '%{redirect_url}' "$BOT/login")
check "sign-in goes to Keycloak with PKCE S256"      "$(echo "$LOC" | grep -c 'client_id=turfclub-web.*code_challenge_method=S256')" 1
check "Keycloak shows the sign-in page"              "$(code "$LOC")" 200
check "svc-chatbot token has SVC_READ"               "$(echo "$BOTTOKEN" | cut -d. -f2 | python3 -c 'import sys,base64,json; p=sys.stdin.read().strip(); p+="="*(-len(p)%4); print("SVC_READ" in json.loads(base64.urlsafe_b64decode(p)).get("roles",[]))')" True

check "audit API without token -> 401"               "$(code $CORE/api/v1/audit-events)" 401
check "audit API as svc-racing -> 403"               "$(code -H "Authorization: Bearer $OTHER" $CORE/api/v1/audit-events)" 403
check "audit API as svc-chatbot -> 200"              "$(code -H "Authorization: Bearer $BOTTOKEN" "$CORE/api/v1/audit-events?size=5")" 200
check "party history of Blue Ridge is a list"        "$(curl -s -H "Authorization: Bearer $BOTTOKEN" "$CORE/api/v1/parties/$BLUE/audit" | json 'isinstance(d, list)')" True

for pair in GL:8102:/accounts?entityId=1 HORSE:8103:/horses PARTICIPANT:8104:/licences RACING:8105:/meetings \
            MEMBERSHIP:8108:/plans HOSPITALITY:8109:/outlets INVENTORY:8110:/stock/below-reorder PROCUREMENT:8111:/suppliers \
            AP:8112:/invoices AR:8113:/ageing TREASURY:8114:/cash-position; do
  IFS=: read -r mod port path <<< "$pair"
  if [[ "$(code http://localhost:$port/actuator/health)" != 200 ]]; then echo "SKIP  $mod not running on :$port"; skip=$((skip+1)); continue; fi
  check "svc-chatbot reads $mod $path"               "$(code -H "Authorization: Bearer $BOTTOKEN" "http://localhost:$port/api/v1$path")" 200
done

check "chatbot schema: 4 tables, 7 guards"           "$(sql "SELECT CONCAT((SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='chatbot' AND table_type='BASE TABLE'), ' ', (SELECT COUNT(*) FROM information_schema.triggers WHERE trigger_schema='chatbot'))")" "4 7"
OUT=$(sql "START TRANSACTION; INSERT INTO chatbot.conversation (user_name, title, model) VALUES ('smoke', 'smoke', 'm'); SET @c = LAST_INSERT_ID(); INSERT INTO chatbot.message (conversation_id, role, content) VALUES (@c, 'USER', 'q'); DELETE FROM chatbot.message WHERE conversation_id = @c; ROLLBACK;")
check "DB guard: chat messages are never deleted"     "$(echo "$OUT" | grep -c 'never deleted')" 1
OUT=$(sql "START TRANSACTION; INSERT INTO chatbot.conversation (user_name, title, model) VALUES ('smoke', 'smoke', 'm'); SET @c = LAST_INSERT_ID(); INSERT INTO chatbot.llm_usage (conversation_id, user_name, model, round_no, input_tokens) VALUES (@c, 'smoke', 'm', 1, 10); UPDATE chatbot.llm_usage SET input_tokens = 1 WHERE conversation_id = @c; ROLLBACK;")
check "DB guard: LLM usage rows are append-only"      "$(echo "$OUT" | grep -c 'append-only')" 1

echo "----- $pass passed, $fail failed, $skip skipped"
[[ $fail -eq 0 ]]
