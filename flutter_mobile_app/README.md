# Hausbuch phone app

The owner's and the assistant's phone (BM-40): Keycloak sign-in, their
buildings. How it is built: `docs/MOBILE_APP_ARCHITECTURE.md`.

Run against the development stack on an Android emulator:

    scripts/start-mac.sh
    adb reverse tcp:4200 tcp:4200 && adb reverse tcp:8081 tcp:8081
    cd flutter_mobile_app && flutter run

A release build needs both origins on `https`:

    flutter build apk --dart-define=API_ORIGIN=https://<host> \
      --dart-define=KEYCLOAK_ISSUER=https://<host>/auth/realms/bms

Tests: `flutter analyze && flutter test`. The same tests on an emulator,
drawn on its screen: `flutter test integration_test -d emulator-5554`. After a change to the web's
dictionaries: `node tool/generate_dictionaries.mjs`.
