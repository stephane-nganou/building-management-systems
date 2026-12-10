# Conventions

What to know before writing code. BMS takes its documentation format and its
process from A-Shop and HMS (`REFACTORING.md`, BM-32), while the backend stays
Java and identity stays Keycloak. A rule is written down here once the code it
governs exists, as **the rule**, why, then the ticket that introduced it and
the file that holds it. The reasoning, the alternatives and what bit are in
`IMPLEMENTATION_STATUS.md`: grep the ticket id.

Paths are short: a Java path is under `backend/src/main/java/com/bms/` (a test
under `backend/src/test/java/com/bms/`), a frontend path under
`frontend/src/app/`, unless it begins with a top folder of the repository or of
`frontend/` or `backend/`.

## Process

- **Work in small steps, and validate each one.** Prove a bug before fixing it:
  reproduce it, find the root cause, then fix. A test that guards a rule is
  **bite-checked**: break the code it guards, watch it fail, restore it.
  (BM-20, `invoice/IssuedRecordsIntegrationTest.java`)
- **A ticket ends with all three suites green and a status section.**
  `mvn test`, `npm test`, `scripts/e2e.sh`, a production build with no budget
  warning, a walk in a real browser (see Standing notes in
  `IMPLEMENTATION_STATUS.md`), then a `### BM-nn Title - DONE` section appended
  there, and this file updated if a rule changed. (BM-33,
  `docs/IMPLEMENTATION_STATUS.md`)
- **A branch is `BM-nn-slug`, a commit `BM-nn Sentence-case summary`**: no
  `feat/` or `fix/` prefix, no colon after the id. A commit for two tickets
  names both, `BM-nn BM-mm ...`. The names are the siblings', so the three
  projects read alike. (BM-34, `docs/CONVENTIONS.md`)
- **Decisions with more than one defensible answer go to the user first**, and
  the section records them with the alternatives. (BM-23,
  `docs/IMPLEMENTATION_STATUS.md`)
- **`IMPLEMENTATION_STATUS.md` is grepped, never read whole**: by ticket id,
  route or file. (BM-33, `CLAUDE.md`)
- **No new dependency without a measured reason.** The Keycloak admin client
  was not taken for four calls; Chart.js was, at 56 kB gzipped and only with
  the Metrics screen. (BM-3, `identity/KeycloakAdminClient.java`)
- **The system is drawn in `docs/DIAGRAMS.md`, in Mermaid**, so a change is a
  readable diff and needs no tool. A change to a table, a package, a flow, a
  state or the client's structure updates its diagram in the same pull
  request; ER relations are written `PARENT ||--o{ CHILD : fk_column`, `|o`
  for a nullable key. `DiagramsTest` fails when the ER diagram's tables and
  keys or section 2's package table disagree with the code. (BM-6, BM-39,
  `DiagramsTest.java`)
- **An analysis document records its review's findings in a section of their
  own** rather than correcting its text; where a finding contradicts a step,
  the finding wins. It opens with `## 0. The short version` and ends with an
  appendix of how its claims were verified. (BM-32, `docs/REFACTORING.md`)
- **A security review fixes nothing itself**: each finding becomes a ticket,
  named in the review's Status column. (BM-18, `docs/ADVERSARY_REVIEW.md`)
- **A release section is written before the release** in `RELEASE_NOTES.md`,
  under `## Unreleased` as changes land; the release script refuses a version
  without one. (BM-33, BM-38, `docs/RELEASE_NOTES.md`)

## Backend

### Routes

- **Never write a version in a URL.** The API is `/api/{version}`, the version
  one setting (`API_VERSION`); a controller maps only its route, and what is
  not a controller (security rules, the sign in flow, interceptors) builds its
  path with `ApiVersion.path`, a test with `support/Api.path`. Only the
  application's own controllers are prefixed, so springdoc stays put. (BM-35,
  `config/ApiVersion.java`)

### Schema and data

- **Flyway owns the schema.** A change is a new `V<n>__<what>.sql`, forward
  only; Hibernate only validates (`ddl-auto: validate`), so a drift refuses to
  start. (BM-1, `backend/src/main/resources/application.yml`)
