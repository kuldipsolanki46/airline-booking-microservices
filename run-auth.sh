#!/usr/bin/env bash

set -euo pipefail

cd "$(dirname "$0")"

set -a
source .env.auth
set +a

export AUTH_PRIVATE_KEY="file:$PWD/auth-service/keys/private.pem"
export AUTH_PUBLIC_KEY="file:$PWD/auth-service/keys/public.pem"

exec ./mvnw -pl auth-service spring-boot:run