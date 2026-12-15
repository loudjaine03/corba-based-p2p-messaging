#!/usr/bin/env bash
# Starts 4 peers on THIS computer: loudjaine, user1, user2, user3.
# Each one has its OWN MongoDB database (directtalk_loudjaine, directtalk_user1, ...)
# and its OWN key store (data/<name>/keystore.json).
# Open http://127.0.0.1:8001, :8002, :8003 and :8004 in four browser windows.
# Press Ctrl+C to stop all of them.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p logs
pids=()
for p in "loudjaine 7001 8001" "user1 7002 8002" "user2 7003 8003" "user3 7004 8004"; do
  set -- $p
  scripts/run-peer.sh "$1" "$2" "$3" --host 127.0.0.1 "${@:4}" > "logs/$1.log" 2>&1 &
  pids+=($!)
  echo "Started $1 -> http://127.0.0.1:$3   (log: logs/$1.log)"
done
trap 'kill ${pids[*]} 2>/dev/null; wait' INT TERM
wait