- **Issued records outlive what they belong to.** A sent, paid or cancelled
  invoice refuses the delete of its tenant or apartment, and an expense the
  delete of its building, in the service and in the database
  (`on delete restrict`); draft invoices go with their parent, and an expense
  outlives its apartment, unlinked.
  (BM-20, `backend/src/main/resources/db/migration/V8__keep_issued_records.sql`)
- **An invoice's status only moves forward**: draft to sent or cancelled, sent
  to paid or cancelled, paid to cancelled. (BM-22,
  `invoice/InvoiceStatus.java::canBecome`)
- **Invoice numbers come from a Postgres sequence**, which stays unique under
  concurrent creation; a count would race. (BM-1,
  `invoice/InvoiceNumberGenerator.java`)
- **Income counts `SENT` and `PAID` invoices by issue date**, and report totals
  are summed in memory from the rounded lines, so they match the invoice.
  (BM-1, `report/ProfitLossService.java`)
- **Currency belongs to the building**, and an invoice keeps the one it was
  issued in. Every amount travels with its currency; totals are per currency
  and never added across. The list is closed and kept twice, in
  `CurrencyCode` and in `core/buildings.ts::CURRENCIES`. (BM-5,
  `common/CurrencyCode.java`)
- **Generated invoice lines are stored as text**, in the language they were
  written in, like a typed line; only the wording around them follows the
  reader. (BM-4, `invoice/InvoiceService.java`)
- **Requests are bounded by their columns**: money `@Digits(10, 2)`, at most 50
  invoice lines, a report under a year. (BM-24, `invoice/dto/InvoiceRequest.java`)
- **Every list is a page, `{items, total, limit, offset}`**, never an array: a
  controller takes `@Valid PageQuery` and answers `Paged`. `limit` is 50 by
  default and 1 to 200, `offset` 0 or more, else 422 `validation_error` of the
  query. Only a fixed enum may answer an array; `PagingIntegrationTest` fails
  on any other route that does. (BM-41, `common/paging/Paged.java`)
- **A list is sorted only by names it allows**, declared once with
  `Sorting.of(default, names...)`: the answer's own field names, `-` for
  descending, the primary key always last. Any other name is 400
  `invalid_sort` with `allowed`, so no client text reaches the query. A paged
  `@Query` has no `order by` of its own, since Spring Data appends the sort.
  (BM-41, `common/paging/Sorting.java`)

### Access

- **Every record belongs to an owner, and every lookup is scoped** to
  `accessibleOwnerIds(permission)`: a foreign id is a 404. (BM-1,
  `access/AccessControl.java::accessibleOwnerIds`)
- **Every write asks whether the owner's data is writable**, where the record
  is loaded for writing (`require(id, *_WRITE)`); revoking or narrowing an
  assistant is the one exception. (BM-14, BM-23,
  `access/AccessControl.java::requireWritable`)
- **A new write route is named in `ReadOnlyIntegrationTest`**, which fails on a
  non-GET route its list does not name. (BM-14,
  `subscription/ReadOnlyIntegrationTest.java`)
- **Only the realm's `owner` role makes an owner**; a role-less account is
  `NONE` and owns nothing. An administrator is not an owner. (BM-23,
  `user/Roles.java::isOwner`)
- **An account carries its role, and an assistant its creator**; only the
  creator resets its password, and an owner or administrator is never linked
  as an assistant. (BM-19, `access/AssistantService.java`)
- **A refusal about the account (suspended, password to change) is an
  interceptor**, not a filter, so the controller advice answers it in the
  envelope like any other refusal. (BM-14, BM-24, BM-36,
  `user/SuspensionInterceptor.java`)
- **The local user record is created by a servlet filter**, before any
  transaction opens; created lazily inside a read-only one it silently never
  flushed. (BM-1, `user/UserProvisioningFilter.java`)

### Identity (Keycloak)

- **The browser is signed in by the backend**: it runs the authorization code
  flow and hands back an `HttpOnly` session cookie. No token reaches the page.
  (BM-8, `config/SecurityConfig.java`)
