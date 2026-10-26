#!/bin/sh
# Creates the database roles with least privilege. Executed once by the
# postgres image entrypoint (docker-entrypoint-initdb.d) on an empty data directory.
#
#   nexura_migrator  owns schema "nexura"; DDL; used only by Flyway
#   nexura_app       DML only (grants come from the Flyway baseline)
#
# Passwords are read from files (Docker secrets), never from arguments.
set -eu

: "${POSTGRES_DB:?}"
: "${NEXURA_DB_MIGRATOR_PASSWORD_FILE:?}"
: "${NEXURA_DB_APP_PASSWORD_FILE:?}"

migrator_pw=$(cat "$NEXURA_DB_MIGRATOR_PASSWORD_FILE")
app_pw=$(cat "$NEXURA_DB_APP_PASSWORD_FILE")

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
     -v db="$POSTGRES_DB" -v migrator_pw="$migrator_pw" -v app_pw="$app_pw" <<'SQL'
CREATE ROLE nexura_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'migrator_pw';
CREATE ROLE nexura_app      LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'app_pw';

REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT, TEMPORARY ON DATABASE :"db" TO nexura_migrator, nexura_app;

REVOKE ALL ON SCHEMA public FROM PUBLIC;

CREATE SCHEMA nexura AUTHORIZATION nexura_migrator;
GRANT USAGE ON SCHEMA nexura TO nexura_app;

ALTER ROLE nexura_migrator SET search_path = nexura;
ALTER ROLE nexura_app      SET search_path = nexura;
SQL
