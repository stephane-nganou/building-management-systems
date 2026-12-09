#!/usr/bin/env bash
# Run the phone app's debug build against the running compose stack, the
# development one or bms-e2e's (docker compose -p bms-e2e up -d --build --wait).
#
# Keycloak names itself http://localhost:8081 whatever address asks it
# (KC_HOSTNAME), and the backend checks every token against that issuer. So the
# phone reaches the stack only through adb reverse, which makes its localhost
# the host's; 10.0.2.2 or a network address breaks the sign-in. A real phone is
# plugged in by USB. A reverse is lost when the device restarts: run this again.
#
# Arguments go to flutter run. With --setup first, it stops before it and prints
# the device's serial as its last line (flutter_mobile_app/tool/e2e.mjs).
set -euo pipefail

cd "$(dirname "$0")/.."

ISSUER=http://localhost:8081/realms/bms

SETUP=0
if [ "${1:-}" = --setup ]; then
  SETUP=1
  shift
fi

fail() {
  echo "$*" >&2
  exit 1
}

for arg in "$@"; do
  case "$arg" in
    *API_ORIGIN=* | *KEYCLOAK_ISSUER=* | *10.0.2.2*)
      fail "Refused: $arg
The phone reaches the stack through adb reverse, as http://localhost:4200 and
$ISSUER. Keycloak names itself localhost:8081 to every
client (KC_HOSTNAME), so a sign-in through 10.0.2.2 or a network address posts
the password to the phone's own localhost and never finishes." ;;
  esac
done

sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
for dir in "$sdk" "$HOME/Library/Android/sdk" "$HOME/Android/Sdk"; do
  if [ -n "$dir" ] && [ -x "$dir/platform-tools/adb" ]; then
    PATH="$dir/platform-tools:$dir/emulator:$PATH"
    break
  fi
done
command -v adb >/dev/null || fail "No adb: install the Android SDK, or set ANDROID_HOME."

# The two stacks share their ports, so whichever is up answers here.
stack_down() {
  local project
  project=$(docker ps --filter name=^bms-backend$ --format '{{.Label "com.docker.compose.project"}}' 2>/dev/null || true)
  fail "$1
${project:+The running stack is \"$project\". }Start one and wait for it:
  scripts/start-mac.sh                              the development stack (or start-linux.sh)
  docker compose -p bms-e2e up -d --build --wait    the end to end stack"
}
curl -fs -o /dev/null http://localhost:4200/health || stack_down "The frontend does not answer at http://localhost:4200."
curl -fs http://localhost:8080/actuator/health | grep -q UP || stack_down "The backend is not healthy at http://localhost:8080."
issuer=$(curl -fs "$ISSUER/.well-known/openid-configuration" | sed -n 's/.*"issuer":"\([^"]*\)".*/\1/p') ||
  stack_down "Keycloak does not answer at $ISSUER."
[ "$issuer" = "$ISSUER" ] || fail "Keycloak names itself \"$issuer\", not $ISSUER, which the backend expects."

serials=$(adb devices | awk 'NR > 1 && $2 == "device" { print $1 }')
if [ -n "${ANDROID_SERIAL:-}" ]; then
  serial=$ANDROID_SERIAL
elif [ -z "$serials" ]; then
  avd=$( (emulator -list-avds 2>/dev/null || true) | head -n 1)
  fail "No device. Start an emulator and run this again:
  emulator -avd ${avd:-<name>} -gpu swiftshader_indirect
or plug in a phone with USB debugging on."
elif [ "$(echo "$serials" | wc -l)" -gt 1 ]; then
  fail "More than one device; name one with ANDROID_SERIAL:
$serials"
else
  serial=$serials
fi

adb -s "$serial" reverse tcp:4200 tcp:4200 >/dev/null
adb -s "$serial" reverse tcp:8081 tcp:8081 >/dev/null
echo "On $serial, localhost:4200 and localhost:8081 now reach this machine."
if [ "$SETUP" = 1 ]; then
  echo "$serial"
  exit 0
fi
echo "Sign in as owner / owner-demo-pass."

cd flutter_mobile_app
exec flutter run -d "$serial" "$@"
