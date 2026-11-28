#!/usr/bin/env bash
# Rebuild and restart the dev server on port 8085 with a scratch database (does not touch port 8080).
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME=~/.local/opt/jdk-21 PATH=~/.local/opt/jdk-21/bin:~/.local/opt/maven/bin:$PATH
mvn -q -DskipTests package
PID=$(ss -ltnp | grep ':8085 ' | sed -E 's/.*pid=([0-9]+).*/\1/' || true)
[ -n "$PID" ] && kill "$PID" && sleep 2
mkdir -p /tmp/claude-1002/dispatch-run
[ "$1" = "--fresh" ] && rm -f /tmp/claude-1002/dispatch-run/db*
nohup java -jar target/dispatch-copilot-0.1.0.jar --server.port=8085 \
  --dispatch.db.url="jdbc:h2:file:/tmp/claude-1002/dispatch-run/db;DB_CLOSE_ON_EXIT=FALSE" \
  > /tmp/claude-1002/dispatch-run/server.log 2>&1 &
for i in $(seq 1 60); do curl -sf localhost:8085/api/health >/dev/null && echo "up" && exit 0; sleep 1; done
echo "server did not start"; tail -30 /tmp/claude-1002/dispatch-run/server.log; exit 1
