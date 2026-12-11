#!/bin/sh
# Daily pg_dump at BACKUP_TIME (local), files older than BACKUP_KEEP_DAYS removed.
set -eu
while true; do
  now=$(date +%s)
  next=$(date -d "$(date +%Y-%m-%d) $BACKUP_TIME" +%s 2>/dev/null || date -D '%Y-%m-%d %H:%M' -d "$(date +%Y-%m-%d) $BACKUP_TIME" +%s)
  [ "$next" -le "$now" ] && next=$((next + 86400))
  sleep $((next - now))
  file="/backups/nyam-$(date +%Y%m%d-%H%M).sql.gz"
  if pg_dump --no-owner | gzip -9 > "$file.tmp"; then
    mv "$file.tmp" "$file"
    echo "$(date -Iseconds) backup $file"
  else
    rm -f "$file.tmp"
    echo "$(date -Iseconds) backup FAILED" >&2
  fi
  find /backups -name 'nyam-*.sql.gz' -mtime +"$BACKUP_KEEP_DAYS" -delete
done
