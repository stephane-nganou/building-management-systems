# Refactoring to the A-Shop and HMS architecture

Written for BM-32. This document changes no code: it compares this project with
its two siblings, A-Shop (`../my-a-shop`) and HMS (`../hotel-management-systems`),
and lays out, step by step, how to bring it to their architecture and their
documentation format while the backend stays Java. Each phase below is meant to
become one Jira ticket of its own.

## 0. The short version

The siblings share one shape: a lean `CLAUDE.md` that imports
`docs/CONVENTIONS.md`, a fixed set of documents under `docs/`, one
`### XX-nn` section per ticket in `IMPLEMENTATION_STATUS.md`, an API versioned by
URL with the version as a setting, one error envelope with stable codes, one
`ci.yml`, release and backup scripts that refuse to run on a bad state, and
diagrams kept honest by a test. BMS already has most of the *engineering* (a
production stack behind Caddy, backups, Playwright, i18n, themes) but little of
the *format*.

Where A-Shop and HMS differ, HMS wins: it is A-Shop's format refined (BM-32
decision). Three things do not move:

- **Java stays.** Spring Boot 4.1, Java 25, Maven. The siblings' Python
  conventions are translated, not copied (section 4).
- **Keycloak stays.** The siblings issue their own opaque tokens with a refresh
  cookie; BMS keeps Keycloak, and `BACKEND_ARCHITECTURE.md` documents it instead.
- **Flyway and the package-per-feature layout stay.** They are the idiomatic
  Java equivalents of Alembic and of the siblings' feature-named modules.

| Phase | What | Size | Risk |
|---|---|---|---|
| 1 | The documentation format | M (docs only) | none |
| 2 | Process: branches, commits, `ci.yml`, Dependabot, pinning | S | low |
| 3 | The API versioned by URL (`/api/v1`) | M | medium: every path |
| 4 | One error envelope with stable codes | M | medium: every refusal |
| 5 | The Angular client in the siblings' layout | L | low per step, many steps |
| 6 | Operations: `prod.sh`, releases, backups, restore drill | M | low |
| 7 | Tests that keep the docs honest | S | none |
| 8 | The Flutter phone app | XL | separate product work |

Phases 1 and 2 first, then 3 and 4 (they touch the same files, so one after the
other), then 5, 6 and 7 in any order, and 8 last.

Read section 8 before starting any phase: it records what the review of this
document found, and where it contradicts a step, it wins.

## 1. What was compared, and how

- The three repositories as of 2026-12-06: BMS at `ce80661` (after BM-30),
  A-Shop at `9283e44` (v2.7.1), HMS at `e07a6a0` (HMS-108).
- For each: the top-level layout, `CLAUDE.md`, every file under `docs/` (outline
  and length), `scripts/`, `.github/`, the compose files, the backend layout,
  the error path, the identity model, the Angular layout, and the git history
  for branch and commit naming.
- The appendix lists the commands that produced the figures quoted here.

## 2. The target, in one page

What both siblings do, in HMS's version where they differ.

**`CLAUDE.md`** (HMS: 45 lines) holds only: Overview, Development process (the
same four steps as here), Technical design (one bullet per part: backend,
frontend, mobile, Docker, API versioning, docs, process), and "Conventions and
history", which is `@docs/CONVENTIONS.md` (imported, so always in context) plus
the rule that `IMPLEMENTATION_STATUS.md` is never read whole but grepped by
ticket id, route or file.

**`docs/`**

| File | Holds |
|---|---|
| `CONVENTIONS.md` | The rules, each a bullet: **the rule in bold**, why, then `(XX-nn, path::symbol)`. Sections Process, Backend, Frontend, Mobile, Tooling. A rule is written once the code it governs exists. |
| `BACKEND_ARCHITECTURE.md` | The long form behind CONVENTIONS' Backend section: numbered sections (1 Layout as an annotated tree, 2 Versioning, 3 Identity, 4 Errors, 5 Lists, 6 Rate limiting, 7 Request metrics, 8 Logging, 9 Testing, then one per domain, last Known limitations). Every heading names its ticket. |
| `MOBILE_APP_ARCHITECTURE.md` | The same for the Flutter app. |
| `DIAGRAMS.md` | The system in Mermaid: 1 Deployment and CI, 2 Backend, 3 Angular client, 4 Phone app, 5 Entity relationships, 6 Sequences, 7 States. A test fails when a table, a foreign key or a module is missing or drawn but gone. |
| `IMPLEMENTATION_STATUS.md` | An intro, `## Standing notes` (verification, bite-checks), then one `### XX-nn Title - DONE` per ticket, oldest first, each with **Decisions** (with the alternatives), **Built**, **Pinned**, **Measured**, **Verified**, **Bug found**, **Review**, **Known limitations** as they apply. |
| `PLAN.md` | Vision, research, roles, backlog (epics, stories, phases), decisions open, Jira mapping. |
| `RELEASE_NOTES.md` | `## Unreleased`, then `## vX.Y.Z - date` per release: what it holds, the migration count, what the operator must do. The release script refuses a version with no section. |
| `RESTORE.md` | What is backed up, the drill, a real restore, a dated log of drills. |
| `GO_LIVE.md` | The checklist: the stack, backups, deploy day, every release, each item marked proven. |
| `ADVERSARY_REVIEW.md` | A hostile review: findings table (`# - Finding - Severity - Status`, the status naming the fix ticket), one subsection per finding with evidence, what was refuted, what held, how to reproduce. Nothing is fixed in the review itself. |

