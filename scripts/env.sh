# shellcheck shell=bash
# Sourced by the backup scripts (BM-38): the settings in BMS_ENV_FILE (default
# .env.prod) named BMS_*, each exported unless the caller's environment
# already sets it. Only those: the file also holds the database, Keycloak,
# SMTP and keystore passwords, which rclone and every other child of a backup
# script would inherit. KEY=value lines, as compose reads them: never run, one
# pair of surrounding quotes taken off, a CR of a Windows line ending dropped,
# and the last line read with or without its newline.
ENV_FILE="${BMS_ENV_FILE:-${ROOT}/.env.prod}"
while IFS='=' read -r key value || [ -n "${key}" ]; do
  value="${value%$'\r'}"
  case "${value}" in
    \"*\") value="${value#\"}"; value="${value%\"}" ;;
    \'*\') value="${value#\'}"; value="${value%\'}" ;;
  esac
  if [[ "${key}" =~ ^BMS_[A-Z0-9_]*$ ]] && [ -z "${!key+set}" ]; then
    export "${key}=${value}"
  fi
done <"${ENV_FILE}"
