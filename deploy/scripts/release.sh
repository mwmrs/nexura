#!/bin/sh
# Makes a release: sets the version in all POMs and in admin/package.json, commits
# "Release X.Y.Z", tags vX.Y.Z, then moves on to the next development version
# X.Y.(Z+1)-SNAPSHOT in a second commit. Pushes nothing (see docs/operations.md).
#
#   deploy/scripts/release.sh 1.0.0
#   deploy/scripts/release.sh 1.1.0 1.1.1-SNAPSHOT   # explicit next version
set -eu

# Pinned: run on demand only, not part of the build.
versions_plugin=org.codehaus.mojo:versions-maven-plugin:2.19.1

release=${1:-}
case "$release" in
    [0-9]*.[0-9]*.[0-9]*) ;;
    *) echo "usage: $0 X.Y.Z [next version]" >&2; exit 2 ;;
esac
if ! echo "$release" | grep -Eq '^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$'; then
    echo "not a release version (X.Y.Z): $release" >&2
    exit 2
fi
patch=${release##*.}
next=${2:-${release%.*}.$((patch + 1))-SNAPSHOT}

repo=$(cd "$(dirname "$0")/../.." && pwd)
cd "$repo"

if [ "$(git rev-parse --abbrev-ref HEAD)" != main ]; then
    echo "releases are made on main" >&2
    exit 1
fi
if [ -n "$(git status --porcelain)" ]; then
    echo "the working tree is not clean" >&2
    exit 1
fi
if git rev-parse -q --verify "refs/tags/v$release" >/dev/null; then
    echo "tag v$release exists" >&2
    exit 1
fi

set_version() {
    mvn -B -q "$versions_plugin:set" -DnewVersion="$1" -DgenerateBackupPoms=false -DprocessAllModules=true
    (cd admin && npm version "$1" --no-git-tag-version --allow-same-version >/dev/null)
    git add -- pom.xml '*/pom.xml' '*/*/pom.xml' admin/package.json admin/package-lock.json
}

set_version "$release"
git commit -q -m "Release $release"
git tag -a "v$release" -m "Nexura $release"

set_version "$next"
git commit -q -m "Prepare next development version $next"

echo "released $release (tag v$release), now at $next"
echo "check, then: git push origin main v$release"
echo "image: CI publishes ghcr.io/mwmrs/nexura:$release; deploy by the digest in the run summary"
