#!/usr/bin/env bash
# Turf Club ERP - 12 months of seed history, posted to the GL by the services' own outbox relays.
#
#   database/install-db.sh --reset              # 1. a fresh database (the generator refuses to run on a used one)
#   database/seed-history/seed-history.sh       # 2. history -> relays -> receipts & bank -> relays -> reconciliations
#
# Options
#   --offline        no services: post the outbox and run the AR import in-process (same journals, no HTTP)
#   --from STEP      resume at a step: phase1 | post1 | phase2 | post2 | phase3 | checks
#   --seed N         another (reproducible) history; default 20261114
#   --today DATE     treat DATE (YYYY-MM-DD) as the install date; default: today at the venue (America/Chicago)
#   --scale X        horses / members volume multiplier (default 1.0)
#
# Needs: Python 3.10+, MySQL (MYSQL_HOST / MYSQL_PORT / MYSQL_USER / MYSQL_PWD, defaults localhost / 3306 / root / localroot).
# Without --offline also: the built jars (mvn clean install) and Keycloak with the turfclub realm on :8080.
# The services are started (scripts/run-all.sh) with a fast relay, so the ~55,000 events post in minutes, not hours:
#   turfclub.outbox.batch-size=500  turfclub.outbox.poll-ms=250  turfclub.ar.import-ms=2000
# 14 services x 10 pooled connections exceed MySQL's default max_connections (151): the script raises it to 500
# BEFORE the services start (once they hold every connection, not even root can get in).
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
export MYSQL_PWD="${MYSQL_PWD:-localroot}"
MYSQL=(mysql --host="${MYSQL_HOST:-localhost}" --port="${MYSQL_PORT:-3306}" --user="${MYSQL_USER:-root}" -N -B)

OFFLINE=0
FROM=phase1
ARGS=()
while [[ $# -gt 0 ]]; do
  case "$1" in
    --offline) OFFLINE=1; shift ;;
    --from) FROM="$2"; shift 2 ;;
    --seed|--today|--scale) ARGS+=("$1" "$2"); shift 2 ;;
    -h|--help) sed -n '2,19p' "$0"; exit 0 ;;
    *) echo "unknown option $1 (see --help)"; exit 2 ;;
  esac
done
case "$FROM" in
  phase1) START=1 ;; post1) START=2 ;; phase2) START=3 ;; post2) START=4 ;; phase3) START=5 ;; checks) START=6 ;;
  *) echo "--from must be phase1, post1, phase2, post2, phase3 or checks"; exit 2 ;;
esac

# ---------------------------------------------------------------- python
VENV="$HERE/.venv"
if [[ ! -x "$VENV/bin/python" ]]; then
  echo "Creating $VENV ..."
  python3 -m venv "$VENV"
  "$VENV/bin/pip" install -q --upgrade pip
  "$VENV/bin/pip" install -q -r "$HERE/requirements.txt"
fi
PY=("$VENV/bin/python" "$HERE/seed_history.py")

up() { [[ "$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:$1/actuator/health" || true)" == "200" ]]; }

connections() {
  local max
  if ! max="$("${MYSQL[@]}" -e "SELECT @@max_connections" 2>/dev/null)"; then
    echo "Cannot connect to MySQL (too many connections?). Stop the services first:  bash scripts/run-all.sh stop"
    exit 1
  fi
  if [[ "$max" -lt 400 ]]; then
    echo "MySQL max_connections is $max - raising it to 500 for 14 services + TurfBot + this script (until MySQL restarts;"
    echo "  add 'max_connections = 500' under [mysqld] in my.cnf to keep it)"
    "${MYSQL[@]}" -e "SET GLOBAL max_connections = 500"
  fi
}

start_services() {
  if up 8102; then
    echo "== Services already running"
    return
  fi
  connections
  echo "== Starting the services with a fast outbox relay"
  ( cd "$ROOT" && JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Dturfclub.outbox.batch-size=500 -Dturfclub.outbox.poll-ms=250 -Dturfclub.ar.import-ms=2000" \
      bash scripts/run-all.sh )
  up 8102 || { echo "finance-gl-service (8102) is not UP - see logs/finance-gl-service.log"; exit 1; }
}

post() {
  if [[ $OFFLINE -eq 1 ]]; then
    "${PY[@]}" offline-relay
  else
    start_services
    "${PY[@]}" wait --timeout 5400
  fi
}

# ---------------------------------------------------------------- phase 1
if [[ $START -le 1 ]]; then
  if [[ $OFFLINE -eq 0 ]] && up 8102; then
    echo "The services are running. Stop them for phase 1 (their relays and the AR import would interleave with the"
    echo "history and the numbering would no longer repeat run to run):   bash scripts/run-all.sh stop"
    exit 1
  fi
  [[ $OFFLINE -eq 0 ]] && connections
  echo "== Phase 1: twelve months of business in every module"
  "${PY[@]}" phase1 ${ARGS[@]+"${ARGS[@]}"}
fi

if [[ $START -le 2 ]]; then
  echo "== Posting phase 1 to the GL (outbox relays) and importing receivables into AR"
  post
fi

if [[ $START -le 3 ]]; then
  echo "== Phase 2: customer receipts, bounced cheques, bank statements and bank fees"
  "${PY[@]}" phase2
fi

if [[ $START -le 4 ]]; then
  echo "== Posting phase 2"
  post
fi

if [[ $START -le 5 ]]; then
  echo "== Phase 3: monthly bank reconciliations and month-end soft close"
  "${PY[@]}" phase3
fi

echo "== Checks"
"${PY[@]}" check || echo "(some checks failed - see above)"
"${PY[@]}" report
if [[ $OFFLINE -eq 0 ]]; then
  echo
  echo "The services are still running with the fast relay settings; restart them normally when you like:"
  echo "  bash scripts/run-all.sh stop && bash scripts/run-all.sh"
fi
