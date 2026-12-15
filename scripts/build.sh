#!/usr/bin/env bash
# Builds the web UI and the Java peer service.
set -euo pipefail
cd "$(dirname "$0")/.."
echo "== Building web UI =="
(cd frontend && npm install && npm run build)
echo "== Building peer service (runs all tests) =="
(cd backend && mvn package)
echo "Done: backend/target/directtalk-peer.jar and frontend/dist/"
