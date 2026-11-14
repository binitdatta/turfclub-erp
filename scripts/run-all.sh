#!/usr/bin/env bash
# Starts every delivered service in the background from the built jars; logs go to logs/<service>.log
#   bash scripts/run-all.sh          # start (run "mvn clean install" first)
#   bash scripts/run-all.sh stop     # stop them again
# Prerequisites: JDK 21, MySQL with database/ applied, Keycloak with the turfclub realm on :8080.
set -uo pipefail
cd "$(dirname "$0")/.."
SERVICES="core-service finance-gl-service horse-registry-service racing-participants-service racing-operations-service wagering-service prizes-settlement-service membership-service hospitality-service inventory-service procurement-service finance-ap-service finance-ar-service treasury-service"
mkdir -p logs

if [[ "${1:-start}" == "stop" ]]; then
  for s in $SERVICES; do
    if [[ -f "logs/$s.pid" ]]; then
      kill "$(cat "logs/$s.pid")" 2>/dev/null && echo "stopped $s"
      rm -f "logs/$s.pid"
    fi
  done
  exit 0
fi

for s in $SERVICES; do
  jar="$s/target/$s-1.0.0-SNAPSHOT.jar"
  if [[ ! -f "$jar" ]]; then
    echo "missing $jar - run: mvn clean install"; exit 1
  fi
  if [[ -f "logs/$s.pid" ]] && kill -0 "$(cat "logs/$s.pid")" 2>/dev/null; then
    echo "$s already running (pid $(cat "logs/$s.pid"))"; continue
  fi
  nohup java -jar "$jar" > "logs/$s.log" 2>&1 &
  echo $! > "logs/$s.pid"
  echo "started $s (pid $!, log logs/$s.log)"
done

echo "waiting for the services to report UP ..."
for port in 8101 8102 8103 8104 8105 8106 8107 8108 8109 8110 8111 8112 8113 8114; do
  status=000
  for i in $(seq 1 60); do
    status=$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:$port/actuator/health")
    [[ "$status" == "200" ]] && break
    sleep 2
  done
  echo "  :$port -> $status"
done
echo "Portal: http://localhost:8101   (stop with: bash scripts/run-all.sh stop)"
