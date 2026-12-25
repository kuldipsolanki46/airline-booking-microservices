#!/usr/bin/env bash

set -e

cd "$(dirname "$0")"

set -a
source .env
set +a

exec ./mvnw -pl legacy-monolith spring-boot:run
