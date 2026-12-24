#!/usr/bin/env bash
# Copies the newest daily backup to another place, encrypted, so losing the server doesn't lose the data.
#
# Setup (once): install rclone and gpg on the server, then
#   rclone config                       -> a remote on ANOTHER provider/account, e.g. "offsite"
#   /etc/rchat-offsite.env (chmod 600)  -> OFFSITE=offsite:rchat-backups
#                                          PASSPHRASE_FILE=/root/.rchat-backup-pass
#   Keep a copy of the passphrase OFF the server. Without it the backups cannot be opened.
# Cron, after the 03:15 local backup:  45 3 * * * root /opt/rchat/offsite-backup.sh >> /var/log/rchat-offsite.log 2>&1
# Restore:  gpg --batch --passphrase-file FILE -d backup.gpg > backup
set -euo pipefail
CONFIG=${CONFIG:-/etc/rchat-offsite.env}
[ -r "$CONFIG" ] && . "$CONFIG"
BACKUP_DIR=${BACKUP_DIR:-/var/backups/rchat}
KEEP=${KEEP:-14d}
: "${OFFSITE:?set OFFSITE in $CONFIG}" "${PASSPHRASE_FILE:?set PASSPHRASE_FILE in $CONFIG}"
[ -s "$PASSPHRASE_FILE" ] || { echo "passphrase file is missing or empty" >&2; exit 1; }

# Everything from the last day: a backup may be one file per database.
files=()
while IFS= read -r -d '' f; do files+=("$f"); done < <(find "$BACKUP_DIR" -type f -size +0 -mtime -1 -print0)
[ ${#files[@]} -gt 0 ] || { echo "no backup newer than 24 hours in $BACKUP_DIR" >&2; exit 1; }

tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT; chmod 700 "$tmp"
for f in "${files[@]}"; do
  rel=${f#"$BACKUP_DIR"/}
  mkdir -p "$tmp/$(dirname "$rel")"
  gpg --batch --yes --quiet --pinentry-mode loopback --passphrase-file "$PASSPHRASE_FILE" \
      --symmetric --cipher-algo AES256 -o "$tmp/$rel.gpg" "$f"
done
day=$(date +%F)
rclone copy "$tmp" "$OFFSITE/$day"
rclone check "$tmp" "$OFFSITE/$day" --one-way
rclone delete "$OFFSITE" --min-age "$KEEP" # matches the 14 days promised in the privacy policy
echo "$(date -Is) copied ${#files[@]} file(s) to $OFFSITE/$day"
