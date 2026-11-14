#!/usr/bin/env bash
# Stage 1 smoke test - run while Keycloak (8080) and core-service (8101) are up.
# Checks: health, API rejects anonymous calls, client-credentials token works, core API data.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
CORE=${CORE:-http://localhost:8101}
pass=0; fail=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1 (expected $3, got $2)"; fail=$((fail+1)); fi; }

check "core health"                    "$(curl -s -o /dev/null -w '%{http_code}' $CORE/actuator/health)" 200
check "API without token -> 401"       "$(curl -s -o /dev/null -w '%{http_code}' $CORE/api/v1/legal-entities)" 401
check "UI without session -> redirect" "$(curl -s -o /dev/null -w '%{http_code}' $CORE/parties)" 302

TOKEN=$(curl -s -d grant_type=client_credentials -d client_id=svc-chatbot -d client_secret=svc-chatbot-secret "$KC/token" \
        | python3 -c 'import sys,json; print(json.load(sys.stdin).get("access_token",""))')
check "client-credentials token issued" "$([[ -n "$TOKEN" ]] && echo yes || echo no)" yes

check "GET /api/v1/legal-entities"     "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $TOKEN" $CORE/api/v1/legal-entities)" 200
check "GET /api/v1/parties?q=blue"     "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $TOKEN" "$CORE/api/v1/parties?q=blue")" 200
check "GET /api/v1/reference-data/UOM" "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $TOKEN" $CORE/api/v1/reference-data/UOM)" 200
check "unknown party -> 404 problem"   "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $TOKEN" $CORE/api/v1/parties/999999)" 404

echo
echo "Sample: $(curl -s -H "Authorization: Bearer $TOKEN" $CORE/api/v1/legal-entities)"
echo "$pass passed, $fail failed"
[[ $fail -eq 0 ]]
