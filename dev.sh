#!/bin/sh
# Starts Nexura locally for development: PostgreSQL, Mailpit, Garage and the vips container
# from deploy/compose.dev.yaml, then Quarkus dev mode including the Vite dev server.
#
#   ./dev.sh          start (the dev database keeps its data)
#   ./dev.sh --reset  delete the dev database and media first, so the seed data is loaded again
#   ./dev.sh --stop   stop the containers
set -eu

root=$(cd "$(dirname "$0")" && pwd)
compose="docker compose -f $root/deploy/compose.dev.yaml"

case "${1:-}" in
    "") ;;
    --reset)
        echo "Deleting the dev database and media ..."
        $compose down -v
        ;;
    --stop)
        $compose stop
        exit 0
        ;;
    *)
        echo "usage: $0 [--reset | --stop]" >&2
        exit 2
        ;;
esac

if ! docker info >/dev/null 2>&1; then
    echo "Docker is not running." >&2
    exit 1
fi

# The full stack (deploy/compose.yaml) also listens on port 8080.
running=$(docker ps -q --filter label=com.docker.compose.project=nexura)
if [ -n "$running" ]; then
    echo "Stopping the full stack (project nexura), it blocks port 8080 ..."
    docker stop $running >/dev/null
fi

$compose up -d --wait --build
"$root/deploy/scripts/garage-init.sh" --dev >/dev/null

cat <<'EOF'

  Site:     http://localhost:8080          Login: http://localhost:8080/login
  Mailpit:  http://localhost:8025          S3 (Garage): http://localhost:3900, bucket media
  Users:    mitglied, team, beitrag, autorin, redaktion, admin
  Password: nexura-dev-passwort           (staff accounts set up 2FA on first login)

EOF

cd "$root"
exec mvn quarkus:dev -pl app -am