- **One API serves a session and a bearer token alike**:
  `CurrentUserService` reads claims (`ClaimAccessor`), not a token type.
  (BM-8, `user/CurrentUserService.java`)
- **An unauthenticated request gets 401 `not_signed_in`, never a redirect**,
  and a Keycloak failure is a 502, never a 401. (BM-8, BM-3, BM-36,
  `common/exception/ApiExceptionHandler.java`)
- **A bearer token must name the API as its audience** (`bms-backend`), so a
  token Keycloak gave any other realm client is refused with 401. Only
  `bms-mobile` adds it, through an audience mapper; the browser's session is
  no token and is not asked. `mobile-token.desktop.spec.ts` proves both ways.
  (BM-40, `backend/src/main/resources/application.yml`)
- **Only a bearer token excuses the forgery token**: the header must start
  `Bearer `. The one other exemption is `POST /api/auth/register`, which rides
  no session. (BM-24, `config/SecurityConfig.java`)
- **A route that answers without a session is declared public twice**: in
  `SecurityConfig.publicPaths()` and in `PublicRoutesTest.PUBLIC`, which calls
  every handler route without one and fails on anything but a 401. (BM-39,
  `config/PublicRoutesTest.java`)
- **The sign in return path is a path, never a URL**, and `ui_locales` is
  checked against the languages there are. (BM-8,
  `config/LoginReturnPath.java`)
- **The OAuth2 client registration is written out**, not discovered: the
  browser and the backend reach Keycloak at two addresses. (BM-8,
  `config/KeycloakClientConfig.java`)
- **Accounts are created through Keycloak's admin REST API** with a plain
  `RestClient`, the account and its password in one call. (BM-3, BM-21,
  `identity/KeycloakAdminClient.java`)
- **The service account asks for the `kc-admin-api` scope**, optional on
  `bms-backend`, so only its token carries the admin API's audience; since
  Keycloak 26.8.2 the admin API answers 401 without it. (BM-34,
  `identity/KeycloakAdminClient.java::accessToken`)
- **Changing a password needs the current one**, checked through the
  `bms-password-check` client. (BM-24, `identity/AccountService.java::changePassword`)
- **No start with a known secret**: a blank or committed client secret and a
  self-signed signing certificate are refused unless a development flag says
  so. (BM-24, BM-26, `identity/KeycloakProperties.java`)
- **The realm export is applied on every start** by the `keycloak-sync`
  service. It adds roles and users and never replaces them (a replaced role is
  dropped from every holder); clients are replaced. (BM-11,
  `scripts/sync-realm.mjs`)
- **One realm file; the people are per environment.** Secrets and redirect URIs
  are `${NAME:default}` placeholders; demo users are `users-demo.json`,
  production's administrator `users-prod.json`. Realm roles reach the ID token
  through a mapper, and the `basic` scope is required for `sub`. A seeded user
  lists `default-roles-bms` beside its role, as an account created through
  the API holds it: without it, no offline token. (BM-16, BM-8, BM-40,
  `docker/keycloak/realm-bms.json`)
- **A Keycloak client's description is at most 255 characters**, its column's
  size: a longer one fails the realm sync with a 500. (BM-40,
  `docker/keycloak/realm-bms.json`)
- **The sign in page is Keycloak's, themed**, and Keycloak's own registration
  stays off: only the backend assigns the owner role. (BM-3, BM-13,
  `docker/keycloak/themes/bms/login/theme.properties`)

### Errors

- **Every refusal is one envelope with a stable code**:
  `{"error": {"code", "message", ...extras}}`. The code is lower-case and never
  changes meaning once released; the message is English, for developers; the
  client words the code. A code is an `ErrorCode` constant with its status.
  (BM-36, `common/exception/ErrorCode.java`)
- **Spring's own answers keep their status**: the handler extends
  `ResponseEntityExceptionHandler`, so a wrong method stays a 405. Only what
  nothing handles is `500 internal_error`, logged and never echoed. (BM-36,
  `common/exception/ApiExceptionHandler.java`)
