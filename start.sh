#!/bin/sh
# Builds the app and runs it in the background, so it keeps going after you log out.
# Port: 8085 by default (PORT=8080 ./start.sh to change), localhost only. Data lives in ./data.
cd "$(dirname "$0")" || exit 1
[ -d "$HOME/.local/opt/jdk-21" ] && export JAVA_HOME="$HOME/.local/opt/jdk-21"
[ -d "$HOME/.local/opt/maven/bin" ] && export PATH="$HOME/.local/opt/maven/bin:$PATH"
PORT="${PORT:-8085}"
# Listen on this machine only (reach it through an SSH tunnel). ADDRESS=0.0.0.0 exposes it to the network,
# where anyone could use it: there is no login.
ADDRESS="${ADDRESS:-127.0.0.1}"
./stop.sh
mvn -q -DskipTests clean package || exit 1
setsid nohup "${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar target/dispatch-copilot-0.1.0.jar --server.port="$PORT" --server.address="$ADDRESS" > server.log 2>&1 < /dev/null &
echo $! > server.pid
i=0
while [ $i -lt 90 ]; do
  grep -q 'Started DispatchApplication' server.log && echo "Running at http://localhost:$PORT" && exit 0
  kill -0 "$(cat server.pid)" 2>/dev/null || break
  i=$((i + 1)); sleep 1
done
echo "It did not start:"; tail -5 server.log; exit 1
