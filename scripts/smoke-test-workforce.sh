#!/usr/bin/env bash
# Stage 10 (AI Workforce) smoke test - run while Keycloak, the ERP services and the workforce app (8121) are up,
# database/sql/32_workforce.sql is applied and workforce/scripts/keycloak_setup.py has run.
# Checks: workforce health and pages, the PKCE redirect, all eight AI service accounts and their roles, the ERP write
# endpoints and their least-privilege guards (each AI employee may do its own job and nothing else), the read
# endpoints, and the workforce audit-trail guards. It writes nothing to the ERP: the write checks use requests the ERP
# rejects (validation / forbidden), so no requisition, hold, scratching, approval, match or suspension is created.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
CORE=${CORE:-http://localhost:8101}
PROC=${PROC:-http://localhost:8111}
AR=${AR:-http://localhost:8113}
RACING=${RACING:-http://localhost:8105}
PART=${PART:-http://localhost:8104}
MEMB=${MEMB:-http://localhost:8108}
HOSP=${HOSP:-http://localhost:8109}
AP=${AP:-http://localhost:8112}
TRES=${TRES:-http://localhost:8114}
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
NOVA=$(token ai-steward-aide)
AVA=$(token ai-ap-clerk)
THEO=$(token ai-reconciler)
IRIS=$(token ai-membership)
LENA=$(token ai-licensing)
FELIX=$(token ai-events)
check "workforce health"                                 "$(curl -s $WF/health | python3 -c 'import sys,json; print(json.load(sys.stdin)["status"])')" UP
check "workforce landing page is public"                 "$(code $WF/)" 200
check "/inbox without sign-in -> 302 /login"             "$(curl -s -o /dev/null -w '%{http_code} %{redirect_url}' $WF/inbox | sed 's#http://[^/]*##')" "302 /login?next=/inbox"
LOC=$(curl -s -o /dev/null -w '%{redirect_url}' "$WF/login")
check "sign-in goes to Keycloak with PKCE S256"          "$(echo "$LOC" | grep -c 'client_id=turfclub-web.*code_challenge_method=S256')" 1
check "Keycloak accepts the 8121 redirect"               "$(code "$LOC")" 200
check "ai-replenisher roles"                             "$(roles "$REP")" "SVC_READ SVC_REQUISITION_CREATE"
check "ai-collections roles"                             "$(roles "$COL")" "SVC_ACCOUNT_HOLD SVC_READ"
check "ai-steward-aide roles"                            "$(roles "$NOVA")" "SVC_ENTRY_SCRATCH SVC_READ"
check "ai-ap-clerk roles"                                "$(roles "$AVA")" "SVC_AP_INVOICE_STATUS SVC_READ"
check "ai-reconciler roles"                              "$(roles "$THEO")" "SVC_BANK_RECON SVC_READ"
check "ai-membership roles"                              "$(roles "$IRIS")" "SVC_MEMBER_SUSPEND SVC_READ"
check "ai-licensing roles (read only)"                   "$(roles "$LENA")" "SVC_READ"
check "ai-events roles (read only)"                      "$(roles "$FELIX")" "SVC_READ"

check "GET requisitions as ai-replenisher -> 200"        "$(code -H "Authorization: Bearer $REP" "$PROC/api/v1/requisitions?status=SUBMITTED")" 200
check "GET ageing rows as ai-collections -> 200"         "$(code -H "Authorization: Bearer $COL" "$AR/api/v1/ageing/rows?minDaysOverdue=1")" 200
check "POST requisition without token -> 401"            "$(curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' $PROC/api/v1/requisitions)" 401
check "POST requisition as ai-collections -> 403"        "$(post "$COL" $PROC/api/v1/requisitions '{"requesterPartyId":1,"lines":[{"itemId":1,"quantity":1}]}')" 403
check "POST requisition as ai-replenisher, no lines -> 400" "$(post "$REP" $PROC/api/v1/requisitions '{"requesterPartyId":1,"lines":[]}')" 400
check "POST party status as ai-replenisher -> 403"       "$(post "$REP" $CORE/api/v1/parties/1/status '{"status":"BLOCKED","reason":"smoke"}')" 403
check "POST party status as ai-collections, no reason -> 400" "$(post "$COL" $CORE/api/v1/parties/1/status '{"status":"BLOCKED","reason":""}')" 400

check "GET meetings as ai-steward-aide -> 200"           "$(code -H "Authorization: Bearer $NOVA" "$RACING/api/v1/meetings")" 200
check "GET draft invoices as ai-ap-clerk -> 200"         "$(code -H "Authorization: Bearer $AVA" "$AP/api/v1/invoices?status=DRAFT")" 200
check "GET reconciliations as ai-reconciler -> 200"      "$(code -H "Authorization: Bearer $THEO" "$TRES/api/v1/reconciliations")" 200
check "GET expiring members as ai-membership -> 200"     "$(code -H "Authorization: Bearer $IRIS" "$MEMB/api/v1/members/expiring?days=30")" 200
check "GET renewals as ai-membership -> 200"             "$(code -H "Authorization: Bearer $IRIS" "$MEMB/api/v1/renewals?status=INVOICED")" 200
check "GET licences as ai-licensing -> 200"              "$(code -H "Authorization: Bearer $LENA" "$PART/api/v1/licences?status=ACTIVE")" 200
check "GET events as ai-events -> 200"                   "$(code -H "Authorization: Bearer $FELIX" "$HOSP/api/v1/events")" 200
check "POST scratch as ai-licensing -> 403"              "$(post "$LENA" $RACING/api/v1/races/1/entries/1/scratch '{"reason":"smoke"}')" 403
check "POST scratch as ai-steward-aide, no reason -> 400" "$(post "$NOVA" $RACING/api/v1/races/1/entries/1/scratch '{"reason":""}')" 400
check "POST invoice status as ai-reconciler -> 403"      "$(post "$THEO" $AP/api/v1/invoices/1/status '{"action":"APPROVE","reason":"smoke"}')" 403
check "POST invoice status as ai-ap-clerk, bad action -> 400" "$(post "$AVA" $AP/api/v1/invoices/1/status '{"action":"PAY","reason":"smoke"}')" 400
check "POST bank match as ai-ap-clerk -> 403"            "$(post "$AVA" $TRES/api/v1/reconciliations/1/matches '{"bankTransactionId":1,"journalLineId":1,"reason":"smoke"}')" 403
check "POST bank match as ai-reconciler, no line -> 400" "$(post "$THEO" $TRES/api/v1/reconciliations/1/matches '{"bankTransactionId":1,"reason":"smoke"}')" 400
check "POST bank charge to GL as ai-events -> 403"       "$(post "$FELIX" $TRES/api/v1/bank-transactions/1/post-to-gl '{"reason":"smoke"}')" 403
check "POST suspend member as ai-collections -> 403"     "$(post "$COL" $MEMB/api/v1/members/1/suspend '{"reason":"smoke"}')" 403
check "POST suspend member as ai-membership, no reason -> 400" "$(post "$IRIS" $MEMB/api/v1/members/1/suspend '{"reason":""}')" 400

check "AI parties exist in the party register"           "$(sql "SELECT COUNT(*) FROM enterprise_core.party WHERE external_ref IN ('AI-REPLENISHER','AI-COLLECTIONS')")" 2
check "workforce schema has its tables"                  "$(sql "SELECT COUNT(*) >= 9 FROM information_schema.tables WHERE table_schema = 'workforce'")" 1
check "LangGraph checkpoint tables exist"                "$(sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'workforce' AND table_name IN ('checkpoints','checkpoint_blobs','checkpoint_writes')")" 3
check "roster registered"                                "$(sql "SELECT COUNT(*) FROM workforce.ai_employee")" 8
check "steps cannot be deleted"                          "$(sql "DELETE FROM workforce.step LIMIT 1" | grep -c 'append-only\|never deleted' )" "$(sql "SELECT IF(COUNT(*)>0,1,0) FROM workforce.step")"
check "activity cannot be changed"                       "$(sql "UPDATE workforce.activity SET detail = 'x' LIMIT 1" | grep -c 'append-only')" "$(sql "SELECT IF(COUNT(*)>0,1,0) FROM workforce.activity")"

echo "----"
echo "passed $pass, failed $fail"
[[ $fail -eq 0 ]]
