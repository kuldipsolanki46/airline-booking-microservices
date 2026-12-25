#!/usr/bin/env bash

set -euo pipefail

echo "Stopping AERO Kubernetes cluster..."

docker stop -t 60 aero-control-plane

echo "Kubernetes stopped."
echo "Cluster configuration and storage preserved."