- **A new code goes in three places**: `ErrorCode`,
  `frontend/src/app/i18n/error-codes.json` and `errors.<code>` in the three
  dictionaries. `ErrorCodesFileTest` and `error-codes.spec.ts` fail until all
  agree. (BM-36, `common/exception/ErrorCodesFileTest.java`)

### Language, metrics, signing

- **What the server writes follows `Accept-Language`; a refusal does not.**
  The invoice PDF and generated lines are worded in the request's language; a
  refusal is a code. The languages are one list, and the system locale is
  never a fallback. (BM-4, BM-29, BM-36, `config/LocaleConfig.java::SUPPORTED`)
- **A language lives in every layer, and is added to all of them at once**:
  `i18n/<code>.ts`, `core/i18n.ts` and `public/preboot.js`; a
  `messages_<code>.properties` with its `invoice.datePattern` and
  `LocaleConfig.SUPPORTED`; the realm's `supportedLocales`, the theme's
  `locales=` and its `messages_<code>.properties`; an announcement's
  `message_<code>`; the phone's regenerated dictionaries and
  `languageNames`. (BM-29, BM-56, `config/LocaleConfig.java::SUPPORTED`)
- **Every `messages_xx.properties` holds the English keys**, tested. French
  uses the typographic apostrophe `’`, since `'` is MessageFormat's escape.
  (BM-29, BM-4, `i18n/MessageBundleParityTest.java`)
- **Nothing a client chooses becomes a metrics key**: a route is its pattern
  or `UNMATCHED`, a method is standard or `OTHER`. Counts are kept in memory
  and added once a minute; days are UTC days. (BM-31,
  `metrics/RequestStatsFilter.java`)
- **An issued invoice is signed at every download**, a draft never. The PDF is
  saved with a classic cross-reference table before signing. (BM-26,
  `signing/PdfSigner.java`)
- **A download never fails on an outside service.** The timestamp authority
  (`BMS_SIGNING_TSA_URL`, DigiCert's in production, none in development) and
  the OCSP responders are asked with a 10 s timeout; a failure is a warning
  and the signature goes without. Tests use `support/StandInAuthority`, never
  the internet. (BM-55, `signing/Http.java`)
- **The invoice PDF embeds its fonts without `GSUB`**, so ligatures never eat
  letters from copied text. (BM-13, `invoice/InvoicePdfRenderer.java`)

### Tests

- **Integration tests run on Postgres 18 through Testcontainers**, extending
  `AbstractIntegrationTest`; the Keycloak admin client is mocked. A PDF is
  checked by reading its words and signatures back. (BM-1, BM-26,
  `support/Pdfs.java`)
- **A refusal is asserted by its status and code**, with
  `assertRefused(result, status, code)`, never by its wording. (BM-36,
  `support/Refusals.java`)

## Frontend (Angular)

- **Zoneless, standalone, signals.** A screen is a lazy route; server state is
  read into signals. (BM-1, `app.routes.ts`)
- **`core/` holds what pages share, `features/` the pages, and core never
  imports a page.** A page is `features/<name>/<name>-page.ts`, its template
  `<name>-page.html` and its spec beside it, with no stylesheet of its own;
  helpers only it uses sit in its folder. `npm run lint:layers` fails on an
  import from `features/` in core. HMS's layout. (BM-37,
  `frontend/scripts/check-layers.mjs`)
- **One data module per domain**: `core/<domain>.ts` holds its types and its
  `*Api`, as the backend's packages divide them; `core/api.ts` holds only
  `API`, `core/paging.ts` the list contract. (BM-37, `core/buildings.ts`)
- **Every page that reads data has a spec for its three states**, loading,
  failed and ready, rendered through `testing/page.ts::renderPage` with a mock
  backend; a list that fails to load says so. (BM-37,
  `frontend/src/testing/page.ts`)
- **The app knows one host, its own.** Every URL is relative, nginx proxies
  `/api`, and the source names no identity provider and holds no token;
  `origins.desktop.spec.ts` fails on a request leaving the origin. (BM-8,
  `frontend/e2e/origins.desktop.spec.ts`)
- **Every request is built on `API`**, `/api/{version}` from the build's
  `API_VERSION` (`scripts/ng.mjs` makes it a define); a spec names it too,
  `e2e/support.ts::API` in Playwright. (BM-35, `core/api.ts::API`)
