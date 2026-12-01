#!/bin/sh
# Builds a small WordPress test source for the importer (M7) from a full MariaDB dump
# and its uploads directory: the newest published posts plus all pages, menus, users, the
# comments on the kept content and the media the kept content uses.
#
#   importer/dev/wp-subset.sh <dump.sql> <uploads-dir> <target-dir> [posts=100] [prefix=wp_]
#
# The dump is loaded into a throwaway MariaDB container without network. The target
# receives subset.sql, uploads/ (main files and original_image, no size variants,
# no audio/video), SKIPPED.txt (audio/video not copied), MISSING.txt (files the
# database names but the uploads directory lacks) and README.txt.
#
# With WITH_AV=1 audio and video are copied as well.
#
# The result contains personal data of the source site (e-mail addresses, password
# hashes, comment IPs). Keep the target outside the repository.
set -eu

image="mariadb:11.8@sha256:e1d5495f445654134f226f55a41ce0da227116f6f27f283101f405c794d841fc"

if [ $# -lt 3 ]; then
    sed -n '2,15p' "$0" | sed 's/^# \{0,1\}//' >&2
    exit 2
fi
dump=$1
uploads=${2%/}
target=$3
posts=${4:-100}
prefix=${5:-wp_}

[ -f "$dump" ] || { echo "dump not found: $dump" >&2; exit 1; }
[ -d "$uploads" ] || { echo "uploads directory not found: $uploads" >&2; exit 1; }
case $posts in ''|*[!0-9]*) echo "posts must be a number" >&2; exit 2 ;; esac
case $prefix in ''|*[!A-Za-z0-9_]*) echo "invalid table prefix" >&2; exit 2 ;; esac
case $target in "$(git rev-parse --show-toplevel 2>/dev/null || echo /nonexistent)"*)
    echo "refusing to write personal data into the repository: $target" >&2; exit 1 ;;
esac

umask 077
mkdir -p "$target"
target=$(cd "$target" && pwd)
work=$(mktemp -d)
container="wp-subset-$$"

cleanup() {
    docker rm -f "$container" >/dev/null 2>&1 || true
    rm -rf "$work"
}
trap cleanup EXIT INT TERM

echo "Starting MariaDB ..."
docker run -d --name "$container" --network none \
    -e MARIADB_ALLOW_EMPTY_ROOT_PASSWORD=1 "$image" >/dev/null

sql() { docker exec -i "$container" mariadb -h 127.0.0.1 --protocol=tcp --skip-ssl -uroot "$@"; }

# The entrypoint first runs a temporary server without TCP; wait for the real one.
i=0
until sql -e 'SELECT 1' >/dev/null 2>&1; do
    i=$((i + 1))
    [ $i -lt 120 ] || { echo "MariaDB did not start" >&2; docker logs "$container" >&2; exit 1; }
    sleep 1
done

echo "Loading $(basename "$dump") ..."
sql < "$dump"

db=$(sed -n 's/^USE `\([^`]*\)`;$/\1/p' "$dump" | head -n 1)
[ -n "$db" ] || { echo "dump has no USE statement" >&2; exit 1; }

p=$prefix
echo "Selecting the newest $posts published posts ..."
sql "$db" <<SQL
CREATE TABLE keep_post (id BIGINT UNSIGNED PRIMARY KEY);

INSERT INTO keep_post
SELECT ID FROM (
    SELECT ID FROM ${p}posts
    WHERE post_type = 'post' AND post_status = 'publish'
    ORDER BY post_date DESC, ID DESC LIMIT $posts
) newest;

INSERT IGNORE INTO keep_post
SELECT ID FROM ${p}posts
WHERE post_type IN ('page', 'nav_menu_item', 'wp_navigation')
  AND post_status NOT IN ('auto-draft', 'trash', 'inherit');

-- Ancestors of kept content (pages are all kept already; this covers odd parents).
INSERT IGNORE INTO keep_post
SELECT p.post_parent FROM ${p}posts p JOIN keep_post k ON k.id = p.ID
JOIN ${p}posts parent ON parent.ID = p.post_parent AND parent.post_type <> 'attachment'
WHERE p.post_parent <> 0;

CREATE TABLE keep_attachment (id BIGINT UNSIGNED PRIMARY KEY);

-- Attached to kept content
INSERT IGNORE INTO keep_attachment
SELECT a.ID FROM ${p}posts a JOIN keep_post k ON k.id = a.post_parent
WHERE a.post_type = 'attachment';

-- Featured images
INSERT IGNORE INTO keep_attachment
SELECT CAST(m.meta_value AS UNSIGNED) FROM ${p}postmeta m JOIN keep_post k ON k.id = m.post_id
JOIN ${p}posts a ON a.ID = CAST(m.meta_value AS UNSIGNED) AND a.post_type = 'attachment'
WHERE m.meta_key = '_thumbnail_id';

-- Referenced by ID (blocks, classes, gallery shortcode) or by file path in the content
INSERT IGNORE INTO keep_attachment
SELECT a.ID FROM ${p}posts a
JOIN ${p}postmeta f ON f.post_id = a.ID AND f.meta_key = '_wp_attached_file'
JOIN ${p}posts c ON c.ID IN (SELECT id FROM keep_post)
WHERE a.post_type = 'attachment'
  AND (c.post_content REGEXP CONCAT('(wp-image-|"id":|"mediaId":)', a.ID, '([^0-9]|\$)')
    OR c.post_content REGEXP CONCAT('ids="([0-9, ]*,)? *', a.ID, ' *[,"]')
    OR c.post_content LIKE CONCAT('%/', REGEXP_REPLACE(f.meta_value, '(-scaled)?\\\\.[^./]+\$', ''), '%'));

