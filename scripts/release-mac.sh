#!/usr/bin/env bash
#
# A release (BM-38): builds the backend and frontend images for amd64 and
# arm64 and pushes them as <repository>:<version>-backend and -frontend.
#
#   scripts/release-mac.sh v1.1.0
#
# The backend runs Flyway itself on start, so publishing the images is the
# whole release step; docs/GO_LIVE.md "Every release" deploys them.
set -euo pipefail

REPOSITORY="${BMS_IMAGE_REPOSITORY:-greatness/bms}"
PLATFORMS="linux/amd64,linux/arm64"
API_VERSION="${API_VERSION:-v1}"
VERSION="${1:-}"
if [ -z "${VERSION}" ]; then
  echo "usage: scripts/release-mac.sh <version>   e.g. v1.1.0" >&2
  exit 2
fi
cd "$(dirname "${BASH_SOURCE[0]}")/.."

# An image runs for months, so it names a commit: no uncommitted changes.
if [ -n "$(git status --porcelain)" ]; then
  echo "release-mac.sh: the working tree has uncommitted changes" >&2
  exit 1
fi

# What a release changes is written before it is public. `grep -F` because the
# dot in a version is a wildcard to a regex.
NOTES="docs/RELEASE_NOTES.md"
if ! sed -n 's/^## \([^ ]*\).*/\1/p' "${NOTES}" | grep -qFx "${VERSION}"; then
  echo "release-mac.sh: ${NOTES} has no '## ${VERSION}' section" >&2
  exit 1
fi

# A tag someone deployed is never replaced under them. Only "no such manifest"
# means unpublished: a registry not reached tells nothing.
for part in backend frontend; do
  if answer="$(docker manifest inspect "${REPOSITORY}:${VERSION}-${part}" 2>&1)"; then
    echo "release-mac.sh: ${REPOSITORY}:${VERSION}-${part} is already published" >&2
    exit 1
  elif ! grep -qi 'no such manifest' <<<"${answer}"; then
    echo "release-mac.sh: cannot tell whether ${VERSION} is published: ${answer}" >&2
    exit 1
  fi
done

COMMIT="$(git rev-parse --short HEAD)"
build() {
  docker buildx build --pull --platform "${PLATFORMS}" \
    --label "org.opencontainers.image.version=${VERSION}" \
    --label "org.opencontainers.image.revision=${COMMIT}" \
    -t "${REPOSITORY}:${VERSION}-$1" "${@:2}" "$1"
}

# Both built before either is pushed, so a failed build publishes nothing;
# `--pull` for the base images' current security updates.
build backend
build frontend --build-arg "API_VERSION=${API_VERSION}"
docker push "${REPOSITORY}:${VERSION}-backend"
docker push "${REPOSITORY}:${VERSION}-frontend"
echo "release-mac.sh: pushed ${REPOSITORY}:${VERSION}-backend and -frontend from ${COMMIT}"
