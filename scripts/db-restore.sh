#!/usr/bin/env bash
# Restore a backup made by db-backup.sh. DESTRUCTIVE: replaces the target database's contents.
#   scripts/db-restore.sh backups/chemical_factory_db-YYYYMMDD-HHMMSS.dump [target-db]
# Stop the application first. Test restores regularly into a scratch database, e.g.:
#   scripts/db-restore.sh backups/latest.dump restore_check
set -euo pipefail

FILE="${1:?usage: db-restore.sh <backup.dump> [target-db]}"
TARGET="${2:-chemical_factory_db}"
[[ -s "${FILE}" ]] || { echo "No such backup: ${FILE}" >&2; exit 1; }

read -r -p "This will REPLACE all data in '${TARGET}'. Type the database name to continue: " CONFIRM
[[ "${CONFIRM}" == "${TARGET}" ]] || { echo "Aborted."; exit 1; }

docker exec chemical-factory-db psql -U postgres -qc "DROP DATABASE IF EXISTS \"${TARGET}\";" -c "CREATE DATABASE \"${TARGET}\";"
docker exec -i chemical-factory-db pg_restore -U postgres --no-owner --dbname="${TARGET}" < "${FILE}"
echo "Restored ${FILE} into ${TARGET}."
