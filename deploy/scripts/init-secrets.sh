#!/bin/sh
# Generates the secrets for the Compose stack in deploy/secrets/ and creates
# deploy/garage.toml from the example. Existing files are never overwritten.
set -eu

deploy_dir=$(cd "$(dirname "$0")/.." && pwd)
secrets_dir="$deploy_dir/secrets"

umask 077
mkdir -p "$secrets_dir"
chmod 700 "$secrets_dir"

hex() { od -An -tx1 -N"$1" /dev/urandom | tr -d ' \n'; }

create() {
    file="$secrets_dir/$1"
    if [ -e "$file" ]; then
        echo "keep    $1"
    else
        printf '%s' "$2" > "$file"
        echo "create  $1"
    fi
    # Readable inside the containers (non-root UIDs); the directory itself stays 0700.
    chmod 444 "$file"
}

create postgres_password      "$(hex 32)"
create db_migrator_password   "$(hex 32)"
create db_app_password        "$(hex 32)"
create garage_rpc_secret      "$(hex 32)"
create garage_admin_token     "$(hex 32)"
create s3_access_key          "GK$(hex 12)"
create s3_secret_key          "$(hex 32)"
create totp_encryption_key    "$(hex 32)"
create ip_hash_key            "$(hex 32)"
create csrf_key               "$(hex 32)"
# SMTP password of the mail account; empty if the server needs no login. Fill in by hand.
create smtp_password          ""
# OpenRouter API key for AI alt texts (#101); empty keeps the feature off. Fill in by hand.
create openrouter_api_key     ""
# Encrypts the backup repository (scripts/backup.sh). Keep a copy offline: without it
# no backup can be restored.
create restic_password        "$(hex 32)"

if [ ! -e "$deploy_dir/garage.toml" ]; then
    cp "$deploy_dir/garage.toml.example" "$deploy_dir/garage.toml"
    chmod 644 "$deploy_dir/garage.toml"  # contains no secrets; read by the Garage UID
    echo "create  garage.toml"
fi
