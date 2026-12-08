#!/usr/bin/env bash
#
# The restore drill (BM-38; docs/RESTORE.md): the newest backup restored into
# a throwaway container, never over production, and checked - that both
# databases load, hold what they should, and that the application's is at the
# schema the running image expects.
#
#   scripts/restore-drill.sh
#   BMS_DRILL_AGE_IDENTITY=~/backup-key.txt scripts/restore-drill.sh
#
# An encrypted backup needs the private key, kept off the server: fetch it
# for the drill and delete it after. Prints a line for the log in RESTORE.md.

set -euo pipefail
umask 077

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=scripts/env.sh
. "${ROOT}/scripts/env.sh"

BACKUP_DIR="${BMS_BACKUP_DIR:-${HOME}/bms-backups}"
IDENTITY="${BMS_DRILL_AGE_IDENTITY:-}"
# The image the restored database must fit: the one production runs.
BACKEND_IMAGE="${BMS_IMAGE_REPOSITORY}:${BMS_VERSION}-backend"
# Production's own Postgres, so the drill proves the version that would load it.
POSTGRES_IMAGE="$(sed -n 's/^    image: \(postgres:.*\)$/\1/p' "${ROOT}/docker-compose.prod.yml")"

# The newest application backup by name (the stamp is UTC and sorts in time),
# and Keycloak's of the same moment: the two are restored together. A file a
# backup is still writing is .partial, never taken.
# `|| true`: with only a .partial there, grep finds nothing, and the check
# below says so.
APP_FILE="$(printf '%s\n' "${BACKUP_DIR}"/bms-db-*.sql.gz* | { grep -v '\.partial$' || true; } | sort | tail -1)"
KEYCLOAK_FILE="${APP_FILE/bms-db-/bms-keycloak-}"
for file in "${APP_FILE}" "${KEYCLOAK_FILE}"; do
  if [ ! -f "${file}" ]; then
    echo "restore-drill: no backup in ${BACKUP_DIR} (${file##*/})" >&2
    exit 1
  fi
  echo "restore-drill: ${file}"
done

NAME="bms-restore-drill"
cleanup() {
  docker rm -f "${NAME}" >/dev/null 2>&1 || true
}
trap cleanup EXIT
# A drill killed before its trap ran (SIGKILL) left it behind.
cleanup

# The plain bytes of a backup file, decrypted if it is one.
plain() {
  case "$1" in
    *.age) age -d -i "${IDENTITY:?set BMS_DRILL_AGE_IDENTITY to the private key}" "$1" ;;
    *) cat "$1" ;;
  esac | gunzip -c
}

sql() {
  docker exec "${NAME}" psql -U bms -d "$1" -At -F '|' -c "$2"
}

# One database, loaded whole or not at all: the first error stops it.
load() {
  plain "$2" | docker exec -i "${NAME}" \
    psql -q -v ON_ERROR_STOP=1 --single-transaction -U bms -d "$1" >/dev/null
}

# 1. A throwaway Postgres on no network: nothing is published or reachable.
docker run -d --name "${NAME}" --network none \
  -e POSTGRES_USER=bms -e POSTGRES_DB=bms -e POSTGRES_PASSWORD=drill \
  "${POSTGRES_IMAGE}" >/dev/null
# pg_isready answers during the entrypoint's own temporary start too, so the
# server is ready once it accepts a query over TCP. A minute at most, so a
# container that died never hangs the drill.
for tries in $(seq 60); do
  docker exec "${NAME}" psql -h 127.0.0.1 -U bms -d bms -c 'SELECT 1' >/dev/null 2>&1 && break
  if [ "${tries}" -eq 60 ]; then
    docker logs "${NAME}" 2>&1 | tail -5 >&2
    echo "restore-drill: the throwaway Postgres never came up" >&2
    exit 1
  fi
  sleep 1
done
sql bms 'CREATE DATABASE keycloak' >/dev/null

# 2. Both load whole.
load bms "${APP_FILE}"
load keycloak "${KEYCLOAK_FILE}"

# 3. They hold what they should, not merely loaded: a dump of the wrong or an
#    empty database loads without error too.
# Assigned first: a failed query inside `read <<<` would go unnoticed.
COUNTS="$(sql bms \
  "SELECT (SELECT count(*) FROM app_user), (SELECT count(*) FROM building),
          (SELECT count(*) FROM apartment), (SELECT count(*) FROM tenant),
          (SELECT count(*) FROM invoice), (SELECT count(*) FROM expense),
          (SELECT coalesce(max(created_at)::date::text, 'none') FROM invoice)")"
IFS='|' read -r USERS BUILDINGS APARTMENTS TENANTS INVOICES EXPENSES NEWEST <<<"${COUNTS}"
# People only: a client's service account is a user of the realm too.
ACCOUNTS="$(sql keycloak "SELECT count(*) FROM user_entity u JOIN realm r ON r.id = u.realm_id
  WHERE r.name = 'bms' AND u.service_account_client_link IS NULL")"
echo "restore-drill: users ${USERS}, buildings ${BUILDINGS}, apartments ${APARTMENTS}," \
  "tenants ${TENANTS}, invoices ${INVOICES}, expenses ${EXPENSES}; newest invoice ${NEWEST};" \
  "accounts in the bms realm ${ACCOUNTS}"
# No user, building or account is a dump of the wrong database. A deployment
# with no owner yet says so (BMS_DRILL_ALLOW_EMPTY=1).
if [ "${USERS}" -eq 0 ] || [ "${BUILDINGS}" -eq 0 ] || [ "${ACCOUNTS}" -eq 0 ]; then
  if [ "${BMS_DRILL_ALLOW_EMPTY:-}" != 1 ]; then
    echo "restore-drill: the backup holds no user, no building or no account" >&2
    exit 1
  fi
fi

# 4. The schema is the running image's: Flyway's newest applied migration is
#    the newest the image carries, so the backend starts on it without
#    migrating, and no migration is missing or ahead.
RESTORED="$(sql bms 'SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1')"
IMAGE="$(docker run --rm --network none --entrypoint unzip "${BACKEND_IMAGE}" -l /app/app.jar \
  | sed -n 's|.*db/migration/V\([0-9.]*\)__.*|\1|p' | sort -n | tail -1)"
if [ "${RESTORED}" != "${IMAGE}" ]; then
  echo "restore-drill: restored at V${RESTORED}, ${BACKEND_IMAGE} ends at V${IMAGE}" >&2
  exit 1
fi
echo "restore-drill: at V${RESTORED}, the newest migration of ${BACKEND_IMAGE}"

echo
echo "For the log in docs/RESTORE.md:"
echo "| $(date -u +%Y-%m-%d) | $(basename "${APP_FILE}"), $(basename "${KEYCLOAK_FILE}")" \
  "| ${USERS} users, ${BUILDINGS} buildings, ${APARTMENTS} apartments, ${TENANTS} tenants," \
  "${INVOICES} invoices, ${EXPENSES} expenses, ${ACCOUNTS} accounts; at V${RESTORED}," \
  "as ${BACKEND_IMAGE} |  |"
