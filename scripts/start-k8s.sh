#!/usr/bin/env bash

set -euo pipefail

cd "$(dirname "$0")/.."

docker info >/dev/null

if [[ -n "$(docker ps -q --filter label=com.docker.compose.project=aero-microservices)" ]]; then
    echo "Docker Compose microservices are running."
    echo "Stop them first: ./scripts/stop-microservices.sh"
    exit 1
fi

echo "Starting existing AERO Kubernetes cluster..."

docker start aero-control-plane

kubectl --context kind-aero wait \
    --for=condition=Ready \
    node --all \
    --timeout=180s

echo "Waiting for infrastructure..."

kubectl --context kind-aero -n aero rollout status \
    statefulset/postgres --timeout=180s

kubectl --context kind-aero -n aero rollout status \
    statefulset/kafka --timeout=180s

echo "Waiting for application services..."

kubectl --context kind-aero -n aero wait \
    --for=condition=Available \
    deployment --all \
    --timeout=300s

kubectl --context kind-aero get pods -n aero

echo ""
echo "AERO Platform: http://localhost:8080"
echo "Press Ctrl+C to stop port forwarding."

exec kubectl --context kind-aero -n aero port-forward \
    svc/api-gateway 8080:8080
