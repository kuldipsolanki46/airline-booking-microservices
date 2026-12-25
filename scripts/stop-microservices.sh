#!/usr/bin/env bash

set -euo pipefail

cd "$(dirname "$0")/.."

echo "Stopping AERO microservices..."

docker compose \
    --env-file .env.microservices \
    -f compose.microservices.yaml \
    stop

echo "AERO stopped. Persistent data preserved."
