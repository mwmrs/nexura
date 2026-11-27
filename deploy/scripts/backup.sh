#!/bin/sh
# Encrypted backup of the Compose stack (SPEC §17.2): database dump and a mirror of the
# bucket "media" go into ONE restic snapshot, so both always belong together. The repository
# is a local directory (NEXURA_BACKUP_REPO); it is created on the first run. Afterwards old
# snapshots are removed according to the retention settings and the repository is checked.
#
#   scripts/backup.sh
#
# Settings come from the environment, else from deploy/.env (see .env.example):
#   NEXURA_BACKUP_REPO          repository directory (default: ./backup, relative to deploy/)
#   NEXURA_BACKUP_KEEP_DAILY    daily snapshots to keep (default 7)
#   NEXURA_BACKUP_KEEP_WEEKLY   weekly snapshots to keep (default 4)
#   NEXURA_BACKUP_KEEP_MONTHLY  monthly snapshots to keep (default 12)
#
# The password is the Docker secret secrets/restic_password. The database is dumped before the
# bucket is copied: media are only soft-deleted, so every object the dump refers to is still
# there; uploads in between only add objects nobody refers to yet.
set -eu

deploy_dir=$(cd "$(dirname "$0")/.." && pwd)
. "$deploy_dir/scripts/backup-common.sh"

keep_daily=$(setting NEXURA_BACKUP_KEEP_DAILY 7)
keep_weekly=$(setting NEXURA_BACKUP_KEEP_WEEKLY 4)
keep_monthly=$(setting NEXURA_BACKUP_KEEP_MONTHLY 12)

if [ ! -e "$repo/config" ]; then
    echo "init    restic repository in $repo"
    restic init
fi

mkdir "$stage/db" "$stage/media"
echo "dump    database"
compose_run -v "$stage:/stage" backup-db pg_dump --format=custom --dbname=nexura --file=/stage/db/nexura.dump
echo "copy    bucket media"
compose_run -v "$stage:/stage" backup-media sync garage:media /stage/media

echo "backup  snapshot"
restic backup --tag nexura /stage
echo "forget  daily=$keep_daily weekly=$keep_weekly monthly=$keep_monthly"
restic forget --prune --keep-daily "$keep_daily" --keep-weekly "$keep_weekly" --keep-monthly "$keep_monthly"
restic check
