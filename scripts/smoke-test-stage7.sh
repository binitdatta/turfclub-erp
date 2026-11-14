#!/usr/bin/env bash
# Stage 7 smoke test - run while Keycloak, finance-gl (8102), inventory (8110) and procurement (8111) are up and
# database/sql/29_stage7.sql has been applied.
# Checks: health, inventory and procurement APIs, the receipts API used by goods receipts (idempotent, role-checked),
# database guards (rolled back) and the INVENTORY / PROCUREMENT outbox relays.
# Leaves behind: one 1-bag oats receipt plus its supplier return (net zero stock) and two 1.00 smoke events in the GL.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
INVENTORY=${INVENTORY:-http://localhost:8110}
PROCUREMENT=${PROCUREMENT:-http://localhost:8111}
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" -N -B)
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
pass=0; fail=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1 (expected $3, got $2)"; fail=$((fail+1)); fi; }
token() { curl -s -d grant_type=client_credentials -d client_id="$1" -d client_secret="$1-secret" "$KC/token" \
          | python3 -c 'import sys,json; print(json.load(sys.stdin).get("access_token",""))'; }
json() { python3 -c "import sys,json; d=json.load(sys.stdin); print($1)" 2>/dev/null || echo "no-json"; }
get() { curl -s -H "Authorization: Bearer $READ" "$1"; }
post() { curl -s -o /tmp/smoke7.out -w '%{http_code}' -H "Authorization: Bearer $1" -H 'Content-Type: application/json' -d "$3" "$2"; }
sql() { "${MYSQL[@]}" -e "$1"; }
guard() { sql "START TRANSACTION; $1; ROLLBACK;" 2>&1; }

READ=$(token svc-chatbot)
BUYER=$(token svc-procurement)
ENTITY=$(sql "SELECT id FROM enterprise_core.legal_entity WHERE code='RSTC'")
OATS=$(sql "SELECT id FROM inventory.inventory_item WHERE sku='FEED-OATS-25'")
BARN=$(sql "SELECT id FROM inventory.stock_location WHERE code='FEED-BARN'")
PRAIRIE=$(sql "SELECT id FROM procurement.supplier WHERE supplier_code='PRAIRIE'")
MIDWEST=$(sql "SELECT id FROM procurement.supplier WHERE supplier_code='MIDWEST'")
echo "      item FEED-OATS-25=$OATS, location FEED-BARN=$BARN, suppliers PRAIRIE=$PRAIRIE MIDWEST=$MIDWEST"

check "inventory health"                          "$(curl -s -o /dev/null -w '%{http_code}' $INVENTORY/actuator/health)" 200
check "procurement health"                        "$(curl -s -o /dev/null -w '%{http_code}' $PROCUREMENT/actuator/health)" 200
check "inventory API without token        -> 401" "$(curl -s -o /dev/null -w '%{http_code}' $INVENTORY/api/v1/items)" 401
check "ten demo items listed"                     "$(get "$INVENTORY/api/v1/items" | json 'len(d) >= 10')" True
check "oats are GL class FEED"                    "$(get "$INVENTORY/api/v1/items/$OATS" | json 'd["glClass"]')" FEED
check "five stock locations"                      "$(get "$INVENTORY/api/v1/locations" | json "len([l for l in d if l['code'] in ('FEED-BARN','KITCHEN','CELLAR','STORES','TC-BARN')])")" 5
check "oats and ribeye below reorder point"       "$(get "$INVENTORY/api/v1/stock/below-reorder" | json "sorted(r['sku'] for r in d if r['sku'] in ('FEED-OATS-25','FNB-RIBEYE'))")" "['FEED-OATS-25', 'FNB-RIBEYE']"
check "PRAIRIE is ACTIVE"                         "$(get "$PROCUREMENT/api/v1/suppliers/$PRAIRIE" | json 'd["status"]')" ACTIVE
check "demo PO-yyyy-000001 listed"                "$(get "$PROCUREMENT/api/v1/purchase-orders" | json "d[-1]['poNumber'].endswith('-000001')")" True
PO=$(get "$PROCUREMENT/api/v1/purchase-orders" | json 'd[-1]["id"]')
check "... order lines and total via the API"     "$(get "$PROCUREMENT/api/v1/purchase-orders/$PO" | json 'len(d["lines"]) >= 2 and d["total"] > 0')" True

# the receipts API that goods receipts use (svc-procurement only), idempotent on the reference
REF=$(date +%s)
BODY="{\"itemId\":$OATS,\"locationId\":$BARN,\"quantity\":1,\"unitCost\":18.25,\"referenceType\":\"SMOKE7\",\"referenceId\":$REF}"
check "read-only client cannot receive    -> 403" "$(post "$READ" "$INVENTORY/api/v1/receipts" "$BODY")" 403
check "svc-procurement receives 1 bag     -> 201" "$(post "$BUYER" "$INVENTORY/api/v1/receipts" "$BODY")" 201
check "same reference again               -> 200" "$(post "$BUYER" "$INVENTORY/api/v1/receipts" "$BODY")" 200
check "... flagged as repeated"                   "$(json 'd["repeated"]' < /tmp/smoke7.out)" True
check "zero quantity refused              -> 422" "$(post "$BUYER" "$INVENTORY/api/v1/receipts" "{\"itemId\":$OATS,\"locationId\":$BARN,\"quantity\":0,\"referenceType\":\"SMOKE7\",\"referenceId\":$((REF+1))}")" 422
check "supplier return of the bag         -> 201" "$(post "$BUYER" "$INVENTORY/api/v1/supplier-returns" "$BODY")" 201

# database guards (29_stage7.sql), each inside a rolled-back transaction
OUT=$(guard "UPDATE inventory.stock_movement SET quantity = quantity + 1 ORDER BY id LIMIT 1")
check "DB guard: movement ledger immutable"       "$(echo "$OUT" | grep -c 'ledger')" 1
OUT=$(guard "INSERT INTO inventory.stock_movement (item_id, from_location_id, movement_type, quantity, moved_at, unit_cost) VALUES ($OATS, $BARN, 'ISSUE', 100000, NOW(), 1)")
check "DB guard: no negative stock"               "$(echo "$OUT" | grep -c 'cannot go negative')" 1
OUT=$(guard "INSERT INTO procurement.purchase_order (entity_id, supplier_id, po_number, ordered_on, currency) VALUES ($ENTITY, $MIDWEST, 'SMOKE7-PO', CURDATE(), 'USD')")
check "DB guard: no PO to a PENDING supplier"     "$(echo "$OUT" | grep -c 'ACTIVE supplier')" 1
OUT=$(guard "INSERT INTO procurement.purchase_order (entity_id, supplier_id, po_number, ordered_on, currency) VALUES ($ENTITY, $PRAIRIE, 'SMOKE7-PO', CURDATE(), 'USD'); INSERT INTO procurement.goods_receipt (po_id, receipt_number, received_at, received_by_party_id) SELECT LAST_INSERT_ID(), 'SMOKE7-GRN', NOW(), party_id FROM procurement.supplier WHERE id = $PRAIRIE")
check "DB guard: no receipt on a DRAFT order"     "$(echo "$OUT" | grep -c 'SENT or PART_RECEIVED')" 1
OUT=$(guard "INSERT INTO procurement.purchase_requisition_line (requisition_id, line_no, item_id, quantity) SELECT id, 99, $OATS, 1 FROM procurement.purchase_requisition WHERE status = 'SUBMITTED' ORDER BY id LIMIT 1")
check "DB guard: lines only on DRAFT requisition" "$(echo "$OUT" | grep -c 'DRAFT requisition')" 1

# outbox relays (posting rules seeded by 29)
REF="SMOKE7-$(date +%s)"
for M in "INVENTORY STOCK_ISSUE_FNB" "PROCUREMENT GOODS_RECEIVED_STORES"; do
  set -- $M
  sql "INSERT INTO integration.accounting_event_outbox (event_uuid, entity_id, source_module, event_code, source_reference, event_date, currency, amount, description, created_by, updated_by) VALUES (UUID(), $ENTITY, '$1', '$2', '$REF', CURDATE(), 'USD', 1.00, 'Stage 7 relay smoke test', 'smoke-test', 'smoke-test')"
done
echo "      waiting for the inventory and procurement relays (up to 45 s)..."
IS=PENDING; PS=PENDING
for i in $(seq 1 15); do
  IS=$(sql "SELECT status FROM integration.accounting_event_outbox WHERE source_module='INVENTORY' AND source_reference='$REF'")
  PS=$(sql "SELECT status FROM integration.accounting_event_outbox WHERE source_module='PROCUREMENT' AND source_reference='$REF'")
  [[ ( "$IS" == "POSTED" || "$IS" == "FAILED" ) && ( "$PS" == "POSTED" || "$PS" == "FAILED" ) ]] && break
  sleep 3
done
check "INVENTORY outbox event relayed and posted"   "$IS" POSTED
check "PROCUREMENT outbox event relayed and posted" "$PS" POSTED

echo
echo "$pass passed, $fail failed"
[[ $fail -eq 0 ]]
