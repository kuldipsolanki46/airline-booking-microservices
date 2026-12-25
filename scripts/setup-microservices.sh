#!/bin/bash

set -euo pipefail

cd "$(dirname "$0")/.."

umask 077

if [ ! -f .env.microservices ]; then

    cat > .env.microservices <<EOF
POSTGRES_PASSWORD=$(openssl rand -hex 24)
AUTH_DB_PASSWORD=$(openssl rand -hex 24)
FLIGHT_DB_PASSWORD=$(openssl rand -hex 24)
BOOKING_DB_PASSWORD=$(openssl rand -hex 24)
NOTIFICATION_DB_PASSWORD=$(openssl rand -hex 24)
INTERNAL_BOOKING_PASSWORD=$(openssl rand -hex 24)
LOCAL_UID=$(id -u)
LOCAL_GID=$(id -g)
EOF

    echo "Environment credentials generated."

else
    echo "Existing environment credentials preserved."
fi

mkdir -p auth-service/keys/docker

if [ ! -f auth-service/keys/docker/private.pem ]; then

    openssl genpkey \
        -algorithm RSA \
        -pkeyopt rsa_keygen_bits:2048 \
        -out auth-service/keys/docker/private.pem

fi

openssl pkey \
    -in auth-service/keys/docker/private.pem \
    -pubout \
    -out auth-service/keys/docker/public.pem

chmod 600 auth-service/keys/docker/private.pem
chmod 644 auth-service/keys/docker/public.pem

echo "RSA keys configured."
echo "AERO microservices setup complete."