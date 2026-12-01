#!/bin/sh
# Remuxes audio and video that Nexura does not accept (QuickTime .mov, DASH .m4a) without
# re-encoding, for the importer's --wp-replacements-dir.
#
#   importer/dev/remux-av.sh <source-dir> <url-prefix> <target-dir>
#   importer/dev/remux-av.sh /srv/wp/uploads /wp-content/uploads /srv/replacements
#
# .mov becomes <target><url-prefix>/<path>.mov.mp4, a DASH .m4a becomes <path>.m4a.m4a. The first
# H.264/HEVC video stream and the first audio stream are kept (no MJPEG previews, no data tracks).
# Only reads the source; existing results are kept. Metadata (place, device) stays in the file.
# The same input gives the same bytes, so a second import recognises the file.
set -eu

if [ $# -ne 3 ]; then
    sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//' >&2
    exit 2
fi
source=${1%/}
prefix=$(printf '%s' "$2" | sed 's#^/*##; s#/*$##')
target=${3%/}
[ -d "$source" ] || { echo "source directory not found: $source" >&2; exit 1; }
[ -n "$prefix" ] || { echo "url prefix must not be empty" >&2; exit 2; }
command -v ffmpeg >/dev/null && command -v ffprobe >/dev/null || { echo "ffmpeg and ffprobe are required" >&2; exit 1; }

umask 077
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT INT TERM
failed=0

# Major brand of an ISO base media file, e.g. "qt  " or "dash".
brand() { dd if="$1" bs=1 skip=8 count=4 2>/dev/null; }

# Index of the first stream of the kind ($2) with one of the codecs ($3, empty for any).
stream() {
    ffprobe -v error -select_streams "$2" -show_entries stream=index,codec_name -of csv=p=0 "$1" </dev/null |
        awk -F, -v codecs="$3" 'codecs == "" || index(" " codecs " ", " " $2 " ") { print $1; exit }'
}

find "$source" -type f \( -iname '*.mov' -o -iname '*.m4a' \) -print > "$work/files"
while IFS= read -r file; do
    rel=${file#"$source"/}
    audio=$(stream "$file" a "")
    case $rel in
        *.[mM]4[aA])
            [ "$(brand "$file")" = "dash" ] || continue
            [ -n "$audio" ] || { echo "no audio stream: $rel" >&2; failed=1; continue; }
            out="$target/$prefix/$rel.m4a"
            set -- -map "0:$audio" -f ipod
            want="M4A "
            ;;
        *)
            video=$(stream "$file" v "h264 hevc")
            [ -n "$video" ] || { echo "no H.264/HEVC stream: $rel" >&2; failed=1; continue; }
            out="$target/$prefix/$rel.mp4"
            set -- -map "0:$video"
            [ -z "$audio" ] || set -- "$@" -map "0:$audio"
            [ "$(ffprobe -v error -select_streams "$video" -show_entries stream=codec_name -of csv=p=0 "$file" </dev/null)" != hevc ] ||
                set -- "$@" -tag:v hvc1
            set -- "$@" -f mp4
            want="isom"
            ;;
    esac
    [ ! -e "$out" ] || continue
    mkdir -p "$(dirname "$out")"
    if ffmpeg -v error -nostdin -y -i "$file" -map_metadata 0 -c copy "$@" \
            -fflags +bitexact -flags:v +bitexact -flags:a +bitexact -movflags +faststart "$work/out" \
            && [ "$(brand "$work/out")" = "$want" ]; then
        mv "$work/out" "$out"
        echo "$out"
    else
        echo "failed: $rel" >&2
        failed=1
    fi
done < "$work/files"
exit $failed
