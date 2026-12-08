#!/usr/bin/env bash
# Docker Compose on the production stack (BM-38): docker-compose.prod.yml with
# the settings in .env.prod (or BMS_ENV_FILE). Any compose command:
#
#   scripts/prod.sh pull && scripts/prod.sh up -d --wait   start, or deploy a release
#   scripts/prod.sh --profile logs down                    stop; data and certificates kept
#   scripts/prod.sh logs -f backend                        follow one service's logs
#   scripts/prod.sh --profile logs up -d logs              the web log viewer
#   scripts/prod.sh ps
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${BMS_ENV_FILE:-${ROOT}/.env.prod}"

if [ ! -f "${ENV_FILE}" ]; then
  echo "prod.sh: ${ENV_FILE} is missing; copy .env.prod.example and fill it in" >&2
  exit 1
fi
exec docker compose -f "${ROOT}/docker-compose.prod.yml" --env-file "${ENV_FILE}" "$@"
