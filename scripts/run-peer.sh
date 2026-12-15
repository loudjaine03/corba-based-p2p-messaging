#!/usr/bin/env bash
# Starts one peer.  Usage: scripts/run-peer.sh <name> <ws-port> <ui-port> [more options]
# Example:            scripts/run-peer.sh loudjaine 7001 8001
set -euo pipefail
cd "$(dirname "$0")/.."
NAME=${1:?name}; WS=${2:-7001}; UI=${3:-8001}; shift $(( $# < 3 ? $# : 3 ))
exec java -jar backend/target/directtalk-peer.jar \
  --name "$NAME" --ws-port "$WS" --ui-port "$UI" \
  --ui-dir frontend/dist --data-dir "data/$NAME" "$@"
