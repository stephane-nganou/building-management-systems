# Release notes

One `## vX.Y.Z - date` section per release, written before it is published.
Add changes under `## Unreleased` as they land, and rename it when releasing.
From phase 6 of `REFACTORING.md` (BM-38) the release script refuses a version
with no section here.

There are no published images yet: the production stack builds them on the
server from a checkout (`GO_LIVE.md`, Every release). The backend runs Flyway
on start, so a release needs no manual migration step; a migration is forward
only, so going back is safe only when the release ran none.

## Unreleased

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
  the backend (`scripts/start-prod.sh` does both); `keycloak-sync` moves the
  redirect URI on start. A phone client calling `/api/...` must add `/v1`.
- Every refusal is one envelope with a stable code (BM-36):
  `{"error": {"code", "message", ...}}` replaces `ProblemDetail`, and the
  client words the code in English, French or German, so a message now
  follows a language switch. Bean validation answers 422 `validation_error`
  (was 400 with `fieldErrors`); a request with nobody signed in gets a body,
  401 `not_signed_in`; a rate limited sign up sends `Retry-After`. The
  backend no longer translates refusals. **The operator must**: rebuild the
  frontend with the backend (`scripts/start-prod.sh` does both). A phone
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
  (`scripts/start-prod.sh` does both). A phone client reads `items` and asks
  `limit` and `offset` instead of `page` and `size`.
- The Angular client in HMS's layout (BM-37): SCSS partials on tokens with
  `npm run lint:styles`, `core/` and one folder per page, page tests,
  `preboot.js` for the theme and language before the first paint (the CSP
  allows no inline script now), and Playwright `desktop` and `mobile`
  projects; `npm run e2e` is `npm run e2e:compose`. Nothing looks different,
  but a list that fails to load now says so instead of showing nothing.
  **The operator must**: rebuild the frontend (`scripts/start-prod.sh` does).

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