-- Remove everything else
DELETE FROM ${p}posts
WHERE ID NOT IN (SELECT id FROM keep_post) AND ID NOT IN (SELECT id FROM keep_attachment);
DELETE FROM ${p}postmeta WHERE post_id NOT IN (SELECT ID FROM ${p}posts);
DELETE FROM ${p}term_relationships
WHERE object_id NOT IN (SELECT ID FROM ${p}posts)
  AND term_taxonomy_id NOT IN (SELECT term_taxonomy_id FROM ${p}term_taxonomy WHERE taxonomy = 'link_category');
DELETE FROM ${p}comments WHERE comment_post_ID NOT IN (SELECT ID FROM ${p}posts);
DELETE FROM ${p}commentmeta WHERE comment_id NOT IN (SELECT comment_ID FROM ${p}comments);
DELETE FROM ${p}options WHERE option_name LIKE '\\_transient\\_%' OR option_name LIKE '\\_site\\_transient\\_%';
-- Login sessions hold IP addresses and are useless for the import
DELETE FROM ${p}usermeta WHERE meta_key = 'session_tokens';
SQL

# Only the WordPress core tables go into the subset (plugin tables are dropped).
core="commentmeta comments links options postmeta posts term_relationships term_taxonomy termmeta terms usermeta users"
tables=""
for t in $core; do tables="$tables ${p}$t"; done

echo "Writing subset.sql ..."
{
    printf 'CREATE DATABASE IF NOT EXISTS `%s` DEFAULT CHARACTER SET utf8mb4;\nUSE `%s`;\n' "$db" "$db"
    docker exec "$container" mariadb-dump -h 127.0.0.1 --protocol=tcp --skip-ssl -uroot \
        --single-transaction "$db" $tables
} > "$work/subset.sql"
mv "$work/subset.sql" "$target/subset.sql"
# The wp-source container (user mysql) reads it through a bind mount; the target
# directory itself stays 0700, so other local users still cannot reach it.
chmod 644 "$target/subset.sql"

echo "Collecting media files ..."
# Main file, plus original_image (stored next to it) where WordPress kept one.
sql -N -B "$db" > "$work/files.txt" <<SQL
SELECT f.meta_value FROM ${p}postmeta f
JOIN ${p}posts a ON a.ID = f.post_id AND a.post_type = 'attachment'
WHERE f.meta_key = '_wp_attached_file'
UNION
SELECT CONCAT(
    SUBSTRING(f.meta_value, 1, CHAR_LENGTH(f.meta_value) - CHAR_LENGTH(SUBSTRING_INDEX(f.meta_value, '/', -1))),
    REGEXP_REPLACE(REGEXP_SUBSTR(m.meta_value, 's:14:"original_image";s:[0-9]+:"[^"]*"'), '^.*:"|"\$', ''))
FROM ${p}postmeta f
JOIN ${p}postmeta m ON m.post_id = f.post_id AND m.meta_key = '_wp_attachment_metadata'
WHERE f.meta_key = '_wp_attached_file' AND m.meta_value LIKE '%"original_image"%';
SQL

grep -iE '\.(mp3|m4a|wav|ogg|oga|flac|mp4|m4v|mov|webm|ogv|avi|wmv|mkv)$' "$work/files.txt" | sort > "$target/SKIPPED.txt" || true
if [ "${WITH_AV:-0}" = 1 ]; then
    : > "$target/SKIPPED.txt"
    sort "$work/files.txt" > "$work/copy.txt"
else
grep -viE '\.(mp3|m4a|wav|ogg|oga|flac|mp4|m4v|mov|webm|ogv|avi|wmv|mkv)$' "$work/files.txt" | sort > "$work/copy.txt" || true
fi

: > "$target/MISSING.txt"
while IFS= read -r f; do
    [ -f "$uploads/$f" ] || printf '%s\n' "$f" >> "$target/MISSING.txt"
done < "$work/copy.txt"
grep -vxF -f "$target/MISSING.txt" "$work/copy.txt" > "$work/present.txt" || true

echo "Copying $(wc -l < "$work/present.txt") files ..."
mkdir -p "$target/uploads"
rsync -a --files-from="$work/present.txt" "$uploads/" "$target/uploads/"

count() { sql -N -B "$db" -e "$1"; }
cat > "$target/README.txt" <<EOF
WordPress subset for the Nexura importer, made by importer/dev/wp-subset.sh.
Contains personal data of the source site. Do not commit, do not share.

Source dump:   $(basename "$dump")
Created:       $(date '+%Y-%m-%d %H:%M')
Database:      $db, table prefix $p

Posts:         $(count "SELECT COUNT(*) FROM ${p}posts WHERE post_type = 'post'")
Pages:         $(count "SELECT COUNT(*) FROM ${p}posts WHERE post_type = 'page'")
Menu items:    $(count "SELECT COUNT(*) FROM ${p}posts WHERE post_type = 'nav_menu_item'")
Attachments:   $(count "SELECT COUNT(*) FROM ${p}posts WHERE post_type = 'attachment'")
Users:         $(count "SELECT COUNT(*) FROM ${p}users")
Comments:      $(count "SELECT COUNT(*) FROM ${p}comments")
Terms:         $(count "SELECT COUNT(*) FROM ${p}term_taxonomy")

Files copied:  $(wc -l < "$work/present.txt")
Audio/video:   $(wc -l < "$target/SKIPPED.txt") (not copied, see SKIPPED.txt)
Missing:       $(wc -l < "$target/MISSING.txt") (named in the database, absent in uploads, see MISSING.txt)
EOF
cat "$target/README.txt"
