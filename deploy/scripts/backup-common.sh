# Shared by backup.sh and restore.sh (sourced, not executed). Expects $deploy_dir.
#
# All helpers run as one-shot containers of the profile "backup" (compose.yaml) under the
# calling user, so the repository and the temporary files belong to whoever runs the script.

# Compose reads .env (and COMPOSE_FILE from it) from the project directory.
cd "$deploy_dir"

# Value of a setting: environment, else deploy/.env, else the default.
setting() {
    eval "value=\${$1:-}"
    if [ -z "$value" ] && [ -f .env ]; then
        value=$(sed -n "s/^$1=//p" .env | tail -n 1)
    fi
    printf '%s' "${value:-$2}"
}

if [ ! -e secrets/restic_password ]; then
    echo "secrets/restic_password is missing: run scripts/init-secrets.sh" >&2
    exit 1
fi

repo=$(setting NEXURA_BACKUP_REPO ./backup)
mkdir -p "$repo"
chmod 700 "$repo"
repo=$(cd "$repo" && pwd)

# Plain-text copies of database and media live here (mktemp: mode 0700) until the script
# ends. Inside deploy/ rather than /tmp, which may be a small tmpfs.
stage=$(mktemp -d "$deploy_dir/.backup-stage.XXXXXX")
trap 'rm -rf "$stage"' EXIT
trap 'exit 130' INT TERM

compose_run() {
    docker compose --progress quiet run --rm -T --no-deps --user "$(id -u):$(id -g)" "$@"
}

restic() {
    compose_run -v "$repo:/repo" -v "$stage:/stage" backup-restic --no-cache "$@"
}
