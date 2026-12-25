#!/bin/bash

set -e

psql \
    --username "$POSTGRES_USER" \
    --dbname "$POSTGRES_DB" \
    -v ON_ERROR_STOP=1 \
    -v auth_password="$AUTH_DB_PASSWORD" \
    -v flight_password="$FLIGHT_DB_PASSWORD" \
    -v booking_password="$BOOKING_DB_PASSWORD" \
    -v notification_password="$NOTIFICATION_DB_PASSWORD" <<'SQL'

CREATE ROLE auth_user LOGIN PASSWORD :'auth_password';
CREATE DATABASE auth_db OWNER auth_user;

CREATE ROLE flight_user LOGIN PASSWORD :'flight_password';
CREATE DATABASE flight_db OWNER flight_user;

CREATE ROLE booking_user LOGIN PASSWORD :'booking_password';
CREATE DATABASE booking_db OWNER booking_user;

CREATE ROLE notification_user LOGIN PASSWORD :'notification_password';
CREATE DATABASE notification_db OWNER notification_user;

REVOKE CONNECT ON DATABASE auth_db FROM PUBLIC;
REVOKE CONNECT ON DATABASE flight_db FROM PUBLIC;
REVOKE CONNECT ON DATABASE booking_db FROM PUBLIC;
REVOKE CONNECT ON DATABASE notification_db FROM PUBLIC;

SQL