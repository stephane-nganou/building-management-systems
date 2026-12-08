#!/usr/bin/env bash
#
# Fails when the backend or Keycloak trusts any address but Caddy's pinned
# one, or when that address could be handed to another container (BM-38,
# from HMS-92). docker-compose.prod.yml writes it three times: as
# Caddy's ipv4_address, in the backend's SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES
# and in Keycloak's KC_PROXY_TRUSTED_ADDRESSES. Moved in one place only, a
# service would believe X-Forwarded-For from the wrong peer, or from nobody.
# It must also lie outside the network's ip_range, or Docker may hand it to a
# container that starts before Caddy. Run by CI on the resolved file, with
# the settings of BMS_ENV_FILE (scripts/prod.sh).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

config="$("${ROOT}/scripts/prod.sh" config --format json)"
pinned="$(jq -r '.services.caddy.networks.default.ipv4_address' <<<"${config}")"
backend="$(jq -r '.services.backend.environment.SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES' <<<"${config}")"
keycloak="$(jq -r '.services.keycloak.environment.KC_PROXY_TRUSTED_ADDRESSES' <<<"${config}")"
range="$(jq -r '.networks.default.ipam.config[0].ip_range' <<<"${config}")"

failed=0
if [[ "${backend}" != "${pinned}/32" ]]; then
  echo "SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES is '${backend}', Caddy is pinned at '${pinned}'" >&2
  failed=1
fi
if [[ "${keycloak}" != "${pinned}" ]]; then
  echo "KC_PROXY_TRUSTED_ADDRESSES is '${keycloak}', Caddy is pinned at '${pinned}'" >&2
  failed=1
fi
# The range is a /25 or smaller at the subnet's top: the pin is below its
# first address's last octet.
range_start="${range##*.}"
range_start="${range_start%%/*}"
if (( ${pinned##*.} >= range_start )); then
  echo "Caddy's address '${pinned}' is not below the dynamic ip_range '${range}'" >&2
  failed=1
fi
if (( failed )); then
  exit 1
fi
echo "The backend and Keycloak trust only Caddy's pinned address: ${pinned}"
