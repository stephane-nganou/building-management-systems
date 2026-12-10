# Mobile app architecture

The long form behind the Mobile section of `CONVENTIONS.md`: how
`flutter_mobile_app/` is put together and why. HMS's app (`HMS-23`) with
Keycloak in place of a password posted to the API (BM-40). Its diagrams are
part 4 of `DIAGRAMS.md`; the decisions and what bit are in
`IMPLEMENTATION_STATUS.md` under BM-40.

## 1. Layout

HMS's: `lib/core/` holds what the screens share (the configuration, Keycloak,
the API client and its `ApiException`, the session and where it is kept, the
words and the tokens), `lib/features/` the screens, `test/` the unit and
widget tests on a fake backend and a fake Keycloak, `integration_test/`
the tests on a device, `tool/generate_dictionaries.mjs` the words and
`tool/e2e.mjs` the end to end run (section 7). Part 4 of `DIAGRAMS.md` draws
how `lib/` fits together. Android and iOS are scaffolded; only Android is run
so far.

## 2. No state library

`http`, `flutter_secure_storage`, `flutter_appauth` and `intl` are the
packages, `flutter_lints` the dev one. `intl` writes an amount as the web's
`Intl.NumberFormat` does, in the language's locale and with the currency's
own digits (BM-60). `flutter_appauth` is the one HMS has not: it
wraps the native AppAuth libraries, which run the browser, PKCE and the code
exchange the way RFC 8252 asks of a native app. State is a `ChangeNotifier`
(`Auth`) and a `ValueNotifier` (`language`) the root listens to; `Services`
is handed down by constructor. A state library is due when a screen needs one,
with a measured reason.

## 3. Signing in

- **Keycloak's own page, in the system browser** (a Custom Tab on Android).
  The app is the public client `bms-mobile`: the authorization code flow with
  PKCE S256, no secret, the redirect `app.bms.mobile:/oauth2redirect`. A URI
  scheme allows no `_`, so the scheme is not the application id
  `app.bms.bms_mobile`. The password is typed on Keycloak's page and never
  reaches the app; a required action (a password to change, an address to
  verify) is Keycloak's page too.
- **`prompt=login`**: the browser may still hold a Keycloak session, perhaps
  someone else's, and a phone changes hands. Every sign-in asks.
- **An offline token** (`scope=offline_access`): the refresh token lives 30
  days unused (`offlineSessionIdleTimeout`), where the realm's SSO session
  idles out in an hour. Every account holds the `offline_access` role through
  `default-roles-bms`; seeded users list it (`users-*.json`).
- **The access token names `bms-backend`** as its audience, through an
  audience mapper on `bms-mobile`; the API refuses a bearer token without it
  (`spring.security.oauth2.resourceserver.jwt.audiences`).
- **AppAuth must get the redirect back in the app's own task.** Flutter's
  template gives `MainActivity` `android:taskAffinity=""`; with it, the
  redirect opens a task of its own, AppAuth there holds no request, logs "No
  stored state" and the code is dropped. The attribute is removed.
- **A debug build reaches Keycloak over `http`**: AppAuth is told
  `allowInsecureConnections` for an `http` issuer, and the debug manifest
  allows cleartext, since AppAuth exchanges the code through Android's own
  HTTP stack, which `dart:io` is not.

## 4. The API and the session

- **Every request is built on `config.dart::apiBase`**, whose version is the
  `API_VERSION` the backend and the Angular build read, passed as a
  `--dart-define`. A debug build's defaults are the development stack,
  `http://localhost:4200` and `http://localhost:8081/realms/bms`, reached
  through `adb reverse`: the issuer must be the one the backend expects,
  Keycloak's fixed `KC_HOSTNAME`, which `10.0.2.2` would not be. **A release
  build has no default and starts only on `https`**, for both.
- **A compose stack is reached only through `adb reverse`**, which
  `scripts/phone.sh` (`phone.ps1`) applies before `flutter run`, after
  checking the stack answers and Keycloak's issuer is the one above. A
  reverse is lost when the device restarts; the script is run again. It
  refuses `10.0.2.2` and an `API_ORIGIN` or `KEYCLOAK_ISSUER` of its own:
  Keycloak would serve its page there but post the password to
  `localhost:8081`, the phone itself. A real phone is plugged in by USB;
  a Keycloak hostname on the network, or a backend taking two issuers, was
  turned down (BM-67).
