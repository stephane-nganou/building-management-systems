# BMS - Hausbuch

## Overview

An apartment management SaaS. An owner signs up, creates one or more buildings
and manages each independently: apartments (label, rent, rooms such as kitchen
and toilets), the tenant renting each, and the expenses of a building or an
apartment with their reasons. They issue professional rent and cold water
invoices as PDF, and read their income and expenses per building and overall
over a period, as the profit and loss statement for their tax declaration. An
owner assigns assistants and grants each fine grained access. An administrator
runs the service.

## Development process

When instructed to build a feature:
1. Use your Atlassian tools to read the feature instructions from Jira.
2. Develop the feature - do not skip from the feature-dev 7 step process.
3. Thoroughly test the feature with unit tests and integration tests and fix any issues.
4. Submit a PR using your GitHub tools.

## Technical design

- **Backend** `backend/` - Spring Boot 4.1, Java 25, Maven. Flyway owns the
  schema; tests run on Postgres through Testcontainers.
- **Frontend** `frontend/` - Angular, standalone, zoneless, signals; themes
  as design tokens (`_tokens.scss`, `_theme-<name>.scss`); English, French, German.
- **Identity** - Keycloak behind the backend: a session cookie for the
  browser, a bearer token for a phone.
- **Docker** - compose for development and production, Caddy and nginx,
  start/stop scripts per OS in `scripts/`.
- **API versioning** - `/api/{version}`, `v1` by default: one `API_VERSION` for
  the backend (`config/ApiVersion`), the Angular build (`core/api.ts::API`) and
  the realm. No URL names a version.
- **Docs**: `docs/CONVENTIONS.md`, `docs/BACKEND_ARCHITECTURE.md`,
  `docs/IMPLEMENTATION_STATUS.md` (one `### BM-nn` section per ticket),
  `docs/PLAN.md`, `docs/DIAGRAMS.md` (the system in Mermaid, kept with the
  code), `docs/RELEASE_NOTES.md`, `docs/GO_LIVE.md`, `docs/RESTORE.md`.
- **Process**: the development process above - read the ticket, feature-dev
  7 steps, tests (backend, frontend unit, Playwright), PR.

## Conventions and history

@docs/CONVENTIONS.md

`docs/IMPLEMENTATION_STATUS.md` is the per-ticket history: one `### BM-nn`
section per Jira ticket, each recording what was decided and why, what was
verified, and what bit. **Never read it whole.** When a ticket touches an
area, grep it for the ticket ids, routes or files involved and read only those
sections. Its "Standing notes" at the top hold the verification conventions.
When a ticket is done, append its section there and update
`docs/CONVENTIONS.md` only if it changed a rule.
