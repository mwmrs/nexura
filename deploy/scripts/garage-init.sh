#!/bin/sh
# One-time Garage setup after the first `docker compose up`:
# bucket "media" (private) and an access key that may use only this bucket.
# The single-node layout is applied by the server itself (--single-node).
# Idempotent: existing bucket or key are kept.
set -eu

deploy_dir=$(cd "$(dirname "$0")/.." && pwd)
secrets_dir="$deploy_dir/secrets"
garage() { docker compose -f "$deploy_dir/compose.yaml" exec -T garage /garage "$@"; }

access_key=$(cat "$secrets_dir/s3_access_key")
secret_key=$(cat "$secrets_dir/s3_secret_key")

garage health

garage bucket info media >/dev/null 2>&1 || garage bucket create media
garage key info nexura-app >/dev/null 2>&1 \
    || garage key import --yes -n nexura-app "$access_key" "$secret_key"
# Read/write on "media" only; no owner rights (cannot change bucket settings), no other buckets.
garage bucket allow --read --write media --key nexura-app
garage key deny --create-bucket nexura-app 2>/dev/null || true

garage bucket info media
