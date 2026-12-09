# Hausbuch phone app

The owner's and the assistant's phone (BM-40): Keycloak sign-in, their
buildings. How it is built: `docs/MOBILE_APP_ARCHITECTURE.md`.

Run against a compose stack, the development one or the end to end one
(`docker compose -p bms-e2e up -d --build --wait`), from the repository's root:

    scripts/start-mac.sh
    emulator -avd Pixel_4 -gpu swiftshader_indirect    # or a phone on USB
    scripts/phone.sh                                    # scripts/phone.ps1 on Windows

`phone.sh` checks the stack, applies `adb reverse` for ports 4200 and 8081,
and runs `flutter run`; sign in as `owner` / `owner-demo-pass`. Run it again
after the device restarts, which drops the reverses. It refuses
`10.0.2.2` and a network address: Keycloak names itself `localhost:8081`
(`KC_HOSTNAME`), so a real phone is plugged in by USB.

The emulator needs a system image with Google APIs (it brings Chrome) and
`-gpu swiftshader_indirect`: with the default GPU Chrome draws a blank page.
A phone holding a build from before BM-40 is uninstalled first.

A release build needs both origins on `https`:

    flutter build apk --dart-define=API_ORIGIN=https://<host> \
      --dart-define=KEYCLOAK_ISSUER=https://<host>/auth/realms/bms

Tests: `flutter analyze && flutter test`. The same tests on an emulator,
drawn on its screen: `flutter test integration_test -d emulator-5554`. After a change to the web's
dictionaries: `node tool/generate_dictionaries.mjs`.

Before a pull request, the end to end test on a booted emulator, with the
development stack stopped (it uses the same ports, as `scripts/e2e.sh`):

    node tool/e2e.mjs

It starts the `bms-e2e` stack, signs the demo users in, runs
`integration_test/` with their tokens, and tears the stack down
(`E2E_KEEP_STACK=1` keeps it). Keycloak's page in the phone's browser is
still walked by hand.