Analysis documents (such as this one, or A-Shop's `GO-LIVE-PART-1.md`) open with
`## 0. The short version`, end with the tickets they suggest and an
"Appendix: how the claims were verified", and say which ticket they were
written for.

**Mechanics**

- The API is served at `/api/{API_VERSION}`, `v1` by default, the version a
  setting on every side (backend, Angular build define, compose). No literal
  version anywhere but the setting's default.
- Every refusal is `{"error": {"code": "...", "message": "..."}}`. The code is
  the contract: lower-case, stable, switched on by the client, which translates
  it. The message is English, for developers. Validation failures are
  `422 validation_error` with `fields`; anything unexpected is
  `500 internal_error`, its stack trace in the log only.
- A route is public only by name, and a test fails on a route that answers
  without a session unless it is in the public list.
- One `.github/workflows/ci.yml`: backend, frontend (unit tests, style lint,
  production build with budgets), end to end, mobile, Docker stack (start,
  curl the health URLs, stop, shellcheck, the production compose resolved,
  `caddy validate`). Actions pinned by commit SHA, images by digest,
  `permissions: contents: read`, `dependabot.yml` for every ecosystem.
- `scripts/`: start and stop per OS (with `--wait`), `prod.sh`, release per
  OS, `backup.sh`, `backup-age.sh`, `restore-drill.sh`, `env.sh`,
  `check-proxy-pins.sh`.
- Angular: `core/` (services, pure modules, UI primitives, one data module per
  domain, each beside its spec), `features/<name>/` (one folder per page:
  `.ts`, `.html`, `.scss`, `.spec.ts`), SCSS partials `_tokens`, `_base`,
  `_components`, `_theme-*`, `npm run lint:styles`, Playwright specs named
  `*.desktop.spec.ts` and `*.mobile.spec.ts`.
- Branches `HMS-nn-slug`; commits `HMS-nn Sentence-case summary`; two tickets in
  one commit are `HMS-19 HMS-20 ...`.

## 3. Where BMS stands

| Area | Target (HMS first) | BMS today | Phase |
|---|---|---|---|
| `CLAUDE.md` | Lean, imports CONVENTIONS | 60 lines, title "The shops management system web app", status file said to be ~770 lines (it is 947) | 1 |
| Conventions | `CONVENTIONS.md` | 75 bullets under "Deliberate decisions" in the status file, mixing rules and history | 1 |
| Backend long form | `BACKEND_ARCHITECTURE.md` | Spread over README "How access works", the diagrams and the status file | 1 |
| Diagrams | `DIAGRAMS.md`, test-enforced | `ARCHITECTURE_DIAGRAMS.md`, 1350 lines, 18 sections, no test | 1, 7 |
| Status | One section per ticket | By topic: table, "For BM-nn" passages, decisions, "Not built yet", "Known rough edges" | 1 |
| Plan | `PLAN.md` | None; "Not built yet" lives in the status file | 1 |
| Releases | `RELEASE_NOTES.md` + gated script | None; images are built on the server | 1, 6 |
| Operations | `GO_LIVE.md`, `RESTORE.md` | `DEPLOYMENT.md` (install, update, backups, restore), `GO-LIVE-PART-1.md` (analysis) | 1, 6 |
| Security review | `ADVERSARY_REVIEW.md` | `ADVERSARY_REVIEW/README.md` (a folder of one file) | 1 |
| API prefix | `/api/v1`, a setting | `/api` in 11 `@RequestMapping`s, security rules, interceptors, two filters, the Keycloak callback, 23 frontend and 276 test literals | 3 |
| Errors | `{"error":{"code","message"}}`, client translates | RFC 7807 `ProblemDetail`, server translates `detail` (40 `error.*` keys), screens show `response.error.detail` | 4 |
| Identity | Own tokens | Keycloak (kept) | none |
| Backend layout | Feature-named modules, thin HTTP layer | Package per feature, controllers thin; `identity`/`user` overlap, `config` holds 14 mixed classes | 1 (documented), 5b optional |
| Angular | `features/<name>/` folders, SCSS tokens, `lint:styles` | Flat `features/*.ts` with inline templates and styles (up to 402 lines), `shared/`, one `models.ts` and one `api.ts`, plain CSS | 5 |
| End to end | Desktop and mobile projects | 27 tests, Chromium desktop only, against the whole stack | 5 |
| CI | `ci.yml`, five jobs, pinned | `e2e.yml` named "tests", three jobs, actions by tag | 2 |
| Images | Pinned by digest | By tag (`postgres:18-alpine`, `caddy:2.11-alpine`, ...) | 2 |
| Scripts | start/stop with `--wait`, prod, release, backup, drill | start/stop without `--wait`, `start-prod.sh`, `logs*.sh`, `e2e.*`, `install-hooks.*`, `sync-realm.mjs` | 6 |
| Branches and commits | `HMS-nn-slug`, `HMS-nn Summary` | `feat/`, `feature/`, `fix/` prefixes, `BM-nn: summary`, merge commits | 2 |
| Mobile | `flutter_mobile_app/` | None (the backend already accepts bearer tokens) | 8 |
| Clutter | none | `.github/modernize/java-upgrade/` (Copilot tooling, unrelated) | 2 |

## 4. What stays, and how the siblings' rules translate to Java

| Sibling (Python) | BMS (Java) |
|---|---|
| Alembic owns the schema; CI runs `alembic check` and a head -> base -> head round trip | Flyway owns the schema, `ddl-auto: validate` refuses a drift at start-up. Flyway Community has no undo, so there is no round trip: a migration is forward only, and a release says whether rolling back is safe (no migration ran) as A-Shop's notes do. |
| SQLite and Postgres both in CI | Postgres only, through Testcontainers. SQLite would add a second dialect to Flyway scripts for no gain. |
| `app/config.py`, every setting an environment variable | `application.yml` with `${BMS_*:default}`, already so. |
| `routers/` hold HTTP, domain modules hold the rules | Controllers hold HTTP, services hold the rules, already so. |
| `ApiError(status, code)` and one handler | `ApiException(status, code)` and the existing `@RestControllerAdvice` (phase 4). |
| `ROUTERS` mounted once on `API_PREFIX` | `addPathPrefix` for every `@RestController` (phase 3). |
| `tests/conftest.py::API` | A `Api.path("/buildings")` helper in `src/test/java/com/bms/support` (phase 3). |
| `test_public_routes.py`, `test_diagrams.py` | `PublicRoutesTest`, `DiagramsTest` (phase 7). |
| Own sessions, refresh cookie | Keycloak, the backend's session cookie for the browser, bearer tokens for the phone. |
| uv, pytest, ruff | Maven, JUnit 5, Testcontainers. |

## 5. The plan, step by step

Every phase is one ticket on one branch, and every step leaves all three suites
green (`mvn test`, `npm test`, `scripts/e2e.sh`). Each phase ends the siblings'
way: tests, a production build without a budget warning, a walk in a real
browser, and a `### BM-nn` section appended to `IMPLEMENTATION_STATUS.md`.
"Decisions" lists what has more than one defensible answer; put it to the user
when the ticket is picked up.

### Phase 1 - The documentation format

Documents only; no code changes, so nothing can break. Do it first: every later
phase then has a `CONVENTIONS.md` to update and a status section to append.

**Where today's documents go**

| Today | Becomes |
|---|---|
| `CLAUDE.md` | Rewritten in HMS's shape (step 1.1) |
| `docs/IMPLEMENTATION_STATUS.md`, "Deliberate decisions" that are rules | `docs/CONVENTIONS.md` |
| The same, decisions that are history | The `### BM-nn` section they are tagged with |
| "Built and working end to end" table and "For BM-nn" passages | The `### BM-nn` sections (Built, Verified) |
| "Tests" | `BACKEND_ARCHITECTURE.md` 9 Testing, CONVENTIONS' Process |
| "Not built yet" | `PLAN.md` backlog |
| "Known rough edges" | `BACKEND_ARCHITECTURE.md` Known limitations, or the ticket's Known limitations |
| README "How access works" | `BACKEND_ARCHITECTURE.md` 3 Identity |
| `docs/ARCHITECTURE_DIAGRAMS.md` | `docs/DIAGRAMS.md` (renamed with `git mv`, regrouped) |
| `docs/DEPLOYMENT.md` | `docs/GO_LIVE.md` (install, deploy day, every release) and `docs/RESTORE.md` (backups, restore) |
| `docs/ADVERSARY_REVIEW/README.md` | `docs/ADVERSARY_REVIEW.md` in HMS's format, the Status column naming BM-19 to BM-24 |
| `docs/GO-LIVE-PART-1.md` | Stays: an analysis document, as in A-Shop |
| `README.md` | Stays, shortened to Run, Production and pointers into `docs/` (A-Shop keeps one; HMS has none) |

**Steps**

1. **`CLAUDE.md`.** Copy HMS's sections. Overview: the existing paragraph,
   spelling fixed ("apartment", "buildings"), the SQLite remark dropped.
   Technical design: one bullet each for backend (Spring Boot 4.1, Java 25,
   Maven, Flyway owns the schema, Postgres through Testcontainers), frontend
   (Angular, zoneless, signals, OnPush, tokens), identity (Keycloak, session
   cookie for the browser, bearer for the phone), Docker (compose for dev and
   production, Caddy and nginx, images pinned, scripts per OS), API versioning
   (from phase 3; until then say "planned in REFACTORING.md"), docs, process.
   Then `## Conventions and history` with `@docs/CONVENTIONS.md` and the
   grep-only rule. Check: `CLAUDE.md` under 60 lines; a new session shows
   CONVENTIONS loaded.
2. **`docs/CONVENTIONS.md`.** Walk the 75 "Deliberate decisions" bullets. A
   bullet that tells the next ticket what to do (for example "every write
   route is listed in `ReadOnlyIntegrationTest`") becomes a rule in HMS's
   form: `- **Rule.** Why. (BM-nn, path::Symbol)`, filed under Process,
   Backend, Frontend or Tooling. A bullet that only records what was chosen
   once stays in its ticket's section. Add the Process rules the siblings
   share: incremental steps, bite-checked guard tests, what a ticket ends
   with, decisions to the user first, no dependency without a measured
   reason, diagrams updated in the same pull request. Check: every rule names
   a ticket and a file that exists (`grep` each path).
3. **`docs/IMPLEMENTATION_STATUS.md`.** Rewrite in HMS's shape: the intro,
   `## Standing notes` (the existing conventions: 1440 and 390 wide, light and
   dark, every theme, every language, the wire watched, the Playwright suite
   run), then one `### BM-nn Title - DONE` per ticket, oldest first, for every
   ticket in `git log` (BM-1 to BM-31, those that exist). Each section is
   assembled from its "For BM-nn" passage, its table row and its tagged
   decisions; the PR description fills gaps. Drop "Last updated" (the newest
   section says it). Check: every `BM-nn` in the old file appears in the new
   one (`grep -o 'BM-[0-9]*' | sort -u`, compared old against new); no ticket
   section is empty.
4. **`docs/BACKEND_ARCHITECTURE.md`.** HMS's numbering, written for Java:
   1 Layout (an annotated tree of `com.bms.*`, one line per package with its
   ticket), 2 Versioning (planned, phase 3), 3 Identity (Keycloak, the
   session cookie and CSRF, bearer tokens, realm roles, the 11 assistant
   permissions, `CurrentUserService`, the interceptors and the realm sync),
   4 Errors (today's `ProblemDetail`, phase 4 later), 5 Lists (expenses
   and invoices are Spring `Page`s of 50, the other lists unpaged), 6 Rate
   limiting, 7 Request metrics (BM-31), 8 Logging (BM-28),
   9 Testing (Testcontainers, `support/`, the guard tests), 10 Signing
   (BM-26), then one section per domain (buildings, apartments, tenants,
   invoices, expenses, reports, subscriptions, assistants, announcements,
   administration), last Known limitations. Check: each section's code
   references exist.
5. **`docs/DIAGRAMS.md`.** `git mv docs/ARCHITECTURE_DIAGRAMS.md docs/DIAGRAMS.md`,
   then regroup the 18 sections under HMS's seven headings: 1 Deployment and
   CI (today's 1), 2 Backend (2, 4, 5, 18), 3 Angular client (6, 16, 17),
   4 Phone app (a placeholder until phase 8), 5 Entity relationships (3, 7),
   6 Sequences (8 to 14), 7 States (15). Keep the Mermaid; write the ER
   relations as `PARENT ||--o{ CHILD : column` so phase 7's test can read them.
   Fix every link to the old name (`grep -rn ARCHITECTURE_DIAGRAMS`).
6. **`docs/PLAN.md`.** HMS's sections: 1 Vision, 2 Research (the processes a
   landlord runs), 3 Architecture (what BMS shares with A-Shop and HMS, and
   where it differs: Java, Keycloak), 4 Roles (owner, assistant, administrator),
   5 Backlog (epics from "Not built yet" and from this document's phases),
   6 Decisions open, 7 Jira mapping (BM-nn per story).
7. **`docs/RELEASE_NOTES.md`.** HMS's header and an `## Unreleased` section.
   The first `## v1.0.0` describes what runs in production today, with its
   migration count (`ls backend/src/main/resources/db/migration | wc -l`,
   currently 11).
8. **`docs/GO_LIVE.md` and `docs/RESTORE.md`** from `DEPLOYMENT.md`, in HMS's
   sections; delete `DEPLOYMENT.md`. `RESTORE.md`'s Log section starts empty
   until phase 6 runs the first drill.
9. **`docs/ADVERSARY_REVIEW.md`.** `git mv` the folder's README, then reshape:
   the findings table with a Status column naming the ticket that fixed
   each finding (BM-19 to BM-24) or "open", each finding as `### n. Title - Severity`.

**Decisions**: the product name in titles (BMS, Building Management System or
Hausbuch; today all three appear); whether README stays (A-Shop) or goes (HMS).

### Phase 2 - Process: branches, commits, CI, pinning

1. **Naming.** Branches `BM-nn-slug` (no `feat/`, `feature/`, `fix/`),
   commits `BM-nn Sentence-case summary` (no colon), two tickets
   `BM-nn BM-mm ...`. Written into CONVENTIONS' Process.
2. **`ci.yml`.** `git mv .github/workflows/e2e.yml .github/workflows/ci.yml`,
   name it `CI`, then add: top-level `permissions: contents: read`;
   `concurrency` cancelling superseded runs on pull requests only; every
   action pinned by commit SHA with its release in a comment; a frontend
   `npm run build` (budgets are errors); a **Docker stack** job that runs
   `scripts/start-linux.sh`, curls the backend health
   (`/actuator/health`), the frontend and Keycloak, runs
   `scripts/stop-linux.sh` and asserts no container is left, runs
   `shellcheck scripts/*.sh`, resolves `docker-compose.prod.yml` against
   `.env.production.example` (`docker compose config -q`) and runs
   `caddy validate` on `docker/caddy/Caddyfile`. Update branch protection to
   the new job names.
3. **`dependabot.yml`**: maven, npm, github-actions, docker (both
   Dockerfiles) and docker-compose, weekly and grouped.
4. **Pin images by digest**: `postgres:18-alpine` becomes
   `postgres:18.x-alpine@sha256:...`, the same for Caddy, Keycloak, node,
   nginx, mailpit, Dozzle, and the Dockerfiles' base images. Dependabot keeps
   them current.
5. **Start and stop with `--wait`**: `docker compose up -d --build --wait`,
   so the start scripts return when every service is healthy and fail when
   one is not. The frontend service has no healthcheck today; give nginx a
   `GET /health` location, as HMS does, and check it.
6. **Remove `.github/modernize/`.**

Check: the CI run on the pull request shows the new jobs green; a broken
Caddyfile (bite-check) fails the Docker job.

### Phase 3 - The API versioned by URL

**Backend**

1. A setting: `bms.api.version: ${BMS_API_VERSION:v1}` in `application.yml`,
   read by one class, `com.bms.config.ApiVersion`, which exposes
   `prefix()` (`/api/v1`) and `path(String)`.
2. Prefix every controller once, Spring's documented way:

   ```java
   @Override
   public void configurePathMatch(PathMatchConfigurer configurer) {
       configurer.addPathPrefix(api.prefix(),
               HandlerTypePredicate.forAnnotation(RestController.class));
   }
   ```

   Then drop `/api` from the 11 `@RequestMapping`s (`"/api/buildings"`
   becomes `"/buildings"`). Spring Framework 7's own API versioning
   (`configureApiVersioning`) is for serving several versions side by side;
   the siblings serve exactly one, so the prefix is enough.
3. What the prefix does not reach, built from `ApiVersion` instead of a
   literal: `SecurityConfig`'s public paths and role rules, the login,
   callback and logout URIs (Spring Security filters, not controllers),
   `KeycloakClientConfig.CALLBACK_BASE_URI`, `WebConfig`'s interceptor
   patterns, `RequestStatsFilter`, `UserProvisioningFilter`.
4. The Keycloak client's redirect URI in `docker/keycloak/realm-bms.json`
   (`.../api/auth/callback/*` becomes `.../api/v1/auth/callback/*`), which
   `scripts/sync-realm.mjs` applies to a running realm on the next start.
5. Caddy (`/api/*`), nginx (`location /api/`) and `proxy.conf.json` (`/api`)
   match by prefix and need no change.
6. Tests: a `support/Api.java` with `path(String)`, and the 276 `"/api...`
   literals rewritten to it. Do it in one mechanical commit, then the code
   change in the next, so the review sees the semantics apart from the noise.

**Frontend**

7. `core/api.ts` gets HMS's `API` constant, fed by a build define
   (`BMS_API_VERSION`) through `angular.json`'s `define` option or a small
   `scripts/ng.mjs` as in HMS; the 23 `'/api` literals are built on it.
8. `frontend/Dockerfile` and both compose files pass `API_VERSION` as a build
   argument, the backend gets `BMS_API_VERSION` from the same variable.
9. Playwright: `e2e/support.ts` exports `API`; `metrics.spec.ts` and
   `invoice-signature.spec.ts` use it.

**Docs**: `BACKEND_ARCHITECTURE.md` 2 Versioning, a CONVENTIONS rule ("never
write a version in a URL"), `CLAUDE.md`'s Technical design bullet,
`DIAGRAMS.md`'s paths.

**Check**: `grep -rn '"/api/' backend/src frontend/src` finds only
`ApiVersion`'s default and the proxy configs; a full sign in, sign out and
registration walk works (the callback moved); building with
`API_VERSION=v2` serves `/api/v2/me` and the app still works end to end.

**Decisions**: whether the browser sign-in flow (`/auth/login`, `/callback`,
`/logout`) moves under the version too (recommended: yes, one prefix for
everything the backend answers), or stays at `/api/auth` as not part of the
data API. Swagger and actuator stay where they are.

### Phase 4 - One error envelope with stable codes

**Backend**

1. `common/exception/ApiException`: a status, a code and optional extras.
   The existing exceptions become thin subclasses or are replaced by it:
   `NotFoundException` (404), `AccessDeniedForResourceException` (403),
   `ValidationException` (422), `TooManyRequestsException` (429, with
   `Retry-After`), `IdentityProviderException` (502).
2. Codes: each of the 40 `error.*` keys in `messages.properties` becomes a
   lower-case snake code (`error.buildingNotFound` becomes
   `building_not_found`). Codes never change meaning once released.
3. `ApiExceptionHandler` renders `{"error": {"code", "message", ...extras}}`:
   the message in English, for developers; bean validation becomes
   `422 validation_error` with `fields` (`[{"field", "code"}]`, today it is
   `400` with `fieldErrors`); `NoResourceFoundException` becomes
   `404 not_found`; any other exception `500 internal_error`, logged with
   its stack trace and not echoed.
4. Spring Security's answers use the same envelope: a small
   `AuthenticationEntryPoint` writing `401 not_signed_in` (today an empty
   `HttpStatusEntryPoint`) and an `AccessDeniedHandler` writing
   `403 forbidden`.
5. The 40 `error.*` keys leave the three backend bundles; the bundles keep the
   invoice and other server-rendered text (PDFs, mail) they still need.
   `MessageBundleParityTest` still guards those.
6. Tests: an assertion helper `assertRefused(result, status, code)` in
   `support/`, and every integration test that checks a refusal switches to
   it. Add `ErrorEnvelopeTest`: each of the cases above, once.

**Frontend**

7. `core/api-error.ts` from HMS: `apiErrorCode`, `isInvalidField`,
   `apiErrorDetail`.
8. Every `response?.error?.detail ?? translate(...)` (tenants, announcements,
   invoices, buildings, and the rest: `grep -rn 'error?.detail' src/app`)
   becomes `translate('errors.' + apiErrorCode(failure))` with the screen's
   own fallback. Errors are stored as their key, so they re-translate when
   the language changes.
9. `errors.<code>` keys in `i18n/en.ts`, `fr.ts`, `de.ts`, moved from the
   backend bundles (the texts already exist in three languages).
10. A unit test that every code the backend can send has an `errors.*` key
    in each language: the backend writes its codes to a generated file in
    CI (or a hand list guarded by a backend test), the frontend test reads
    it.

**Docs**: `BACKEND_ARCHITECTURE.md` 4 Errors with HMS's table
(`Raised | Answer`), the rules in CONVENTIONS, `DIAGRAMS.md` section on "how
a failure becomes a status code".

**Check**: Playwright's registration, assistant and invoice specs still show
the translated messages in all three languages; a German user sees a German
"not found" for a building that is gone.

**Decisions**: keep `ProblemDetail`'s fields beside the envelope for a
release (no: there is no outside client yet, so no compatibility to keep);
which status a validation failure gets (recommended `422`, as the siblings).

### Phase 5 - The Angular client in the siblings' layout

Many small steps, each its own commit and each leaving the app unchanged to
the user. The suites and a browser walk after each.

1. **Styles to SCSS partials.** `git mv` `styles/tokens.css` to
   `_tokens.scss`, `themes.css` to one `_theme-<name>.scss` per theme,
   `base.css` to `_base.scss`, `components.css` to `_components.scss`; set
   `inlineStyleLanguage: scss` in `angular.json`. CSS is valid SCSS, so the
   output is the same; compare the built CSS before and after.
2. **`npm run lint:styles`**: HMS's `scripts/check-styles.mjs` (no colour,
   space or size outside the tokens) and `check-contrast.mjs` (WCAG AA for
   every theme), into CI's frontend job. Fix what it finds.
3. **`shared/` into `core/`.** HMS and A-Shop have no `shared/`. Move each
   file with `git mv` and fix the imports. Add the rule "core never imports
   from features" and a test that greps for it.
4. **One data module per domain.** Split `core/models.ts` (332 lines) and
   `core/api.ts` into `core/buildings.ts`, `core/apartments.ts`,
   `core/tenants.ts`, `core/invoices.ts`, `core/expenses.ts`,
   `core/reports.ts`, `core/assistants.ts`, `core/accounts.ts`,
   `core/announcements.ts`, `core/metrics.ts`, each holding its types and its
   HTTP client; `core/api.ts` keeps only `API`.
5. **One folder per page.** For each `features/<name>.ts`: create
   `features/<name>/`, move the inline template to `<name>.html` and the
   inline styles to `<name>.scss`, the class to `<name>.ts`, its spec beside
   it. One page per commit, largest first (`invoices`, `expenses`,
   `accounts`, `apartments`), so a regression points at one page. Update
   `app.routes.ts`'s `loadComponent` paths.
6. **Page tests.** HMS's `testing/page.ts` helpers, and one spec per page
   for its three list states (loading, failed, ready). Today no page has one.
7. **`public/preboot.js`**: today an inline script in `index.html` sets the
   theme before first paint; move it to HMS's external `preboot.js`, which
   also sets `<html lang>` from the stored language, so the CSP needs no
   allowance for an inline script.
8. **Playwright projects.** `playwright.config.ts` gets HMS's `desktop` and
   `mobile` (Pixel 5) projects selected by file name; rename the 12 specs to
   `*.desktop.spec.ts` and add `*.mobile.spec.ts` for the screens the 390 px
   walks cover by hand (dashboard, invoices, tenants). The suite keeps
   running against the whole stack, because sign-in needs Keycloak; that is
   HMS's `e2e:compose` mode, so add `"e2e:compose"` to `package.json` as the
   name `scripts/e2e.sh` calls.

**Docs**: CONVENTIONS' Frontend section, `DIAGRAMS.md` section 3.

**5b (optional, backend tidy-up)**: merge the `identity`/`user` overlap
(`AccountService`, `KeycloakAdminClient`, `AppUser`, `CurrentUserService`) into
one package, and split `config/` into `config/security`, `config/web`,
`config/keycloak`. Pure moves, no behaviour change; take it only if the
architecture document reads awkwardly without it.

### Phase 6 - Operations

HMS's scripts, adapted to a stack that also has Keycloak and its database.

1. **`scripts/prod.sh`** runs any compose command on
   `docker-compose.prod.yml` with `.env.prod` (`HMS_ENV_FILE` becomes
   `BMS_ENV_FILE`); `git mv .env.production.example .env.prod.example`;
   `start-prod.sh`, `stop-prod.sh`, `logs-prod.sh` become
   `prod.sh up -d --wait`, `prod.sh down`, `prod.sh logs -f`.
2. **Releases.** `scripts/release-mac.sh` and `release-windows.ps1`: refuse a
   dirty tree, a version with no `RELEASE_NOTES.md` section, an existing tag;
   build backend and frontend for amd64 and arm64; push both only once both
   built. The production compose pulls `${BMS_IMAGE_REPOSITORY}:${BMS_VERSION}-backend`
   and `-frontend` instead of building on the server. The backend applies
   Flyway on start, so a release needs no migration step.
3. **Backups.** `scripts/backup.sh`: both databases (application and
   Keycloak), encrypted with `age`, copied off the server with `rclone`,
   written as `.partial` and renamed when whole, pruned by days; a plain dump
   never leaves the server. `scripts/backup-age.sh` for cron: fails when the
   newest backup is too old or unencrypted. `scripts/env.sh` exports only
   `BMS_*` from `.env.prod`. The compose `backup` service either stays as the
   scheduler calling the same logic, or goes in favour of host cron as in
   HMS (decision).
4. **`scripts/restore-drill.sh`**: restore the newest backup into throwaway
   containers, check both databases load, hold rows, and that the
   application database's `flyway_schema_history` matches the image's
   newest migration; print a log line for `RESTORE.md`. Run it once and log
   it.
5. **Only Caddy names the client.** HMS pins the proxy's address on a fixed
   compose subnet, the backend believes forwarded headers from that address
   only, and `scripts/check-proxy-pins.sh` checks in CI that compose and the
   setting agree. BMS sets `SERVER_FORWARD_HEADERS_STRATEGY=framework` and
   relies on the backend publishing no port in production; pin the address
   and add the check, so a second network path can never forge a client.
6. **Harden the production containers** as HMS does: `cap_drop: [ALL]`, each
   capability added back only when its removal is proven to break the
   service, `security_opt: [no-new-privileges:true]`, and every secret
   `${VAR:?}` (already so).
7. Keep what BMS has and the siblings lack: `logs*.sh` (A-Shop has them),
   `e2e.sh`, `install-hooks.*` (A-Shop's `enable-git-hooks.*`; rename to
   match), `sync-realm.mjs`.

**Docs**: `GO_LIVE.md` items marked proven, `RESTORE.md`'s first log entry,
`RELEASE_NOTES.md`, `DIAGRAMS.md` 1.

**Decisions**: the image registry; the off-site target; host cron or the
compose service for backups.

### Phase 7 - Tests that keep the docs honest

1. **`DiagramsTest`** (integration test, Testcontainers): reads
   `docs/DIAGRAMS.md`, takes the `erDiagram` blocks, and compares their
   tables and `PARENT ||--o{ CHILD : column` relations with Postgres's own
   `information_schema` after Flyway ran (13 tables today). A second test
   checks that every package under `com.bms` is named in the backend
   section's index. Bite-check: draw a table that does not exist, watch it
   fail.
2. **`PublicRoutesTest`**: walks `RequestMappingHandlerMapping`'s handler
   methods, calls each without a session, and fails on any answer other
   than 401 unless the route is in a `PUBLIC` list kept beside
   `SecurityConfig`'s public paths. Bite-check: permit one route in
   `SecurityConfig`, watch it fail.
3. CONVENTIONS' Process gets "a change to a table, a package or a flow
   updates `DIAGRAMS.md` in the same pull request".

### Phase 8 - The Flutter phone app

A product of its own, planned in `PLAN.md` and not part of the refactoring
proper. What the earlier phases make ready for it: the versioned API (phase 3),
codes to switch on (phase 4), and bearer tokens, which the backend already
accepts. Following HMS: `flutter_mobile_app/`, no state library, its dictionaries
generated from the Angular ones (`tool/generate_dictionaries.mjs`, with a CI
diff check), a `mobile` job in `ci.yml`, `docs/MOBILE_APP_ARCHITECTURE.md`, and
a fourth part of `DIAGRAMS.md`. What is new compared with the siblings: Keycloak
sign-in from a phone (the authorization code flow with PKCE through the system
browser, a public client in the realm), where the siblings post a password to
their own API. Decide that in the phase's first ticket.

## 6. Risks, and how each is contained

| Risk | Containment |
|---|---|
| The status rewrite loses history | The old file stays in git; step 1.3's check compares every `BM-nn` old against new; the pull request shows the full diff. |
| The prefix breaks sign-in (the callback moved) | Realm and backend change in one commit; `sync-realm.mjs` updates a running realm; the Playwright registration and sign-in specs run against the whole stack. |
| A path missed by the prefix | Step 3's grep, and `PublicRoutesTest` (phase 7) can run before phase 3 to catch a route answering where it should not. |
| Error messages lost in a language | Step 4.10's test; the texts are moved, not rewritten. |
| Page moves regress the UI | One page per commit, a browser walk at 1440 and 390, light and dark, each theme, each language. |
| Releases change how production updates | `GO_LIVE.md`'s "Every release" is walked on the real server once before the old build-on-server path is removed. |

## 7. Suggested tickets

| Ticket | Title | Depends on |
|---|---|---|
| BM-33 | The documentation format of A-Shop and HMS | - |
| BM-34 | Branches, commits, `ci.yml`, Dependabot, pinned images | BM-33 |
| BM-35 | The API versioned by URL | BM-34 |
| BM-36 | One error envelope with stable codes | BM-35 |
| BM-37 | The Angular client in the siblings' layout | BM-34 |
| BM-38 | Releases, backups off site, the restore drill | BM-34 |
| BM-39 | Diagrams and public routes kept honest by tests | BM-33 |
| BM-40 | The phone app (epic) | BM-35, BM-36 |

## 8. Review findings, not yet applied

This document was reviewed before its pull request, against the BMS code and
against both siblings. The findings below are recorded here instead of being
corrected in the text above (BM-32 decision): **where a finding contradicts a
step above, the finding wins**, and the ticket that takes up the phase applies
it. Each finding gives what the text says, the evidence, and the correction.

### Errors in the text

1. **Phase 3 misses ten method-level paths.** The text counts 11
   `@RequestMapping`s, all class-level. `ApartmentController` and
   `TenantController` also write the whole path on each method
   (`apartment/ApartmentController.java:29,34,39,45,50`,
   `tenant/TenantController.java:29,34,39,45,50`, e.g.
   `@GetMapping("/api/apartments")`). With only the class-level mappings
   edited they would answer at `/api/v1/api/apartments`. Correction: 11
   class-level mappings plus 10 method-level ones; strip `/api` from all 21.
2. **The frontend has about 49 API URLs, not 23, and the Phase 3 check would
   miss them.** The 23 are the single-quoted literals; the rest of
   `core/api.ts` builds URLs in backtick templates
   (`` `/api/buildings/${id}` ``), and `core/auth.ts:37,44` builds the login
   and logout URLs. The check `grep -rn '"/api/' backend/src frontend/src`
   matches double quotes only, so it would report the frontend clean.
   Correction: grep for `/api` with no quote; `auth.ts` builds its login and
   logout URLs on `API` too, since `addPathPrefix` does not reach them.
3. **`MetricsQueries` names a route the prefix changes.**
   `metrics/MetricsQueries.java:142` counts signed PDF downloads by
   `route = '/api/invoices/{id}/pdf'`; `RequestStatsFilter` stores the
   controller's declared pattern, which becomes `/api/v1/invoices/{id}/pdf`.
   The metric would read zero, and rows already stored keep the old route.
   Correction: add `MetricsQueries` (and `MetricsIntegrationTest`'s literals)
   to Phase 3 step 3, and either match the route without its prefix or
   rewrite the stored rows in a Flyway migration.
4. **Two filters listed in Phase 3 step 3 need no change.**
   `RequestStatsFilter.java:63` and `UserProvisioningFilter.java:38` test
   `startsWith("/api/")`, which still matches `/api/v1/`. `WebConfig` does
   break (its `excludePathPatterns("/api/me", "/api/auth/password")` stop
   matching) and is already listed. Correction: drop the two filters from
   the list.
5. **The `addPathPrefix` snippet would move Swagger too.**
   `HandlerTypePredicate.forAnnotation(RestController.class)` matches every
   `@RestController` on the classpath, springdoc's API-docs controller
   included, which contradicts "Swagger and actuator stay where they are".
   (Actuator has its own handler mapping and is unaffected; springdoc's
   annotation was not checked in its jar.) Correction:
   `HandlerTypePredicate.forBasePackage("com.bms")` combined with the
   annotation predicate, and a check that `/swagger-ui.html` and
   `/v3/api-docs` still answer.
6. **Phase 4's catch-all would turn Spring's own 4xx answers into 500s.**
   "Any other exception `500 internal_error`" as a plain
   `@ExceptionHandler(Exception.class)` would also catch
   `HttpRequestMethodNotSupportedException` (405),
   `HttpMessageNotReadableException`, `MissingServletRequestParameterException`
   and `MethodArgumentTypeMismatchException` (400), which keep their status
   today. Correction: extend `ResponseEntityExceptionHandler` and override
   `handleExceptionInternal` to write the envelope with a code per status;
   only what is left becomes `500 internal_error`.
7. **The validation `fields` shape is not HMS's.** The text gives
   `fields: [{"field", "code"}]`. HMS sends pydantic's report without
   `input` and `ctx`: `[{"loc": [...], "msg", "type"}]`, `loc` ending in the
   field name (`hotel-management-systems/backend/app/errors.py:60-73`), and
   the `core/api-error.ts` that Phase 4 step 7 copies reads
   `fields[0].loc` (`frontend/src/app/core/api-error.ts:27-31`). Correction:
   send `{"loc": ["body", "<field>"], "msg", "type"}` so the copied client
   works unchanged, or say that `isInvalidField` is rewritten.
8. **HMS has a README.** The text says "A-Shop keeps one; HMS has none" and
   lists "whether README stays" as a decision. `hotel-management-systems/README.md`
   exists, with Run it, Develop, Test, Release, Production and Docs.
   Correction: both siblings keep a README; take HMS's section list as the
   target and drop the decision.
9. **HMS pages have no stylesheet of their own.** Section 2 and Phase 5
   step 5 give each page a `<name>.scss`. That is A-Shop's layout
   (`my-a-shop/frontend/src/app/features/dashboard/dashboard.scss`). HMS
   has no `.scss` under `features/` and no `styleUrl` or `styles:` in any
   component; a page is `features/<name>/<name>-page.ts`, `.html`,
   `.spec.ts` (`features/desk/desk-page.*`), and its styles are global
   classes in `_components.scss` on tokens. Correction, since HMS wins:
   move each page's inline styles into `_components.scss` (or a partial per
   area, as `home.css` and `metrics.css` are today) and name the files
   `<name>-page.*`.
10. **HMS has three Playwright projects, not two.**
    `hotel-management-systems/frontend/playwright.config.ts:36-50` defines
    `desktop`, `mobile` (Pixel 5) and `tablet` (`*.tablet.spec.ts`).
    Correction: name the `tablet` project and say BMS leaves it out (no
    screen is used on a desk tablet).

### Omissions

11. **The siblings' list contract is missing.** Both make every list a page:
    `{items, total, limit, offset}`, `limit` 50 by default and 200 at most,
    `sort=name,-created_at` from an allow-list with a primary-key tiebreak,
    `400 invalid_sort` otherwise
    (`hotel-management-systems/docs/BACKEND_ARCHITECTURE.md:220-239`,
    `docs/CONVENTIONS.md:47-48`, client side `core/pager.ts`). BMS pages
    expenses and invoices only, as Spring `Page`s of 50, and the others
    return every row. Correction: a row in section 3's table and a phase
    step (or a decision) that brings every list to the contract, with the
    pager changed to read it.

### Consistency

12. **Order and dependencies disagree.**
    - Section 7 lets BM-37 (phase 5) start after BM-34, but phase 5 step 4
      keeps `API` in `core/api.ts`, which phase 3 creates, and phase 4
      edits the same screens phase 5 moves. BM-37 depends on BM-36.
    - Section 0 puts phases 6 and 7 after 3 and 4; the table lets them
      start after BM-34 and BM-33, and section 6 suggests running
      `PublicRoutesTest` before phase 3. The table is the intent: section
      0 should read "5 after 4; 6 after 2; 7 after 1".
    - Phase 3 steps 3 and 4 and its check ("the callback moved") assume the
      sign-in flow moves under `/api/v1`, which its Decisions line leaves
      open. Steps 3 and 4 apply only if that decision is taken.
    - Phase 2 step 2's Docker job curls the health URLs right after the
      start script, which only waits for health from step 5, and the
      frontend's `/health` only exists from step 5. Step 5 comes first.
    - Phase 6 step 1 renames `.env.production.example`, which phase 2's CI
      step resolves the production compose against. The rename also updates
      `ci.yml`, `GO_LIVE.md`, the README and the scripts that name it.
    - Section 3's Scripts row gives phase 6 for the missing `--wait`, which
      phase 2 step 5 adds: "2, 6".
    - Section 6 says "Step 3's grep" (it is Phase 3's Check) and
      "step 4.10" (Phase 4 step 10).
13. **The BM-32 row in `IMPLEMENTATION_STATUS.md` is out of place.** The
    "Built and working end to end" table holds only "Done" rows; the row
    added for BM-32 reads "Refactoring plan | Planned" and repeats the
    "Not built yet" entry. Correction: "Refactoring study | Done |
    `docs/REFACTORING.md` (BM-32): the plan; no code changed", the planned
    work staying under "Not built yet".

### Smaller points

14. - Phase 7's `DiagramsTest` compares with `information_schema`, which
      also holds `flyway_schema_history`: exclude it. "The backend
      section's index" means `DIAGRAMS.md` section 2; say so.
    - Phase 5 step 1 places `tokens`, `themes`, `base` and `components`
      but not `home.css`, `metrics.css` and `shell.css`, which become
      `_home.scss`, `_metrics.scss` and `_shell.scss`.
    - Phase 5 step 7: the inline theme script is allowed by its hash in
      the nginx CSP (`frontend/nginx.conf.template:42`, the script at
      `frontend/src/index.html:11`); moving it to `preboot.js` removes
      that hash, and `frontend/e2e/csp.spec.ts` must still pass.
    - Sizes in sections 2 and 3: `IMPLEMENTATION_STATUS.md` is 980 lines
      after BM-32 (947 before), `CLAUDE.md` 61.

## Appendix: how the claims were verified

Run from the BMS root unless noted; `H` is `../hotel-management-systems`, `A`
is `../my-a-shop`.

- Sibling layouts and doc sizes: `ls -a`, `ls docs`, `wc -l docs/*.md`,
  `grep -n '^##' docs/<file>` in each repository.
- HMS's target format: `sed -n 1,60p $H/docs/{CONVENTIONS,BACKEND_ARCHITECTURE,IMPLEMENTATION_STATUS}.md`,
  `$H/CLAUDE.md`, `$H/docs/RELEASE_NOTES.md`, `$H/backend/tests/test_diagrams.py`,
  `$H/frontend/src/app/core/{api,api-error}.ts`, `ls $H/scripts`,
  `grep -n 'name:' $H/.github/workflows/ci.yml`.
- BMS routes: `grep -rhoE '@RequestMapping\("[^"]*"' backend/src/main/java` (11).
- BMS `/api` literals: `grep -rln '"/api' backend/src/main/java`;
  `grep -rn "'/api" frontend/src/app | grep -v spec` (23);
  test literals counted with `grep -rhoc '"/api' backend/src/test/java` (276).
- The error path: `backend/src/main/java/com/bms/common/exception/ApiExceptionHandler.java`;
  `grep -c '^error\.' backend/src/main/resources/messages.properties` (40);
  `grep -rn 'error?.detail' frontend/src/app`.
- The status file: `grep -n '^## ' docs/IMPLEMENTATION_STATUS.md`; decisions
  counted with an `awk` over the "Deliberate decisions" section (75).
- Tables: `grep -hoiE 'create table [a-z_]+' backend/src/main/resources/db/migration/*.sql` (13).
- Branch and commit naming: `git branch -a`, `git log --format=%s -40`; HMS's
  from its reflog.
- Images: `grep -n 'image:' docker-compose*.yml`.
- `addPathPrefix` and Spring's API versioning: the Spring Framework reference,
  "Path Matching" and "API Version" (MVC config).