- **Route guards are `canMatch`**, so a screen a user may not use is never
  matched and its code never downloaded; the empty path is a component, not a
  redirect. (BM-3, `core/guards.ts::authGuard`)
- **The profile is loaded by the guards**, not an app initializer, and a failed
  request is not remembered. (BM-3, `core/session.ts`)
- **A background request carries `QUIET_UNAUTHORIZED`**, so a 401 leaves nobody
  signed in instead of navigating to the sign in page. (BM-25, BM-30,
  `core/auth.ts::QUIET_UNAUTHORIZED`)
- **Every word is a key of the English dictionary**; the other languages are
  typed `Record<MessageKey, string>`, so a missing key fails the build. The
  lookup is at runtime and the pipes are impure, so switching language needs
  no reload. A dictionary imports only types, with `import type`, so Node
  can read it as data for the phone's. The one exception is each language's
  own name in the switcher, the same whatever is in use
  (`core/i18n.ts::LANGUAGE_NAMES`). (BM-4, BM-40, BM-56, `i18n/en.ts::MessageKey`)
- **A refusal is stored as its key**, not its wording:
  `refusal(failure, fallback)` picks `errors.<code>` or the screen's fallback,
  and the `refusal` pipe words it, so it follows a language switch. (BM-36,
  `core/api-error.ts::refusal`)
- **A table shows a page, a select every row.** An API's `page()` reads one
  page for a table under `bms-pager`, which steps back from a page emptied by a
  delete; its `list()` reads every page of 200 through `readAll`, for a select,
  the dashboard or a facade. A filter resets the offset (`linkedSignal`).
  `MAX_LIMIT` is kept three times: here, in `PageQuery`, and in the phone's
  `core/paging.dart::maxLimit`, whose `readAll` reads every list whole.
  (BM-41, BM-66, `core/paging.ts::readAll`)
- **An enum label is looked up per family**, never humanised from its value.
  (BM-4, `core/money.pipe.ts::LabelPipe`)
- **A bare date is a calendar day**, read as local midnight. (BM-14,
  `core/money.pipe.ts::DayPipe`)
- **An amount is shown with its own currency**, given to the `money` pipe.
  (BM-5, `core/money.pipe.ts::MoneyPipe`)
- **No colour, space or size outside the tokens.** Every one is a custom
  property in `_tokens.scss` (a breakpoint a Sass variable in
  `_breakpoints.scss`, as a media query cannot read `var()`); the partials
  read them, and `npm run lint:styles` refuses a literal anywhere else and
  checks WCAG AA contrast in every theme. A theme only restates tokens under
  `:root[data-theme]` in its `_theme-<name>.scss`; Classic's dark block in
  `_tokens.scss` names the other themes, so a new theme is added there too.
  (BM-12, BM-37, `frontend/scripts/check-styles.mjs`)
- **The operator's contact details are settings of the frontend container**,
  not code: nginx writes `/contacts.json` from `BMS_CONTACT_*` when it starts,
  the compose files hold their dummy defaults, and the landing page reads the
  file, the one request not built on `API`. (BM-49,
  `frontend/nginx.conf.template`)
- **The theme and language are set before the first paint** by
  `public/preboot.js`, a file, so the CSP allows no inline script. Its keys and
  values mirror `core/theme.ts` and `core/i18n.ts`. (BM-12, BM-37,
  `frontend/public/preboot.js`)
- **Amber is the lit window and the focus ring, nothing else.** (BM-13,
  `core/facade.ts`)
- **A dialog is the native `<dialog>`**, opened with `showModal`; a failed save
  shows inside it. (BM-13, `core/dialog.ts::Dialog`)
- **Chart.js is loaded only with the Metrics screen**, registering only the
  parts drawn; a chart reads the theme's tokens and has a table of its
  numbers. (BM-31, `core/chart.ts`)

## Mobile (Flutter)

Paths here are under `flutter_mobile_app/`. The long form is
`docs/MOBILE_APP_ARCHITECTURE.md`.

