#!/bin/sh
# Public HTTPS link to the running dashboard through a Cloudflare quick tunnel (free, no account).
#   ./tunnel.sh        start it in the background and print the link (a new random link each start)
#   ./tunnel.sh stop   close it
# Anyone with the link can use the dashboard; start the app with DISPATCH_PASSWORD=... ./start.sh to require a password.
cd "$(dirname "$0")" || exit 1
CF="${CLOUDFLARED:-$HOME/.local/bin/cloudflared}"
PORT="${PORT:-8085}"
if [ -f tunnel.pid ]; then kill "$(cat tunnel.pid)" 2>/dev/null; rm -f tunnel.pid; fi
[ "$1" = stop ] && echo "Tunnel closed." && exit 0
curl -sf "http://localhost:$PORT/api/health" >/dev/null || { echo "The app is not running on port $PORT: run ./start.sh first."; exit 1; }
: > tunnel.log
setsid nohup "$CF" tunnel --no-autoupdate --url "http://localhost:$PORT" > tunnel.log 2>&1 < /dev/null &
echo $! > tunnel.pid
i=0
while [ $i -lt 40 ]; do
  URL=$(grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' tunnel.log | head -1)
  [ -n "$URL" ] && echo "$URL" > tunnel.url && echo "Public link: $URL" && exit 0
  i=$((i + 1)); sleep 1
done
echo "The tunnel did not start:"; tail -5 tunnel.log; exit 1
