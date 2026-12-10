# Release notes

One `## vX.Y.Z - date` section per release, written before it is published.
Add changes under `## Unreleased` as they land, and rename it when releasing.
The release script (`scripts/release-<os>`, BM-38) refuses a version with no
section here.

A release is two images on Docker Hub, `<repository>:<version>-backend` and
`-frontend`, which the server pulls (`GO_LIVE.md`, Every release). The backend
runs Flyway on start, so a release needs no manual migration step; a migration
is forward only, so going back is safe only when the release ran none.

## Unreleased

- The phone app shows every building, apartment and tenant however many
  there are (BM-66): each list is read through all its pages, where it
  stopped at the first 200. Phone only; no migration.
- The phone app opens a building's apartments (BM-60), read only: label,
  rooms, rent in the building's currency, status and the active tenant,
  under the reader's apartment and tenant grants. `GET /tenants` takes
  `buildingId`, as `GET /apartments` does. No migration.
- Spanish (BM-56), addressed with "usted": every screen, the phone app, the
  sign in page, the invoice PDF and announcements. The language switcher is
  now a list of the languages by their own names. Migration `V12` adds the
  announcements' Spanish message; the realm sync adds the locale on start.
- An issued invoice's signature stays checkable after its certificate
  expires (BM-55): it is dated by a timestamp authority (PAdES B-T) and
  carries the certificates and OCSP answers to check it offline (B-LT).
  `BMS_SIGNING_TSA_URL` in `.env.prod` names the authority, DigiCert's
  unless set; the backend needs to reach it and the OCSP responders over
  the internet. An authority or responder that cannot be reached leaves the
  invoice signed without, and a warning in the backend log.
- The landing page's contact details are settings (BM-49):
  `BMS_CONTACT_EMAIL`, `BMS_CONTACT_PHONE` and `BMS_CONTACT_ADDRESS` in
  `.env.prod`, served by nginx as `/contacts.json` and applied by restarting
  the frontend, no new image. Unset, they are dummy values: set them before
  going live.
- The phone app is tested end to end on an emulator against the whole stack
  (BM-68): `node flutter_mobile_app/tool/e2e.mjs` signs the demo users in
  with the phone's PKCE flow and runs the app signed in, through a refresh
  at Keycloak and a sign-out. `scripts/phone.sh --setup` (`phone.ps1`)
  applies the reverses without running the app. No change to the
  application.
- The phone app runs against a compose stack in one command (BM-67):
  `scripts/phone.sh` (`phone.ps1` on Windows) checks the stack, applies
  `adb reverse` and runs the debug build; it refuses `10.0.2.2`, where the
  sign-in cannot finish. No change to the application.
- Tests keep the documentation honest (BM-39): `DiagramsTest` fails when
  `DIAGRAMS.md`'s ER diagram or its new package table drifts from the schema
  or the source, and `PublicRoutesTest` when a route answers without a
  session without being declared public. No change to the application.
- The end to end suite runs against the production stack too (BM-42): the
  specs read the stack's addresses from `E2E_*` settings, the development
  stack's by default. No change to the application.
- The phone app (BM-40): `flutter_mobile_app/`, for owners and assistants.
  It signs in on Keycloak's own page through the phone's browser (the code
  flow with PKCE, the new public client `bms-mobile`, an offline token good
  for 30 days unused) and lists the buildings, in three languages. Not yet in
  a store (`PLAN.md`, E6.8).
- **The API refuses a bearer token that does not name it** (`aud`
  `bms-backend`, BM-40). No client sent one before the phone; the browser's
  session is unchanged. The realm sync adds `bms-mobile` on start. **The
  operator need do nothing**: seeded users now hold `default-roles-bms`, but
  the sync leaves existing users as they are, and production's administrator
  does not use the phone.

## v1.1.0 - 2026-12-08

The refactoring into the siblings' shape (BM-32's plan, phases 1 to 6), and
the first release published as images. Still 11 migrations: none was added
since v1.0.0. **The operator must**: the steps of the BM-38 entry below, which
move a server from building on itself to pulling this release.

- The documentation in A-Shop's and HMS's format (BM-33): `CONVENTIONS.md`,
  `BACKEND_ARCHITECTURE.md`, `DIAGRAMS.md` (was `ARCHITECTURE_DIAGRAMS.md`),
  `PLAN.md`, `GO_LIVE.md` and `RESTORE.md` (were `DEPLOYMENT.md`),
  `ADVERSARY_REVIEW.md`, and one section per ticket in
  `IMPLEMENTATION_STATUS.md`. No code changed; nothing for the operator to do.
- Process and CI in the siblings' shape (BM-34): `ci.yml` with a Docker stack
  job, Dependabot, branches `BM-nn-slug` and commits `BM-nn Summary`. Every
  image is pinned by version and digest, which moves Postgres to 18.7,
  Keycloak to 26.8.2, nginx to 1.30.8 (from 1.27), Caddy to 2.11.9, mailpit
  to 1.34.1 and Dozzle to 11.6.1. `scripts/start-prod.sh` now returns only once
  every service is healthy, and fails if one is not. Keycloak 26.8.2's admin
  API needs the `kc-admin-api` scope on `bms-backend`, which `keycloak-sync`
  applies on start. **The operator must**: nothing; the next start pulls the
  pinned images.