- **HMS's layout, with no state library**: `http`, `flutter_secure_storage`,
  a `ChangeNotifier`, handed down by constructor. `flutter_appauth` is the
  one package HMS has not, as nothing else runs PKCE through the system
  browser. (BM-40, `lib/core/services.dart`)
- **A phone screen that reads data is a `Reading`**: loading, failed with a
  retry, a message or the data, and read again when pulled down; its spec
  covers each on a fake backend. The app is keyed on the session, so a
  session's end drops the pages pushed over the buildings. An amount is
  written by `money`, `intl`'s `simpleCurrency` in the web's locale for the
  language. (BM-60, `lib/core/reading.dart`)
- **The phone signs in on Keycloak's own page**, as the public client
  `bms-mobile`: the code flow with PKCE in the system browser,
  `prompt=login` so a phone that changes hands asks again, and an offline
  token for 30 days unused. The password never reaches the app. (BM-40,
  `lib/core/authenticator.dart`)
- **`MainActivity` has no `taskAffinity=""`**, which Flutter's template sets:
  with it, Keycloak's redirect opens in a task of its own and AppAuth drops
  the code ("No stored state"). (BM-40,
  `android/app/src/main/AndroidManifest.xml`)
- **The phone reaches a compose stack only through `adb reverse`**, applied
  by `scripts/phone.sh` (`phone.ps1`), run again after a device restart.
  Keycloak names itself `localhost:8081` to every client, so `10.0.2.2` or a
  network address breaks the sign-in, and the script refuses them; a real
  phone is plugged in by USB. (BM-67, `scripts/phone.sh`)
- **`api_client.dart` is the only place that refreshes**: a 401 spends the
  refresh token once, one refresh in flight; only Keycloak's refusal
  (400 or 401) ends the session, any other answer or none keeps it, and a
  refresh that lands after sign-out is dropped. Sign-out forgets the session
  first, then ends it at Keycloak. (BM-40, `lib/core/api_client.dart`)
- **Every request is built on `config.dart::apiBase`**, and a release build
  starts only with `API_ORIGIN` and `KEYCLOAK_ISSUER` on `https`. A debug
  build uses the development stack through `adb reverse`, so its issuer is
  Keycloak's own. (BM-40, `lib/core/config.dart::checkOrigins`)
- **The dictionaries are generated from the Angular ones**
  (`node tool/generate_dictionaries.mjs`): a word the phone needs goes into
  `en.ts` first, and CI fails on a stale `dictionaries.g.dart`. A refusal is
  worded `errors.<code>`, as the web's `refusal`. (BM-40,
  `lib/core/i18n.dart::refusal`)
- **The phone is tested against the stack by `node tool/e2e.mjs`**, from a
  booted emulator, before a pull request: it signs the demo users in with
  the PKCE flow in Node and passes their pairs by `--dart-define`, so a test
  starts signed in and the rest is real. Keycloak's page in the browser is
  the one step walked by hand. A test that needs the stack skips without
  the pairs. (BM-68, `tool/e2e.mjs`)
- **`tokens.dart` mirrors Classic's light tokens by hand**; `tokens_test.dart`
  reads `_tokens.scss` and fails on a drift. (BM-40, `lib/core/tokens.dart`)

## Tooling

- **Every build input is pinned**: actions by commit with the release as a
  comment, images as `version@digest`, and Dependabot proposes the next of
  each weekly. Postgres's pin in `AbstractIntegrationTest` is the one it does
  not see, moved by hand with the compose files, and given by digest alone:
  Testcontainers refuses `postgres:tag@digest`. nginx stays on its stable
  series (an even minor) and Postgres within its major; both are moved past
  them by hand. (BM-34, `.github/dependabot.yml`)
- **The start scripts wait until every service is healthy**
  (`up -d --build --wait`), so a service gets a healthcheck: without one it
  counts as ready the moment it runs. nginx answers `GET /health`, asked at
  `127.0.0.1`, since busybox `wget` tries IPv6 first. (BM-34,
  `docker-compose.yml`)
