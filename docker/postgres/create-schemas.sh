#!/usr/bin/env bash
set -euo pipefail

psql \
  --username "$POSTGRES_USER" \
  --dbname "$POSTGRES_DB" \
  --set=ON_ERROR_STOP=1 \
  --set=database_name="$POSTGRES_DB" \
  --set=application_user="$APPLICATION_DB_USER" \
  --set=application_password="$APPLICATION_DB_PASSWORD" \
  --set=keycloak_user="$KEYCLOAK_DB_USER" \
  --set=keycloak_password="$KEYCLOAK_DB_PASSWORD" \
  <<'EOSQL'
BEGIN;

SELECT format('CREATE ROLE %I LOGIN', :'application_user')
WHERE NOT EXISTS (
    SELECT 1 FROM pg_roles
    WHERE rolname = :'application_user'
)
\gexec

SELECT format('CREATE ROLE %I LOGIN', :'keycloak_user')
WHERE NOT EXISTS (
    SELECT 1 FROM pg_roles
    WHERE rolname = :'keycloak_user'
)
\gexec

ALTER ROLE :"application_user"
    WITH LOGIN PASSWORD :'application_password';

ALTER ROLE :"keycloak_user"
    WITH LOGIN PASSWORD :'keycloak_password';

CREATE SCHEMA IF NOT EXISTS application
    AUTHORIZATION :"application_user";

CREATE SCHEMA IF NOT EXISTS keycloak
    AUTHORIZATION :"keycloak_user";

ALTER SCHEMA application OWNER TO :"application_user";
ALTER SCHEMA keycloak OWNER TO :"keycloak_user";

GRANT CONNECT ON DATABASE :"database_name"
    TO :"application_user", :"keycloak_user";

-- V1 creates the trusted citext extension.
GRANT CREATE ON DATABASE :"database_name"
    TO :"application_user";

COMMIT;
EOSQL