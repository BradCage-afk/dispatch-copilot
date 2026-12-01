#!/bin/sh
# Public HTTPS link to the running dashboard through a Cloudflare quick tunnel (free, no account).
#   ./tunnel.sh        start it in the background and print the link (a new random link each start)
#   ./tunnel.sh stop   close it
#   ./tunnel.sh worker point the permanent Worker address at the running tunnel again
# With a Cloudflare API token in ~/.config/dispatch-copilot/cloudflare.env (CLOUDFLARE_API_TOKEN=...), it also points
# the permanent Worker address (cloudflare/worker.js, https://dispatch-copilot.<subdomain>.workers.dev) at the new link.
# Anyone with the link can use the dashboard; start the app with DISPATCH_PASSWORD=... ./start.sh to require a password.
cd "$(dirname "$0")" || exit 1
CF="${CLOUDFLARED:-$HOME/.local/bin/cloudflared}"
PORT="${PORT:-8085}"
update_worker() {
  ENV_FILE="$HOME/.config/dispatch-copilot/cloudflare.env"
  [ -f "$ENV_FILE" ] || { echo "(No Cloudflare token in $ENV_FILE: share the tunnel link above.)"; return 0; }
  set -a; . "$ENV_FILE"; set +a
  [ -d cloudflare/node_modules ] || (cd cloudflare && npm install --silent >/dev/null 2>&1)
  # the tunnel's DNS name can take a few seconds to resolve at Cloudflare's edge
  sleep 5
  OUT=$(cd cloudflare && npx wrangler deploy --var "ORIGIN:$1" 2>&1)
  W=$(printf '%s\n' "$OUT" | grep -o 'https://[a-zA-Z0-9.-]*\.workers\.dev' | head -1)
  if [ -n "$W" ]; then echo "$W" > worker.url; echo "Permanent link: $W"
  else echo "Could not update the Worker:"; printf '%s\n' "$OUT" | tail -8; fi
}

if [ "$1" = worker ]; then   # re-point the Worker at the running tunnel without restarting it
  [ -f tunnel.url ] || { echo "No tunnel running: run ./tunnel.sh"; exit 1; }
  update_worker "$(cat tunnel.url)"; exit 0
fi
if [ -f tunnel.pid ]; then kill "$(cat tunnel.pid)" 2>/dev/null; rm -f tunnel.pid; fi
[ "$1" = stop ] && rm -f tunnel.url && echo "Tunnel closed." && exit 0
curl -sf "http://localhost:$PORT/api/health" >/dev/null || { echo "The app is not running on port $PORT: run ./start.sh first."; exit 1; }

: > tunnel.log
setsid nohup "$CF" tunnel --no-autoupdate --url "http://localhost:$PORT" > tunnel.log 2>&1 < /dev/null &
echo $! > tunnel.pid
i=0
while [ $i -lt 40 ]; do
  URL=$(grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' tunnel.log | head -1)
  if [ -n "$URL" ]; then
    echo "$URL" > tunnel.url
    echo "Tunnel link: $URL"
    update_worker "$URL"
    exit 0
  fi
  i=$((i + 1)); sleep 1
done
echo "The tunnel did not start:"; tail -5 tunnel.log; exit 1
