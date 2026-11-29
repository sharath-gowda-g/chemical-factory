#!/usr/bin/env bash
# Back up the PostgreSQL database to a timestamped, compressed file.
#   scripts/db-backup.sh [output-dir]
# Uses the docker-compose container by default; set PGHOST/PGPORT/PGUSER/PGDATABASE (and PGPASSWORD)
# with DB_BACKUP_MODE=direct to back up any reachable server with a local pg_dump instead.
set -euo pipefail

OUT_DIR="${1:-backups}"
DB="${PGDATABASE:-chemical_factory_db}"
STAMP="$(date +%Y%m%d-%H%M%S)"
FILE="${OUT_DIR}/${DB}-${STAMP}.dump"
mkdir -p "${OUT_DIR}"

if [[ "${DB_BACKUP_MODE:-docker}" == "direct" ]]; then
  pg_dump --format=custom --no-owner --file="${FILE}" "${DB}"
else
  docker exec chemical-factory-db pg_dump -U "${PGUSER:-postgres}" --format=custom --no-owner "${DB}" > "${FILE}"
fi

# Fail loudly if the dump is empty or unreadable.
[[ -s "${FILE}" ]] || { echo "Backup failed: ${FILE} is empty" >&2; exit 1; }
echo "Backup written: ${FILE} ($(du -h "${FILE}" | cut -f1))"

# Keep the most recent N backups (default 14).
ls -1t "${OUT_DIR}"/"${DB}"-*.dump 2>/dev/null | tail -n +"$(( ${BACKUP_KEEP:-14} + 1 ))" | xargs -r rm -f