- The API is versioned by URL (BM-35): `/api/v1/...` instead of `/api/...`,
  the sign in flow included (`/api/v1/auth/login/keycloak`). The version is one
  setting, `API_VERSION` (`v1` when unset), given by compose to the backend,
  the frontend's build and the realm's redirect URI. The old paths answer 404;
  Swagger stays at `/swagger-ui.html`. The Metrics screen's signed PDF count
  includes the days before. **The operator must**: rebuild the frontend with
  the backend (this release's two images go together); `keycloak-sync` moves the
  redirect URI on start. A phone client calling `/api/...` must add `/v1`.
- Every refusal is one envelope with a stable code (BM-36):
  `{"error": {"code", "message", ...}}` replaces `ProblemDetail`, and the
  client words the code in English, French or German, so a message now
  follows a language switch. Bean validation answers 422 `validation_error`
  (was 400 with `fieldErrors`); a request with nobody signed in gets a body,
  401 `not_signed_in`; a rate limited sign up sends `Retry-After`. The
  backend no longer translates refusals. **The operator must**: rebuild the
  frontend with the backend (this release's two images go together). A phone
  client reads `error.code` instead of `detail`.
- Every list is a page (BM-41): `{items, total, limit, offset}` replaces the
  bare arrays of buildings, apartments, tenants, assistants, accounts, periods
  and announcements, and the `{content, page}` of expenses and invoices.
  `limit` (50 by default, at most 200) and `offset` choose the page; a limit
  out of range is 422 `validation_error` (was clamped to 200). `sort` takes
  the answer's field names a list allows, `-` for descending, and answers 400
  `invalid_sort` otherwise (was ignored). Every list screen pages its table;
  the selects and the dashboard still read every row. No migration.
  **The operator must**: rebuild the frontend with the backend
  (this release's two images go together). A phone client reads `items` and asks
  `limit` and `offset` instead of `page` and `size`.
- The Angular client in HMS's layout (BM-37): SCSS partials on tokens with
  `npm run lint:styles`, `core/` and one folder per page, page tests,
  `preboot.js` for the theme and language before the first paint (the CSP
  allows no inline script now), and Playwright `desktop` and `mobile`
  projects; `npm run e2e` is `npm run e2e:compose`. Nothing looks different,
  but a list that fails to load now says so instead of showing nothing.
  **The operator must**: nothing beyond deploying this release.

- Releases, off-site backups and the restore drill (BM-38). Production runs
  released images: `scripts/release-mac.sh` (`release-windows.ps1`) builds
  the backend and frontend for amd64 and arm64 and pushes them to Docker Hub,
  refusing a dirty tree, a version with no section here and one already
  published. `scripts/prod.sh` runs any compose command on
  `docker-compose.prod.yml` with `.env.prod`, and replaces `start-prod.sh`,
  `stop-prod.sh` and `logs-prod.sh`. The compose `backup` service is gone:
  `scripts/backup.sh`, from host cron, dumps both databases, encrypts them
  with `age` and copies them off the server with `rclone`;
  `scripts/backup-age.sh` fails on a stale or plain one, and
  `scripts/restore-drill.sh` proves the newest loads. Only Caddy names the
  client: its address is pinned, and the backend and Keycloak believe
  `X-Forwarded-For` from it alone (a container on the network could pass the
  registration limit before). Every container drops every capability but
  those measured to be needed. `install-hooks.*` is `enable-git-hooks.*`.
  **The operator must**, on the server: `mv .env.production .env.prod`;
  add `BMS_IMAGE_REPOSITORY=greatness/bms`, `BMS_VERSION=v1.1.0` and the
  `BMS_BACKUP_*` settings of `.env.prod.example`;
  `apt install age rclone`, make the key and the remote and install both cron
  lines (`GO_LIVE.md`, Deploy day); `git pull`; then
  `scripts/prod.sh down --remove-orphans` (data and certificates kept: the
  network moves to its fixed subnet, and the old `backup` container would
  hold it, so `up` alone fails) and
  `scripts/prod.sh pull && scripts/prod.sh up -d --wait`. The old dumps in
  `backups/` are kept, and are plain: delete them once the first encrypted
  backup is off the server.

## v1.0.0 - 2026-10-07

What `main` runs at `ce80661` (BM-30, 2026-10-07), the first version for a
pilot: buildings, apartments, tenants, expenses, rent and cold water invoices
as PDF, signed once issued, the profit and loss per building and in total,
assistants with 11 permissions, subscriptions with a 30 day trial, the
administrator's Accounts, Metrics and Announcements, a landing page, English,
French and German, three themes, and the production stack behind Caddy with
nightly backups.

- **Migrations**: 11 (`V1__init.sql` to `V11__announcements.sql`), applied by
  the backend on start.
- **The operator must**: fill in `.env.production` (`GO_LIVE.md`, Deploy day),
  including an SMTP relay, which the stack refuses to start without; put the
  invoice signing keystore in `secrets/signing.p12`; copy the backups off the
  server.