- **`ci.yml` is the gate**: Backend, Frontend (unit tests, `lint:styles`,
  `lint:layers` and the production build), Mobile (the dictionaries,
  `flutter analyze`, `flutter test`), End-to-end and Docker stack, the five
  checks branch protection requires. The Docker job starts and stops the
  development stack and checks the production files as written: shellcheck,
  the compose file resolved on the example settings, `check-proxy-pins.sh`,
  `caddy validate`. Nothing
  is path-filtered, as a skipped required job never resolves. (BM-34, `.github/workflows/ci.yml`)
- **nginx sends a strict Content-Security-Policy** with `index.html`; critical
  CSS inlining is off, and `csp.desktop.spec.ts` fails on any violation.
  (BM-24, `frontend/e2e/csp.desktop.spec.ts`)
- **The end to end suite runs against the whole stack**, on its own compose
  project, before every push (`.githooks/pre-push`) and on every pull request.
  It uses the development ports, so the two stacks never run at once; the
  script starts the stack and calls `npm run e2e:compose`. (BM-3, BM-37,
  `scripts/e2e.sh`)
- **A spec names no address.** The app is Playwright's `baseURL`
  (`E2E_BASE_URL`); Keycloak, Mailpit and the client secret are
  `E2E_KEYCLOAK_URL`, `E2E_MAILPIT_URL` and `E2E_KEYCLOAK_CLIENT_SECRET`,
  their development defaults in `support.ts` alone. A signed in page is
  `inApp`: on the app's origin and off Keycloak's `/realms/`, which production
  serves on that origin. So one suite runs on both stacks. (BM-42,
  `frontend/e2e/support.ts`)
- **A Playwright spec says by its name what it runs on**: `*.desktop.spec.ts`
  in Desktop Chrome, `*.mobile.spec.ts` on a Pixel 5. No tablet project, as
  no screen is used on a desk tablet. (BM-37, `frontend/playwright.config.ts`)
- **Playwright pins the browser's locale** to `en-GB`. (BM-4,
  `frontend/playwright.config.ts`)
- **A spec asserts with a retrying matcher** (`toHaveText`), never a read into
  an array: zoneless change detection lands a tick later. (BM-4,
  `frontend/e2e/language.desktop.spec.ts`)
- **A script is executable in git itself** (`git update-index --chmod=+x`), as
  a Windows checkout does not record a local `chmod`. (BM-3,
  `scripts/enable-git-hooks.sh`)
- **Logs are read where Docker keeps them.** The scripts wrap
  `docker compose logs`; the Dozzle viewer sits behind the `logs` profile,
  which the stop scripts name. (BM-28, `scripts/logs.sh`)
- **In production Caddy sends `/api` straight to the backend**, and refuses
  Keycloak's admin paths. (BM-16, `docker/caddy/Caddyfile`)
- **Only Caddy names the client.** Its address is pinned on the production
  subnet, below Docker's dynamic `ip_range` (Caddy starts last, and its
  address would be taken), and the backend (Tomcat's `internal-proxies`) and
  Keycloak (`KC_PROXY_TRUSTED_ADDRESSES`) believe forwarded headers from it
  alone; `check-proxy-pins.sh` fails in CI when the three disagree. (BM-38,
  `scripts/check-proxy-pins.sh`)
- **Every secret in the production compose file is guarded with `:?`.**
  (BM-24, `docker-compose.prod.yml`)
- **Every production container drops every capability** and gains no
  privilege after it starts; a capability is added back only once the service
  was seen to fail without it, and the comment says why. (BM-38,
  `docker-compose.prod.yml`)
- **Production is run through `scripts/prod.sh`**, any compose command on
  `docker-compose.prod.yml` with `.env.prod`, and **runs released images**:
  the server builds nothing. `scripts/release-<os>` refuses a dirty tree, a
  version with no `RELEASE_NOTES.md` section and one already published, and
  pushes only once both images are built. (BM-38, `scripts/release-mac.sh`)
- **A plain backup never leaves the server.** `backup.sh` refuses a remote
  with no `age` recipient, writes each file as `.partial`, prunes nothing
  when a copy failed, and the backup scripts read only the `BMS_*` settings
  (`env.sh`), so `rclone` sees no password. (BM-38, `scripts/backup.sh`)
