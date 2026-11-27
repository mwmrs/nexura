#!/bin/sh
# Fails if the ZAP JSON report has alerts of risk Medium or High (SPEC §19, M8) that are not
# ignored in .zap/rules.tsv. Every IGNORE there needs a reason in docs/security.md (DAST).
#
#   .zap/check.sh zap/zap-full.json
set -eu

report=${1:?usage: check.sh <zap-json-report>}
rules=$(dirname "$0")/rules.tsv

ignored=$(awk -F'\t' '$2 == "IGNORE" { print $1 }' "$rules" | jq -R . | jq -s .)
findings=$(jq -r --argjson ignored "$ignored" '
    [.site[].alerts[]
     | select((.riskcode | tonumber) >= 2 and (.pluginid as $id | $ignored | index($id) | not))]
    | .[] | "\(.pluginid)\t\(.riskdesc)\t\(.alert)\t\(.count) URL(s)"' "$report")

if [ -n "$findings" ]; then
    echo "ZAP findings of risk Medium or higher:" >&2
    printf '%s\n' "$findings" >&2
    exit 1
fi
echo "ZAP: no findings of risk Medium or higher"
