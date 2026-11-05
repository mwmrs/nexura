#!/bin/sh
# Lighthouse check of the default theme (SPEC §19, M5): SEO and accessibility must reach 90 on
# mobile and desktop. Runs Lighthouse with Chromium in a container against a running Nexura,
# normally the dev stack with seed data (./dev.sh).
#
#   deploy/scripts/lighthouse.sh [base-url]     default http://localhost:8080
#
# Reports (HTML and JSON) go to target/lighthouse/. The exit code is 1 if a page misses the
# threshold. The search page is deliberately noindex, so only its accessibility counts. Lighthouse
# does not audit error pages (404), so they are not in the list.
set -eu

base=${1:-http://localhost:8080}
root=$(cd "$(dirname "$0")/../.." && pwd)
out="$root/target/lighthouse"
# Pinned like the other tool images (CI pins by digest)
image="node:24-alpine@sha256:8a32c8cf649a49915a66e81e7a609223c708d0adabf288ee3f4077d765542f85"
lighthouse="lighthouse@13.5.0"

# Paths from the seed data (core/src/main/resources/db/seed/R__seed.sql); the post's address
# depends on the permalink pattern, so it is taken from the front page.
post=$(curl -fsS "$base/" | grep -o 'href="/[0-9]\{4\}/[0-9]\{2\}/[a-z0-9-]*"' | head -1 | cut -d'"' -f2)
if [ -z "$post" ]; then
    echo "No post found on $base/ - is Nexura running with seed data?" >&2
    exit 1
fi
pages="front:/ post:$post page:/ueber-uns category:/category/neuigkeiten tag:/tag/termine author:/author/ada-admin search:/search?q=nexura"

mkdir -p "$out"
docker run --rm --network host -v "$out:/out" -e PAGES="$pages" -e BASE="$base" -e LH="$lighthouse" "$image" sh -ec '
    apk add --no-cache --quiet chromium >/dev/null 2>&1
    export CHROME_PATH=/usr/bin/chromium-browser
    npm install --global --silent "$LH" >/dev/null 2>&1
    status=0
    printf "%-10s %-8s %5s %5s %5s %5s\n" page form a11y seo bp perf
    for entry in $PAGES; do
        name=${entry%%:*}
        path=${entry#*:}
        for form in mobile desktop; do
            preset=""
            [ "$form" = desktop ] && preset="--preset=desktop"
            lighthouse "$BASE$path" $preset --quiet --output=json --output=html \
                --output-path="/out/$name-$form" \
                --chrome-flags="--headless=new --no-sandbox --disable-gpu" >/dev/null 2>&1 || true
            scores=$(node -e "
                const r = require(\"/out/$name-$form.report.json\");
                const s = k => Math.round(r.categories[k].score * 100);
                console.log([\"accessibility\", \"seo\", \"best-practices\", \"performance\"].map(s).join(\" \"));
            ")
            set -- $scores
            printf "%-10s %-8s %5s %5s %5s %5s\n" "$name" "$form" "$1" "$2" "$3" "$4"
            if [ "$1" -lt 90 ] || { [ "$name" != search ] && [ "$2" -lt 90 ]; }; then
                status=1
            fi
        done
    done
    exit $status
'
