#!/bin/sh
# Stops an app started with start.sh.
cd "$(dirname "$0")" || exit 1
[ -f server.pid ] || exit 0
pid=$(cat server.pid)
if tr '\0' ' ' < "/proc/$pid/cmdline" 2>/dev/null | grep -q dispatch-copilot; then
  kill "$pid"
  while kill -0 "$pid" 2>/dev/null; do sleep 1; done
fi
rm -f server.pid