- **A refusal is an `ApiException(status, code)`**. Status 0 is no answer at
  all, none in time or a success that is no JSON (a captive portal's page),
  and `unanswered` adds a proxy's 502 to 504; those read
  `mobile.unreachable`. A code is worded `errors.<code>` from the web's
  dictionary, else the screen's own words (`i18n.dart::refusal`).
- **The session is the token pair**, kept as JSON in secure storage
  (`bms.session`) and read once at start without the network.
- **Nothing refreshes on a timer.** A 401 spends the refresh token once at
  Keycloak's `/token`, one refresh in flight at a time, and retries once. A
  refresh Keycloak refuses (400 or 401, `invalid_grant`), or a 401 on the
  fresh token, ends the session and the root shows the sign-in; any other
  answer, a proxy's 429 say, or none fails the request and keeps the session.
  A refresh that lands after a sign-out is dropped.
- **Sign-out forgets the session on the phone first**, then posts the
  refresh token to Keycloak's `/logout`, which ends the offline session. A
  phone can always sign out; offline, the offline session idles out instead.

## 5. The buildings and their apartments

- **`GET /me` first**: an administrator owns nothing and is pointed to the
  web; an assistant without `BUILDING_READ` sees the web's "nothing to show
  yet". Otherwise `GET /buildings`, by name, every page of it.
- **Every list is read whole** (BM-66): `core/paging.dart::readAll` asks for
  pages of 200 (`limit`, `offset`) until the total, and stops at an empty
  one, as the web's `core/paging.ts::readAll`. A failure on any page fails
  the read. Up front rather than as the list scrolls: an owner's lists are
  short, and the tenants must be read whole to find the current ones.
- **Loading, failed with a retry, empty, ready**, as a web page's three
  states; pulled down, both are read again. Every screen that reads is a
  `Reading` (`core/reading.dart`): its page answers a `Message` or the data
  `Ready`, and `Reading` keeps the loading, the refusal and the pull.
- **A building opens its apartments** (BM-60), pushed over the buildings:
  `GET /me` again, as a grant may have changed. Without `APARTMENT_READ`,
  "nothing to show yet"; otherwise `GET /apartments?buildingId=`, then under
  `TENANT_READ` only `GET /tenants?buildingId=`, past tenants included, the
  active one matched to its apartment. Each card: label, rooms, kitchens and
  toilets, rent in the building's currency, status, tenant.
- **The app is keyed on the session**, so the session's end, by sign-out or
  by Keycloak refusing the refresh, drops the pushed pages with the
  navigator. A pushed page needs no listener of its own for a language
  switch: the navigator tells its routes when the app rebuilds
  (`ModalRoute.changedExternalState`).

## 6. Words and look

- **The dictionaries are the Angular ones.** `tool/generate_dictionaries.mjs`
  imports `frontend/src/app/i18n/<language>.ts` and writes
  `dictionaries.g.dart`; CI regenerates it and fails on a difference. A word
  the phone needs is added to the web's English dictionary first (`mobile.*`
  for the phone's own). `fr.ts` and `de.ts` use `import type`, so Node can
  import them.
- A language switch rebuilds in place; an error on screen is stored as its
  key, so it follows the language.
- The brand is written `Hausbuch` in no language, as the web's `brand.ts`.
- `tokens.dart` mirrors Classic's light tokens by hand; `tokens_test.dart`
  reads `_tokens.scss` and fails on a drifted colour or size. The other
  themes and dark mode are a story of their own.

## 7. Tests

- The app's widget tests also run on an emulator, drawn on its screen,
  through `integration_test/app_test.dart`
  (`flutter test integration_test -d <device>`), still on fakes. `flutter run`
  on a test file fails every test there: the live test binding trips a
  semantics assertion on its first frame.
- `node tool/e2e.mjs` runs the app against the whole stack on an emulator,
  before a pull request (BM-68). It starts the `bms-e2e` stack, sets the
  emulator up with `scripts/phone.sh --setup`, signs `owner`, `assistant`
  and `admin` in with the phone's PKCE flow (Keycloak's form posted with
  `fetch`), creates the owner a building, and passes each token pair by
  `--dart-define` to `integration_test/stack_test.dart`, with an apartment and
its tenant (BM-60), which writes it to
  the secure store and launches the app as `main` does. Everything after is
  real: `/me`, `/buildings` and the building's apartments, a refresh at Keycloak (the app starts on an
  access token the API refuses, as an expired one), a cold restart, sign-out
  ending the offline session (Keycloak then refuses its refresh token), the
  assistant's and the administrator's screens. Without the pairs those tests
  skip. `E2E_KEEP_STACK=1` leaves the stack up.
- The sign-in itself opens the system browser, which Flutter's tests cannot
  drive, so it is walked on an emulator by hand with `scripts/phone.sh`.
  CI has no emulator. The realm client and the audience check are proved by
  `frontend/e2e/mobile-token.desktop.spec.ts`, which drives the same PKCE
  flow in Playwright's browser.
- An emulator that draws no web content in Chrome (a black or white page with
  the DOM loaded) is the emulator's GPU, not the app: start it with
  `-gpu swiftshader_indirect`.
- The emulator's system image has Google APIs, which bring Chrome for the
  Custom Tab. A phone holding a build from before BM-40's `taskAffinity`
  fix is uninstalled first, as a task keeps its affinity. Typed with
  `adb shell input text`, a password may lose characters: reveal it with
  Keycloak's eye button before submitting.
