#!/usr/bin/env bash
# Stage 8 smoke test - run while Keycloak, finance-gl (8102), AP (8112), AR (8113) and treasury (8114) are up and
# database/sql/30_stage8.sql has been applied. If membership-service (8108) also runs, the AR import of a module
# receivable is checked end to end (leaves a 1.00 membership fee for Evelyn Hart as an open AR invoice).
# Checks: health, the three APIs, GL account overrides (an event naming its own debit / credit account), database
# guards (rolled back) and the AP / AR / TREASURY outbox relays. Leaves behind three 1.00 smoke journals in the GL.
set -uo pipefail
KC=${KC:-http://localhost:8080/realms/turfclub/protocol/openid-connect}
AP=${AP:-http://localhost:8112}
AR=${AR:-http://localhost:8113}
TREASURY=${TREASURY:-http://localhost:8114}
MEMBERSHIP=${MEMBERSHIP:-http://localhost:8108}
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" -N -B)
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
pass=0; fail=0
check() { if [[ "$2" == "$3" ]]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1 (expected $3, got $2)"; fail=$((fail+1)); fi; }
token() { curl -s -d grant_type=client_credentials -d client_id="$1" -d client_secret="$1-secret" "$KC/token" \
          | python3 -c 'import sys,json; print(json.load(sys.stdin).get("access_token",""))'; }
json() { python3 -c "import sys,json; d=json.load(sys.stdin); print($1)" 2>/dev/null || echo "no-json"; }
get() { curl -s -H "Authorization: Bearer $READ" "$1"; }
sql() { "${MYSQL[@]}" -e "$1"; }
guard() { sql "SET @ap = (SELECT id FROM financial_ap.ap_invoice WHERE invoice_number = 'LB-88412'); SET @ar = (SELECT id FROM financial_ar.ar_invoice WHERE invoice_number LIKE 'ARI-%-000001' ORDER BY id LIMIT 1); START TRANSACTION; $1; ROLLBACK;" 2>&1; }
event() { sql "INSERT INTO integration.accounting_event_outbox (event_uuid, entity_id, source_module, event_code, source_reference, event_date, currency, amount, party_id, description, debit_account_code, credit_account_code, created_by, updated_by) VALUES (UUID(), $ENTITY, '$1', '$2', '$3', CURDATE(), 'USD', 1.00, $4, 'Stage 8 smoke test', $5, $6, 'smoke-test', 'smoke-test')"; }
status() { sql "SELECT status FROM integration.accounting_event_outbox WHERE source_module='$1' AND source_reference='$2'"; }
lineacct() { sql "SELECT a.account_code FROM integration.accounting_event_outbox o JOIN financial_gl.journal_line l ON l.journal_id = o.journal_id AND l.$3 > 0 JOIN financial_gl.gl_account a ON a.id = l.account_id WHERE o.source_module='$1' AND o.source_reference='$2'"; }

READ=$(token svc-chatbot)
ENTITY=$(sql "SELECT id FROM enterprise_core.legal_entity WHERE code='RSTC'")
BANK=$(sql "SELECT id FROM treasury.bank_account WHERE account_mask = '****4821'")
EVELYN=$(sql "SELECT id FROM enterprise_core.party WHERE external_ref = 'OWN-0002'")
echo "      entity $ENTITY, bank account $BANK, Evelyn Hart party $EVELYN"

check "AP health"                                 "$(curl -s -o /dev/null -w '%{http_code}' $AP/actuator/health)" 200
check "AR health"                                 "$(curl -s -o /dev/null -w '%{http_code}' $AR/actuator/health)" 200
check "treasury health"                           "$(curl -s -o /dev/null -w '%{http_code}' $TREASURY/actuator/health)" 200
check "AP API without token               -> 401" "$(curl -s -o /dev/null -w '%{http_code}' $AP/api/v1/invoices)" 401
check "demo supplier invoice LB-88412 listed"     "$(get "$AP/api/v1/invoices" | json "any(i['invoiceNumber'] == 'LB-88412' for i in d)")" True
check "AP ageing answers with the 2100 check"     "$(get "$AP/api/v1/ageing" | json '"glBalance2100" in d')" True
check "demo AR invoice ARI-...-000001 listed"     "$(get "$AR/api/v1/invoices?sourceModule=AR" | json "any(i['invoiceNumber'].endswith('-000001') for i in d)")" True
check "AR ageing checks 1200 and 1210"            "$(get "$AR/api/v1/ageing" | json "sorted(c['account'] for c in d['glChecks'])[:2]")" "['1200', '1210']"
check "cash position lists the operating bank"    "$(get "$TREASURY/api/v1/cash-position" | json "any(a['glAccount'] == '1100' for a in d['accounts'])")" True
check "demo statement lines are IMPORTED"         "$(get "$TREASURY/api/v1/bank-accounts/$BANK/transactions?status=IMPORTED" | json "len([t for t in d if t['reference'].startswith('DEMO-')]) >= 2")" True

# database guards (30_stage8.sql), each inside a rolled-back transaction
OUT=$(guard "INSERT INTO financial_ap.ap_payment (invoice_id, payment_reference, paid_on, amount) VALUES (@ap, 'SMOKE8-P', CURDATE(), 1)")
check "DB guard: no payment on a DRAFT invoice"   "$(echo "$OUT" | grep -c 'POSTED or PART_PAID')" 1
OUT=$(guard "UPDATE financial_ap.ap_invoice SET gross_amount = gross_amount + 1 WHERE id = @ap; UPDATE financial_ap.ap_invoice SET status = 'APPROVED' WHERE id = @ap")
check "DB guard: lines must add up to the gross"  "$(echo "$OUT" | grep -c 'add up to the gross')" 1
OUT=$(guard "UPDATE financial_ar.ar_invoice SET status = 'POSTED' WHERE id = @ar; INSERT INTO financial_ar.ar_receipt (invoice_id, receipt_reference, received_on, amount, status) VALUES (@ar, 'SMOKE8-R', CURDATE(), 999999, 'CLEARED')")
check "DB guard: receipt above the balance"       "$(echo "$OUT" | grep -c 'exceed the invoice gross')" 1
OUT=$(guard "UPDATE treasury.bank_transaction SET amount = amount - 1 WHERE bank_reference = 'DEMO-FEE-001'")
check "DB guard: statement amounts are fixed"     "$(echo "$OUT" | grep -c 'are fixed')" 1
OUT=$(guard "INSERT INTO treasury.bank_reconciliation (bank_account_id, statement_date, opening_balance, closing_balance) VALUES ($BANK, '2099-01-01', 0, 0); INSERT INTO treasury.bank_reconciliation (bank_account_id, statement_date, opening_balance, closing_balance) VALUES ($BANK, '2099-02-01', 0, 0)")
check "DB guard: one OPEN reconciliation"         "$(echo "$OUT" | grep -c 'already has an OPEN')" 1

# outbox relays with GL account overrides (Stage 8 extension of the event contract)
REF="SMOKE8-$(date +%s)"
event AP AP_INVOICE_EXPENSE "$REF" NULL "'5620'" NULL          # debit override: bank charges instead of the rule's 5500
event AR AR_INVOICE_POSTED "$REF" "$EVELYN" NULL "'4800'"     # credit override: sundry income instead of 4400
event TREASURY BANK_CHARGE "$REF" NULL NULL "'1100'"          # credit = the bank's GL account
echo "      waiting for the AP, AR and treasury relays (up to 45 s)..."
for i in $(seq 1 15); do
  A=$(status AP "$REF"); B=$(status AR "$REF"); C=$(status TREASURY "$REF")
  [[ "$A" =~ POSTED|FAILED && "$B" =~ POSTED|FAILED && "$C" =~ POSTED|FAILED ]] && break
  sleep 3
done
check "AP outbox event relayed and posted"        "$A" POSTED
check "... debited the override account 5620"     "$(lineacct AP "$REF" debit)" 5620
check "AR outbox event relayed and posted"        "$B" POSTED
check "... credited the override account 4800"    "$(lineacct AR "$REF" credit)" 4800
check "TREASURY outbox event relayed and posted"  "$C" POSTED

# AR takes over a module receivable (needs membership-service for its relay)
if [[ "$(curl -s -o /dev/null -w '%{http_code}' $MEMBERSHIP/actuator/health)" == "200" ]]; then
  MREF="SMOKE8-MBR-$(date +%s)"
  event MEMBERSHIP MEMBERSHIP_FEE "$MREF" "$EVELYN" NULL NULL
  echo "      waiting for membership to post and AR to import $MREF (up to 120 s)..."
  RES=""
  for i in $(seq 1 40); do
    RES=$(sql "SELECT result FROM financial_ar.ar_import WHERE source_module='MEMBERSHIP' AND source_reference='$MREF'")
    [[ -n "$RES" ]] && break
    sleep 3
  done
  check "AR imported the membership fee"            "$RES" INVOICED
  check "... as an invoice on receivable 1200"      "$(sql "SELECT a.account_code FROM financial_ar.ar_invoice i JOIN financial_gl.gl_account a ON a.id = i.receivable_account_id WHERE i.source_module='MEMBERSHIP' AND i.source_reference='$MREF'")" 1200
else
  echo "SKIP  AR import of a module receivable (membership-service not running)"
fi

echo
echo "$pass passed, $fail failed"
[[ $fail -eq 0 ]]
