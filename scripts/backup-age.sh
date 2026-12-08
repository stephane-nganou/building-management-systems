#!/usr/bin/env bash
#
# Fails when the newest backup is older than it should be (BM-38): a backup
# that silently stopped looks like one that works until the day it is needed.
# A plain one fails too: a backup holds every tenant and password hash, and
# one that silently stopped being encrypted looks like one that is. From cron
# after the backup, with cron's own mail or any alert on failure:
#
#   47 2 * * * /home/bms/building-management-systems/scripts/backup-age.sh || <alert>
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=scripts/env.sh
. "${ROOT}/scripts/env.sh"

BACKUP_DIR="${BMS_BACKUP_DIR:-${HOME}/bms-backups}"
# A day, plus room for one slow night.
MAX_HOURS="${BMS_BACKUP_MAX_AGE_HOURS:-26}"

# Each of the two, as either may stop alone.
STALE=0
for kind in db keycloak; do
  # The newest by name: the stamp is UTC and sorts in time.
  NEWEST="$(find "${BACKUP_DIR}" -name "bms-${kind}-*.sql.gz*" -not -name '*.partial' \
    -mmin "-$((MAX_HOURS * 60))" | sort | tail -1)"
  if [ -z "${NEWEST}" ]; then
    echo "backup-age.sh: no ${kind} backup in ${BACKUP_DIR} newer than ${MAX_HOURS} h" >&2
    STALE=1
  elif [ "$(head -c 21 "${NEWEST}")" != "age-encryption.org/v1" ]; then
    echo "backup-age.sh: ${NEWEST} is not encrypted (set BMS_BACKUP_AGE_RECIPIENT)" >&2
    STALE=1
  else
    echo "backup-age.sh: ${NEWEST}"
  fi
done
exit "${STALE}"
