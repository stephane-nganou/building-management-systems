# BMS - Hausbuch

Manage apartment buildings: apartments, tenants, running costs, rent and cold
water invoices as signed PDFs, and a profit and loss statement for the tax
declaration. Owners delegate fine grained access to assistants. In English,
French or German. Backend in `backend/` (Spring Boot 4.1, Java 25, Maven,
Flyway), frontend in `frontend/` (Angular 22), identity by Keycloak 26.8,
Postgres 18, Docker compose for development and production.

## Run it

Needs Docker. Use the script for your OS:

    scripts/start-mac.sh      scripts/stop-mac.sh
    scripts/start-linux.sh    scripts/stop-linux.sh
    scripts/start-windows.ps1 scripts/stop-windows.ps1

Pass `--wipe` (`-Wipe` on Windows) to the stop script to drop the database
volume too.

| Service | URL |
|---|---|
| Frontend | http://localhost:4200 |
| Backend | http://localhost:8080, API docs at `/swagger-ui.html` |
| Keycloak | http://localhost:8081 (admin / admin) |
| Mailpit (every email sent) | http://localhost:8025 |
| Logs viewer, when on | http://localhost:9999 |

Demo sign in: `owner` / `owner-demo-pass`, `assistant` / `assistant-demo-pass`,
or `admin` / `admin-demo-pass` for the service's administrator (users of the
`bms` realm, from `docker/keycloak/users-demo.json`, development only). New
landlords sign up at http://localhost:4200/register and confirm their address
through a link that lands in Mailpit.

The start script returns once every service is healthy, about a minute on the
first start, and fails if one is not. The `keycloak-sync` service
applies `docker/keycloak/realm-bms.json` to the realm on every start, before
the backend comes up; `node scripts/sync-realm.mjs` does it to a running stack
(with `KEYCLOAK_USERS_FILE=docker/keycloak/users-demo.json` to seed the demo
users too).

Logs: `scripts/logs.sh [service]` follows them (`logs-windows.ps1` on
Windows), `--save` writes them to `logs/`, `--viewer` starts the web viewer.

## Develop

    cd backend && BMS_KEYCLOAK_ALLOW_DEFAULT_SECRET=true BMS_SIGNING_ALLOW_SELF_SIGNED=true mvn spring-boot:run
    cd frontend && npm install && npm start      # app on 4200, /api proxied to 8080

The two flags let a development machine start with the committed client secret
and a self-signed invoice signing certificate; production refuses both.

A schema change is a new Flyway migration in
`backend/src/main/resources/db/migration/`, forward only
(`docs/CONVENTIONS.md`, Backend). A new word goes into
`frontend/src/app/i18n/en.ts` (and French, German); a new refusal into
`ErrorCode`, `i18n/error-codes.json` and `errors.<code>` in the three
dictionaries (`docs/BACKEND_ARCHITECTURE.md`, section 4).

## Test

    cd backend && mvn test           # Postgres through Testcontainers: Docker must run
    cd frontend && npm test          # unit tests
    scripts/e2e.sh                   # Playwright against the whole stack (e2e.ps1 on Windows)

The end to end script brings the stack up on its own compose project, runs the
suite and tears it down; stop the development stack first, as both use the same
ports. It runs before every push through a hook (install it once with
`scripts/enable-git-hooks.sh` or `.ps1`), and again on every pull request in
GitHub Actions, the gate that always holds.

## Release

Write each change under `## Unreleased` in `docs/RELEASE_NOTES.md`. A release
renames it `## vX.Y.Z - date`, then, on a clean `main`, builds and pushes the
backend and frontend images for amd64 and arm64 to Docker Hub:

    scripts/release-mac.sh v1.1.0    # release-windows.ps1 on Windows

The server pulls them; "Every release" in `docs/GO_LIVE.md` deploys one.

## Production

`docker-compose.prod.yml` serves everything on one domain behind Caddy (HTTPS
from Let's Encrypt), with no demo accounts, from the
settings in `.env.prod` (copy `.env.prod.example`), always through
`scripts/prod.sh`, which runs any compose command on it:

    scripts/prod.sh pull && scripts/prod.sh up -d --wait
    scripts/prod.sh logs -f backend
    scripts/prod.sh --profile logs down

Backups are `scripts/backup.sh` from host cron: both databases, encrypted
with `age`, copied off the server with `rclone`; `scripts/restore-drill.sh`
proves the newest one loads. What to check before the first owner and on
every release is in `docs/GO_LIVE.md`; backups and the restore in
`docs/RESTORE.md`; the pilot plan in `docs/GO-LIVE-PART-1.md`.

## Docs

`docs/CONVENTIONS.md` (rules), `docs/BACKEND_ARCHITECTURE.md` (how the backend
is put together, identity and access included), `docs/DIAGRAMS.md` (the system
in Mermaid), `docs/IMPLEMENTATION_STATUS.md` (one section per ticket),
`docs/PLAN.md` (backlog), `docs/RELEASE_NOTES.md`, `docs/GO_LIVE.md` and
`docs/RESTORE.md` (operations), `docs/ADVERSARY_REVIEW.md` (an attacker's
review, BM-18), `docs/REFACTORING.md` (the way to A-Shop's and HMS's
architecture, BM-32).
