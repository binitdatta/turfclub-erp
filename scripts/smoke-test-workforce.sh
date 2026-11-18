#!/usr/bin/env bash
# Stage 10 (AI Workforce) smoke test - run while Keycloak, the ERP services and the workforce app (8121) are up,
# database/sql/32_workforce.sql is applied and workforce/scripts/keycloak_setup.py has run.
# Checks: workforce health and pages, the PKCE redirect, both AI service accounts and their roles, the two new ERP
# write endpoints and their least-privilege guards (each AI employee may do its own job and nothing else), the new
# read endpoints, and the workforce audit-trail guards. It writes nothing to the ERP: the write checks use requests the
# ERP rejects (validation / forbidden), so no requisition or account hold is created.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
CORE=${CORE:-http://localhost:8101}
PROC=${PROC:-http://localhost:8111}
AR=${AR:-http://localhost:8113}
WF=${WF:-http://localhost:8121}
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" -N -B)
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
pass=0; fail=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1 (expected $3, got $2)"; fail=$((fail+1)); fi; }
token() { curl -s -d grant_type=client_credentials -d client_id="$1" -d client_secret="$1-secret" "$KC/token" \
          | python3 -c 'import sys,json; print(json.load(sys.stdin).get("access_token",""))'; }
roles() { echo "$1" | cut -d. -f2 | python3 -c 'import sys,base64,json; p=sys.stdin.read().strip(); p+="="*(-len(p)%4); print(" ".join(sorted(r for r in json.loads(base64.urlsafe_b64decode(p)).get("roles",[]) if r.startswith("SVC_"))))'; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
post() { curl -s -o /dev/null -w '%{http_code}' -X POST -H "Authorization: Bearer $1" -H 'Content-Type: application/json' -d "$3" "$2"; }
sql() { "${MYSQL[@]}" -e "$1" 2>&1; }

REP=$(token ai-replenisher)
COL=$(token ai-collections)
check "workforce health"                                 "$(curl -s $WF/health | python3 -c 'import sys,json; print(json.load(sys.stdin)["status"])')" UP
check "workforce landing page is public"                 "$(code $WF/)" 200
check "/inbox without sign-in -> 302 /login"             "$(curl -s -o /dev/null -w '%{http_code} %{redirect_url}' $WF/inbox | sed 's#http://[^/]*##')" "302 /login?next=/inbox"
LOC=$(curl -s -o /dev/null -w '%{redirect_url}' "$WF/login")
check "sign-in goes to Keycloak with PKCE S256"          "$(echo "$LOC" | grep -c 'client_id=turfclub-web.*code_challenge_method=S256')" 1
check "Keycloak accepts the 8121 redirect"               "$(code "$LOC")" 200
check "ai-replenisher roles"                             "$(roles "$REP")" "SVC_READ SVC_REQUISITION_CREATE"
check "ai-collections roles"                             "$(roles "$COL")" "SVC_ACCOUNT_HOLD SVC_READ"

check "GET requisitions as ai-replenisher -> 200"        "$(code -H "Authorization: Bearer $REP" "$PROC/api/v1/requisitions?status=SUBMITTED")" 200
check "GET ageing rows as ai-collections -> 200"         "$(code -H "Authorization: Bearer $COL" "$AR/api/v1/ageing/rows?minDaysOverdue=1")" 200
check "POST requisition without token -> 401"            "$(curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' $PROC/api/v1/requisitions)" 401
check "POST requisition as ai-collections -> 403"        "$(post "$COL" $PROC/api/v1/requisitions '{"requesterPartyId":1,"lines":[{"itemId":1,"quantity":1}]}')" 403
check "POST requisition as ai-replenisher, no lines -> 400" "$(post "$REP" $PROC/api/v1/requisitions '{"requesterPartyId":1,"lines":[]}')" 400
check "POST party status as ai-replenisher -> 403"       "$(post "$REP" $CORE/api/v1/parties/1/status '{"status":"BLOCKED","reason":"smoke"}')" 403
check "POST party status as ai-collections, no reason -> 400" "$(post "$COL" $CORE/api/v1/parties/1/status '{"status":"BLOCKED","reason":""}')" 400

check "AI parties exist in the party register"           "$(sql "SELECT COUNT(*) FROM enterprise_core.party WHERE external_ref IN ('AI-REPLENISHER','AI-COLLECTIONS')")" 2
check "workforce schema has its tables"                  "$(sql "SELECT COUNT(*) >= 9 FROM information_schema.tables WHERE table_schema = 'workforce'")" 1
check "LangGraph checkpoint tables exist"                "$(sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'workforce' AND table_name IN ('checkpoints','checkpoint_blobs','checkpoint_writes')")" 3
check "roster registered"                                "$(sql "SELECT COUNT(*) FROM workforce.ai_employee")" 2
check "steps cannot be deleted"                          "$(sql "DELETE FROM workforce.step LIMIT 1" | grep -c 'append-only\|never deleted' )" "$(sql "SELECT IF(COUNT(*)>0,1,0) FROM workforce.step")"
check "activity cannot be changed"                       "$(sql "UPDATE workforce.activity SET detail = 'x' LIMIT 1" | grep -c 'append-only')" "$(sql "SELECT IF(COUNT(*)>0,1,0) FROM workforce.activity")"

echo "----"
echo "passed $pass, failed $fail"
[[ $fail -eq 0 ]]
