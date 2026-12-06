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
