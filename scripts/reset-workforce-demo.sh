#!/usr/bin/env bash
# Resets the AI Workforce demo so it can be given again - see WORKFORCE_README.md.
#   bash scripts/reset-workforce-demo.sh
# Optional: MYSQL_HOST / MYSQL_PORT / MYSQL_USER / MYSQL_PWD (defaults localhost / 3306 / root / localroot)
#           KEEP_HISTORY=1   keep the workforce history (runs, approvals, letters) and only stage new ERP work
# It:
#   1. stops the workforce app (port 8121) if it is running - the ERP services and TurfBot keep running
#   2. saves the workforce history to logs/workforce-history-<time>.sql, then empties the workforce schema
#      (database/sql/32_workforce.sql + 34 and 35, the wire capture) - every run, approval, letter, cool-down and
#      captured HTTP call starts from zero
#   3. stages fresh ERP work for the AI employees, dated relative to today (database/sql/33_workforce_demo.sql)
#      and retires what the previous demo left behind
#   4. starts the workforce app again and waits until it is UP
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
ROOT="$(pwd)"

fail() { echo "ERROR: $*" >&2; exit 1; }

export MYSQL_PWD="${MYSQL_PWD:-localroot}"
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}")
command -v mysql >/dev/null || fail "the mysql client is not on the PATH"
[[ -f database/sql/32_workforce.sql && -f database/sql/33_workforce_demo.sql ]] || fail "run this from turfclub-erp (database/sql/32 and 33 missing)"
[[ -x workforce/.venv/bin/python ]] || fail "workforce/.venv is missing - see workforce/README.md"
"${MYSQL[@]}" -N -e "SELECT 1" >/dev/null 2>&1 || fail "cannot connect to MySQL as ${MYSQL_USER:-root}@${MYSQL_HOST:-localhost}:${MYSQL_PORT:-3306}"
"${MYSQL[@]}" -N -e "SELECT 1 FROM financial_ap.ap_invoice LIMIT 1" >/dev/null 2>&1 || fail "the ERP schemas are missing - apply database/sql 01-32 first"
mkdir -p logs

# 1. stop the workforce app only
if [[ -f logs/workforce.pid ]] && kill -0 "$(cat logs/workforce.pid)" 2>/dev/null; then
  kill "$(cat logs/workforce.pid)"
  for i in $(seq 1 20); do kill -0 "$(cat logs/workforce.pid)" 2>/dev/null || break; sleep 1; done
  if kill -0 "$(cat logs/workforce.pid)" 2>/dev/null; then fail "the workforce app (pid $(cat logs/workforce.pid)) did not stop"; fi
  echo "stopped the workforce app"
fi
rm -f logs/workforce.pid
if curl -s -o /dev/null --max-time 2 http://localhost:8121/health; then
  fail "something still answers on :8121 - stop it (e.g. the app started from PyCharm) and run this again"
fi

# 2. the workforce history
if [[ "${KEEP_HISTORY:-}" == "1" ]]; then
  echo "keeping the workforce history (KEEP_HISTORY=1)"
else
  STAMP=$(date +%Y%m%d-%H%M%S)
  if command -v mysqldump >/dev/null; then
    if mysqldump --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" \
         --single-transaction --skip-triggers --no-create-db --databases workforce > "logs/workforce-history-$STAMP.sql" 2>/dev/null; then
      echo "saved the workforce history: logs/workforce-history-$STAMP.sql"
    else
      rm -f "logs/workforce-history-$STAMP.sql"
      echo "note: mysqldump failed - the history is not saved"
    fi
  else
    echo "note: mysqldump not found - the history is not saved"
  fi
  "${MYSQL[@]}" -e "DROP DATABASE IF EXISTS workforce" || fail "could not drop the workforce schema"
  "${MYSQL[@]}" < database/sql/32_workforce.sql > /dev/null || fail "database/sql/32_workforce.sql failed"
  if [[ -f database/sql/34_workforce_api_capture.sql ]]; then
    "${MYSQL[@]}" < database/sql/34_workforce_api_capture.sql > /dev/null || fail "database/sql/34_workforce_api_capture.sql failed"
  fi
  if [[ -f database/sql/35_workforce_http_capture.sql ]]; then
    "${MYSQL[@]}" < database/sql/35_workforce_http_capture.sql > /dev/null || fail "database/sql/35_workforce_http_capture.sql failed"
  fi
  echo "emptied the workforce schema (runs, approvals, letters, cool-downs, captured HTTP calls)"
fi

# 3. fresh ERP work (all or nothing: on an error the staging rolls back and the app is still started below)
STAGED=1
OUT=$("${MYSQL[@]}" -N < database/sql/33_workforce_demo.sql 2>&1) || STAGED=0
if [[ $STAGED -eq 1 ]] && echo "$OUT" | grep "DEMO BATCH"; then :; else STAGED=0; fi

# 4. start the workforce app again (the same way scripts/run-all.sh does)
(
  cd workforce || exit 1
  nohup .venv/bin/python run.py > ../logs/workforce.log 2>&1 &
  echo $! > ../logs/workforce.pid
)
status=000
for i in $(seq 1 40); do
  status=$(curl -s -o /dev/null -w '%{http_code}' http://localhost:8121/health)
  [[ "$status" == "200" ]] && break
  sleep 1
done
[[ "$status" == "200" ]] || fail "the workforce app did not come up (:8121 -> $status) - see $ROOT/logs/workforce.log"
echo "started the workforce app (pid $(cat logs/workforce.pid)) - :8121 -> 200"
[[ $STAGED -eq 1 ]] || fail "demo staging failed (nothing in the ERP was changed): $OUT"
echo
echo "Ready. Open http://localhost:8121/employees and follow WORKFORCE_README.md from Act 1."
