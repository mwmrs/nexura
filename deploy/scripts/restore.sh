#!/bin/sh
# Restores database and bucket "media" from a snapshot of scripts/backup.sh (SPEC §17.2).
#
#   scripts/restore.sh --list                    list the snapshots
#   scripts/restore.sh --yes [--snapshot ID]     restore (default: the latest snapshot)
#
# REPLACES the database and the bucket contents: objects that are not in the snapshot are
# deleted. Needs a running stack with the bucket (scripts/garage-init.sh) and the SAME secrets
# as the backed-up installation (totp_encryption_key decrypts the 2FA secrets in the dump).
# The app is stopped during the restore and started again afterwards.
set -eu

deploy_dir=$(cd "$(dirname "$0")/.." && pwd)

snapshot=latest
confirmed=false
list=false
while [ $# -gt 0 ]; do
    case "$1" in
        --yes) confirmed=true ;;
        --list) list=true ;;
        --snapshot) snapshot=${2:?--snapshot needs an ID}; shift ;;
        *) echo "unknown option: $1" >&2; exit 2 ;;
    esac
    shift
done

. "$deploy_dir/scripts/backup-common.sh"

if [ ! -e "$repo/config" ]; then
    echo "no restic repository in $repo" >&2
    exit 1
fi
if $list; then
    restic snapshots
    exit 0
fi
if ! $confirmed; then
    echo "This replaces the database and the bucket \"media\". Run again with --yes." >&2
    exit 2
fi

echo "restore snapshot $snapshot"
restic restore "$snapshot" --target /stage
dump="$stage/stage/db/nexura.dump"
if [ ! -s "$dump" ] || [ ! -d "$stage/stage/media" ]; then
    echo "the snapshot holds no database dump or no media" >&2
    exit 1
fi

echo "stop    app"
docker compose stop nexura
echo "restore database"
# --create --clean drops and recreates the database "nexura" including its grants; the
# roles are cluster-wide and stay as scripts/db-init created them.
compose_run -v "$stage/stage:/stage:ro" backup-db \
    pg_restore --clean --if-exists --create --exit-on-error --dbname=postgres /stage/db/nexura.dump
echo "restore bucket media"
compose_run -v "$stage/stage:/stage:ro" backup-media sync /stage/media garage:media
echo "start   app"
docker compose up -d --wait nexura
