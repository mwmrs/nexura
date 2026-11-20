#!/bin/bash
# Read-only account for the importer (SPEC §16.1), password from the secret wp_db_password.
# Runs once from docker-entrypoint-initdb.d after the subset has been loaded.
pw=$(cat /run/secrets/wp_db_password)
docker_process_sql --database=mysql <<SQL
CREATE USER 'nexura_import'@'%' IDENTIFIED BY '${pw//\'/\'\'}';
GRANT SELECT ON \`wordpress\`.* TO 'nexura_import'@'%';
SQL
