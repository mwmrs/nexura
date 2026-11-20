#!/bin/sh
# Prints the WordPress password test vectors for LegacyPasswordsTest (see the .php file).
#   core/src/test/php/wp-password-vectors.sh <path to a WordPress wp-includes directory>
set -eu
[ $# -eq 1 ] && [ -f "$1/class-phpass.php" ] || { echo "usage: $0 <wp-includes>" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
exec docker run --rm --network none --read-only \
    -v "$here/wp-password-vectors.php:/vectors.php:ro" -v "$(cd "$1" && pwd):/wp-includes:ro" \
    php:8.4-cli-alpine@sha256:af068e577aaaf473344a53254078f6daa8e3d482cd6d6050e6da5786763cc5b4 \
    php /vectors.php /wp-includes
