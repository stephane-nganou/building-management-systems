#!/usr/bin/env bash
#
# Backs the production stack up (BM-38): the application's database and
# Keycloak's, encrypted, copied off the server, old ones pruned. From cron,
# and by hand before every release:
#
#   crontab -e
#   17 2 * * * /home/bms/building-management-systems/scripts/backup.sh >> /home/bms/backup.log 2>&1
#
# Settings are read from .env.prod (BMS_BACKUP_*; see .env.prod.example).
# `age` encrypts (`apt install age`): the recipient is the public key
# `age-keygen` prints, and its private key belongs off this server. `rclone`
# copies off the server, to a remote made by `rclone config`.
#
# A backup never restored is not a backup: docs/RESTORE.md is the drill.

set -euo pipefail
# A dump holds every tenant's name and every account's password hash: nobody
# but this user reads it.
umask 077

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=scripts/env.sh
. "${ROOT}/scripts/env.sh"

BACKUP_DIR="${BMS_BACKUP_DIR:-${HOME}/bms-backups}"
KEEP_DAYS="${BMS_BACKUP_KEEP_DAYS:-14}"
# Empty: the backup stays on this machine, which does not survive the disk.
REMOTE="${BMS_BACKUP_REMOTE:-}"
# Empty: the backup is plain, said on every run, and never sent off the server.
AGE_RECIPIENT="${BMS_BACKUP_AGE_RECIPIENT:-}"

# A plain backup never leaves this machine. Refused before anything is
# written, as a warning in a cron log is read by nobody.
if [ -n "${REMOTE}" ] && [ -z "${AGE_RECIPIENT}" ]; then
  echo "backup.sh: BMS_BACKUP_REMOTE is set but BMS_BACKUP_AGE_RECIPIENT is not; refusing to send a plain backup off the server" >&2
  exit 1
fi

PROD="${ROOT}/scripts/prod.sh"
STAMP=$(date -u +%Y%m%dT%H%M%SZ)
SUFFIX=""
if [ -n "${AGE_RECIPIENT}" ]; then
  SUFFIX=".age"
fi
# Both from the same moment, and restored together: every record of the
# application is keyed on a Keycloak user's id.
APP_OUT="${BACKUP_DIR}/bms-db-${STAMP}.sql.gz${SUFFIX}"
KEYCLOAK_OUT="${BACKUP_DIR}/bms-keycloak-${STAMP}.sql.gz${SUFFIX}"

mkdir -p "${BACKUP_DIR}"
chmod 700 "${BACKUP_DIR}"
# A file under a backup's name is always whole: each is written to .partial
# and renamed only once its whole pipeline has succeeded - pipefail fails it
# on a failed dump, and `set -e` then stops before the rename. The trap
# removes what a failure left.
trap 'rm -f "${BACKUP_DIR}"/*.partial' EXIT

encrypt() {
  if [ -n "${AGE_RECIPIENT}" ]; then
    age -r "${AGE_RECIPIENT}"
  else
    cat
  fi
}

# One database, dumped as SQL inside the postgres container, as the user and
# database it was created with; the password never reaches this script. `-T`:
# cron has no TTY. Owners and grants left out, so the dump loads into any
# cluster whatever its roles.
dump() {
  # shellcheck disable=SC2016 # expanded by the container's shell
  "${PROD}" exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" --no-owner --no-privileges "$1"' sh "$1"
}

# Renames a whole file into place, once its whole pipeline has succeeded.
finish() {
  mv "$1.partial" "$1"
  echo "backup.sh: wrote $1 ($(du -h "$1" | cut -f1))"
}

# Copies a backup off the server. A failure is said and remembered, never the
# end of the run: the other backup is still sent.
FAILED=0
send() {
  if rclone copy "$1" "${REMOTE}"; then
    echo "backup.sh: copied $(basename "$1") to ${REMOTE}"
  else
    echo "backup.sh: could not copy $(basename "$1") to ${REMOTE}" >&2
    FAILED=1
  fi
}

if [ -z "${AGE_RECIPIENT}" ]; then
  echo "backup.sh: BMS_BACKUP_AGE_RECIPIENT is not set, so this backup is not encrypted" >&2
fi
if [ -z "${REMOTE}" ]; then
  echo "backup.sh: BMS_BACKUP_REMOTE is not set, so this backup exists only on this machine" >&2
fi

# Both written before either is sent: a copy that fails must not cost the
# other its backup. The application's database is named in the container.
# shellcheck disable=SC2016 # expanded by the container's shell
APP_DB="$("${PROD}" exec -T postgres sh -c 'echo "$POSTGRES_DB"')"
dump "${APP_DB}" | gzip -9 | encrypt >"${APP_OUT}.partial"
finish "${APP_OUT}"
dump keycloak | gzip -9 | encrypt >"${KEYCLOAK_OUT}.partial"
finish "${KEYCLOAK_OUT}"

if [ -n "${REMOTE}" ]; then
  send "${APP_OUT}"
  send "${KEYCLOAK_OUT}"
fi
if [ "${FAILED}" -ne 0 ]; then
  # Nothing pruned: the remote failing, the copies here may be the only ones.
  echo "backup.sh: a copy off the server failed; local backups kept, none pruned" >&2
  exit 1
fi

# Local copies only: the remote keeps them by its own lifecycle rule
# (docs/RESTORE.md).
find "${BACKUP_DIR}" -name 'bms-*.sql.gz*' -mtime "+${KEEP_DAYS}" -delete
