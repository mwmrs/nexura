#!/bin/sh
# Converts images that Nexura does not accept (AVIF, HEIC/HEIF) to JPEG and scales down JPEG and PNG
# with more pixels than allowed, for the importer's --wp-replacements-dir.
#
#   importer/dev/convert-images.sh <source-dir> <url-prefix> <target-dir> [max-pixels]
#   importer/dev/convert-images.sh /srv/wp/uploads /wp-content/uploads /srv/replacements
#
# Every result is <target><url-prefix>/<path>.jpg (foto.heic.jpg, riesig.jpg.jpg). max-pixels is
# NEXURA_MEDIA_MAX_PIXELS (default 25000000). The type comes from the file's first bytes, not its
# name. Rotation is applied. Only reads the source; existing results are kept. Needs ImageMagick
# with libheif (AVIF, HEIC). The same input gives the same bytes, so a second import recognises it.
set -eu

if [ $# -lt 3 ] || [ $# -gt 4 ]; then
    sed -n '2,11p' "$0" | sed 's/^# \{0,1\}//' >&2
    exit 2
fi
source=${1%/}
prefix=$(printf '%s' "$2" | sed 's#^/*##; s#/*$##')
target=${3%/}
max=${4:-25000000}
[ -d "$source" ] || { echo "source directory not found: $source" >&2; exit 1; }
[ -n "$prefix" ] || { echo "url prefix must not be empty" >&2; exit 2; }
case $max in '' | *[!0-9]*) echo "max-pixels must be a number: $max" >&2; exit 2 ;; esac
if command -v magick >/dev/null; then im=magick id="magick identify"
elif command -v convert >/dev/null && command -v identify >/dev/null; then im=convert id=identify; else
    echo "ImageMagick is required" >&2; exit 1
fi
for format in AVIF HEIC; do
    $im -list format | grep -q "^ *$format\*\{0,1\} .*r" || { echo "ImageMagick cannot read $format" >&2; exit 1; }
done

umask 077
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT INT TERM
failed=0

# "avif", "heic" ... for ISO base media files, "jpeg"/"png" by signature, else empty.
kind() {
    case $(od -An -tx1 -N4 "$1" | tr -d ' \n') in
        ffd8ff*) echo jpeg; return ;;
        89504e47) echo png; return ;;
    esac
    [ "$(dd if="$1" bs=1 skip=4 count=4 2>/dev/null)" = ftyp ] || return 0
    case $(dd if="$1" bs=1 skip=8 count=4 2>/dev/null) in
        avif | avis) echo avif ;;
        heic | heix | heim | heis | mif1 | msf1) echo heic ;;
    esac
}

find "$source" -type f -print > "$work/files"
while IFS= read -r file; do
    rel=${file#"$source"/}
    type=$(kind "$file")
    case $type in avif | heic | jpeg | png) ;; *) continue ;; esac
    size=$($id -format '%w %h\n' "$file[0]" 2>/dev/null | head -n 1) || size=
    [ -n "$size" ] || { echo "unreadable: $rel" >&2; failed=1; continue; }
    if [ $((${size% *} * ${size#* })) -gt "$max" ]; then
        # The largest box with the same aspect ratio and at most max pixels; "<max>@" rounds up.
        set -- -resize "$(echo "$size" | awk -v max="$max" '{ s = sqrt(max / ($1 * $2)); printf "%dx%d", $1 * s, $2 * s }')"
    elif [ "$type" = avif ] || [ "$type" = heic ]; then
        set --
    else
        continue
    fi
    out="$target/$prefix/$rel.jpg"
    [ ! -e "$out" ] || continue
    mkdir -p "$(dirname "$out")"
    if $im "$file[0]" -auto-orient "$@" -quality 90 -define jpeg:dct-method=integer "jpeg:$work/out.jpg" \
            && [ "$(kind "$work/out.jpg")" = jpeg ] \
            && [ "$($id -format '%w %h' "$work/out.jpg" | awk '{ printf "%d", $1 * $2 }')" -le "$max" ]; then
        mv "$work/out.jpg" "$out"
        echo "$out"
    else
        echo "failed: $rel" >&2
        failed=1
    fi
done < "$work/files"
exit $failed
