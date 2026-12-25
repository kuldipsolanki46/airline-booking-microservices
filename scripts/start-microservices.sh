#!/usr/bin/env bash

set -euo pipefail

cd "$(dirname "$0")/.."

docker info >/dev/null

if [[ "$(docker inspect -f '{{.State.Running}}' aero-control-plane 2>/dev/null || true)" == "true" ]]; then
    echo "Kubernetes is running. Stop it first:"
    echo "./scripts/stop-k8s.sh"
    exit 1
fi

echo "Preparing AERO credentials and RSA keys..."

bash scripts/setup-microservices.sh

echo "Starting AERO microservices..."

docker compose \
    --env-file .env.microservices \
    -f compose.microservices.yaml \
    up -d --wait --wait-timeout 300 "$@"

docker compose \
    --env-file .env.microservices \
    -f compose.microservices.yaml ps

echo ""
echo "AERO Platform: http://localhost:8080"
