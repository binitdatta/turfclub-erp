#!/usr/bin/env bash
# Starts every delivered service in the background from the built jars; logs go to logs/<service>.log
#   bash scripts/run-all.sh          # start (run "mvn clean install" first)
#   bash scripts/run-all.sh stop     # stop them again
# Prerequisites: JDK 21, MySQL with database/ applied, Keycloak with the turfclub realm on :8080.
# TurfBot (chatbot/, port 8120) is started too when chatbot/.venv exists (see chatbot/README.md).
# The AI Workforce (workforce/, port 8121, with its 24/7 scheduler) is started when workforce/.venv exists (see workforce/README.md).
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
  if [[ -f logs/chatbot.pid ]]; then kill "$(cat logs/chatbot.pid)" 2>/dev/null && echo "stopped chatbot"; rm -f logs/chatbot.pid; fi
  if [[ -f logs/workforce.pid ]]; then kill "$(cat logs/workforce.pid)" 2>/dev/null && echo "stopped workforce"; rm -f logs/workforce.pid; fi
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
if [[ -x chatbot/.venv/bin/python ]]; then
  if [[ -f logs/chatbot.pid ]] && kill -0 "$(cat logs/chatbot.pid)" 2>/dev/null; then
    echo "chatbot already running (pid $(cat logs/chatbot.pid))"
  else
    # newline-separated so "&" backgrounds only python, and $! is python's pid (what "stop" kills)
    (
      cd chatbot || exit 1
      nohup .venv/bin/python run.py > ../logs/chatbot.log 2>&1 &
      echo $! > ../logs/chatbot.pid
    )
    echo "started chatbot (pid $(cat logs/chatbot.pid), log logs/chatbot.log)"
  fi
  status=000
  for i in $(seq 1 30); do
    status=$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:8120/health")
    [[ "$status" == "200" ]] && break
    sleep 1
  done
  echo "  :8120 -> $status"
else
  echo "chatbot not started (no chatbot/.venv - see chatbot/README.md)"
fi
if [[ -x workforce/.venv/bin/python ]]; then
  if [[ -f logs/workforce.pid ]] && kill -0 "$(cat logs/workforce.pid)" 2>/dev/null; then
    echo "workforce already running (pid $(cat logs/workforce.pid))"
  else
    # newline-separated so "&" backgrounds only python, and $! is python's pid (what "stop" kills)
    (
      cd workforce || exit 1
      nohup .venv/bin/python run.py > ../logs/workforce.log 2>&1 &
      echo $! > ../logs/workforce.pid
    )
    echo "started workforce (pid $(cat logs/workforce.pid), log logs/workforce.log)"
  fi
  status=000
  for i in $(seq 1 30); do
    status=$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:8121/health")
    [[ "$status" == "200" ]] && break
    sleep 1
  done
  echo "  :8121 -> $status"
else
  echo "workforce not started (no workforce/.venv - see workforce/README.md)"
fi
echo "Portal: http://localhost:8101   TurfBot: http://localhost:8120   AI Workforce: http://localhost:8121   (stop with: bash scripts/run-all.sh stop)"