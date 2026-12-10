# BMS - Hausbuch

The plan: what the product is for, who uses it, what it shares with its
siblings, and the backlog still to build, mirrored into the Jira project
**BM**. What is built is `IMPLEMENTATION_STATUS.md`, one section per ticket.

## 1. Vision

A multi-tenant SaaS for private landlords who own one or more apartment
buildings: their apartments and tenants, the running costs and why they were
spent, rent and cold water invoices as signed PDFs, and a profit and loss
statement per building and overall for the tax declaration. An owner can hand
parts of the work to assistants, permission by permission. It speaks English,
French and German, and keeps each building's books in its own currency, so a
landlord with a building in Berlin and one in Douala sees both.

Sold as a subscription with a free first month, managed by the service's
administrator; first offered as a free pilot in Germany (`GO-LIVE-PART-1.md`).

## 2. Research - the processes a landlord runs

- **Set up**: a building, its apartments (label, floor, size, rooms, rent and
  utilities advance), and a tenant per let apartment (lease dates, deposit).
- **Every month**: a rent invoice per tenant, a cold water invoice when the
  meter is read; mark them sent and paid; record what the building cost and why.
- **Every year**: the profit and loss per building for the tax declaration,
  from issued invoices and recorded expenses; records kept, never deleted
  (BM-20).
- **Help**: an assistant (a family member, a caretaker, a bookkeeper) given
  read or write access to exactly the areas they handle.
- **When a tenant leaves**: the tenant marked inactive, the deposit settled, the
  apartment vacant.

## 3. Architecture - what BMS shares with A-Shop and HMS

BMS takes its documentation format, its process and, phase by phase, its
mechanics from its siblings A-Shop and HMS (`REFACTORING.md`, BM-32): a lean
`CLAUDE.md` importing `CONVENTIONS.md`, one status section per ticket, an API
versioned by URL, one error envelope with stable codes, one `ci.yml`, gated
release and restore scripts, diagrams kept honest by a test.

Where it differs, and stays different:

- **Java, not Python.** Spring Boot 4.1, Java 25, Maven, Flyway, JUnit and
  Testcontainers; the siblings' rules are translated (`REFACTORING.md`,
  section 4).
- **Keycloak, not the siblings' own sessions.** The backend is Keycloak's
  client; the browser holds a session cookie and the phone holds a bearer
  token (`BACKEND_ARCHITECTURE.md`, section 3).
- **Postgres only**, in tests too: no SQLite dialect beside Flyway's scripts.

## 4. Roles

| Role | Can |
|---|---|
| Owner (`owner` realm role) | Everything on their own buildings, assistants, reports; read only outside a subscription period |
| Assistant (`assistant`) | What each owner they work for granted, among 11 permissions (read or write per area, reports) |
| Administrator (`admin`) | Accounts (sign owners up, periods, suspension), Metrics, Announcements; no owner data |

## 5. Backlog

Epics `E1`..`E6`. Every story ends the siblings' way (`CONVENTIONS.md`,
Process). Decisions with more than one defensible answer go to the user first.

### E1 - The refactoring to the siblings' architecture (`REFACTORING.md`)

- **E1.1 The documentation format** - BM-33, done.
- **E1.2 Branches, commits, `ci.yml`, Dependabot, pinned images** - BM-34, done.
- **E1.3 The API versioned by URL** (`/api/v1`) - BM-35, done.
- **E1.4 One error envelope with stable codes** - BM-36, done.
- **E1.5 The Angular client in HMS's layout** - BM-37, done.
- **E1.6 Releases, off-site backups, the restore drill** - BM-38, done.
- **E1.7 Diagrams and public routes kept honest by tests** - BM-39, done.
- **E1.8 The Flutter phone app** - BM-40, done: the app's first slice, E6.1.
  The rest of the app is epic E6.

### E2 - Before the pilot (`GO-LIVE-PART-1.md`)

- **E2.1 Legal pages**: an Impressum and a privacy policy, and a feedback link
  in the app.
- **E2.2 Real contact details** on the landing page: `CONTACTS` in
  `frontend/src/app/features/home/home-content.ts` holds placeholders. Done
  in BM-49: the `BMS_CONTACT_*` settings of the frontend container.
- **E2.3 Delete an account, or export its data**, from the app. Until then it is
  done by hand on request.
- **E2.4 Subscription reminder and a manage subscription panel** - BM-15: today
  nobody is told before a period runs out.

### E3 - Billing

- **E3.1 Payment**: an administrator records periods by hand; nothing charges an
  owner or renews a subscription on its own.

### E4 - The product, deeper

- **E4.1 Email invoices to tenants**; today they are downloaded as PDF.
- **E4.2 Cold water meter readings**; a cold water invoice takes its lines
  directly.
- **E4.3 Attachments or receipts on expenses.**
- **E4.4 Every list a page** in the siblings' contract (`BACKEND_ARCHITECTURE.md`,
  section 5) - BM-41, done.
- **E4.5 A trusted timestamp** on the invoice signature (PAdES B-T) and long term
  validation data; both need an outside timestamp authority. Without them a
  signature is only as good as its certificate's validity on the day it is
  checked - BM-55, done.
- **E4.6 More languages.** Adding one is listed in BM-29's section.

### E5 - Hardening and operations

- **E5.1 Several backend replicas** - BM-10: the session, the registration rate
  limit and the request counts live in one backend's memory (Spring Session on
  Postgres or Redis first).
- **E5.2 Protection against XSS** - BM-9: a strict CSP (BM-24) and no token in
  the page (BM-8) are in place; what remains is to be decided with the ticket.
- **E5.3 Sender constrained tokens** (DPoP) for the clients that carry one, the
  phone app first; the browser carries none.
- **E5.4 Tests**: component tests for individual screens, and end to end
  coverage of the invoice screens and the profit and loss report
  (`invoice-signature.spec.ts` drives the invoice API only).
- **E5.5 Alerting** on a failed backup, a certificate not renewed, a service
  restarting (`backup-age.sh` exists since BM-38; its cron line needs an
  alert).

### E6 - The phone app (`MOBILE_APP_ARCHITECTURE.md`)

For an owner, and an assistant within their grants; an administrator works in
the web. Each story reads the API the web reads, with the words of the web's
dictionaries, and ends with a walk on an emulator.

- **E6.1 Sign in, and the buildings** - BM-40, done: Keycloak's page through
  the system browser (PKCE, the public client `bms-mobile`, an offline token),
  the buildings by name, sign-out, three languages, the `mobile` CI job.
- **E6.2 A building's apartments** - BM-60, done: a building opens its
  apartments, read only, each with its rooms, rent in the building's
  currency, status and active tenant; `GET /tenants?buildingId=` added.
- **E6.3 Record an expense** for a building or an apartment, with a photo of
  the receipt once E4.3 stores one.
- **E6.4 Invoices**: the list, an invoice's PDF opened on the phone, and
  marking one paid.
- **E6.5 Profit and loss** per building over a period, the web report's
  figures.
- **E6.6 An emulator end to end test** - BM-68, done: `tool/e2e.mjs` starts
  the `bms-e2e` stack, signs the demo users in with the phone's PKCE flow and
  runs `integration_test/` on the emulator signed in. The browser step stays
  a walk by hand.
- **E6.7 The themes and dark mode**, Classic's light tokens being the only
  ones today.
- **E6.8 Releases to the stores**: signing, the iOS build and its redirect
  scheme, store listings, and `API_ORIGIN` and `KEYCLOAK_ISSUER` for
  production.
- **E6.9 Every phone list past 200** - BM-66, done: the buildings, a
  building's apartments and its tenants, past ones included, are each read
  whole through the pages, up front, as the web's `readAll`.

## 6. Decisions open (put to the user when the ticket is picked up)

| Ticket | Decision | Recommendation |
|---|---|---|
| BM-34 | Branch and commit naming moved to `BM-nn-slug` and `BM-nn Summary` | HMS's, as `REFACTORING.md` phase 2 |
| BM-35 | Whether the sign in flow moves under `/api/v1` | `REFACTORING.md` section 8, finding 12 |
| BM-36 | The validation `fields` shape | Decided: HMS's (`loc`, `msg`, `type`), so the copied client works (finding 7) |
| BM-40 | The phone's sign-in, its realm client, its first screens | Decided (2026-12-08): PKCE through the system browser with `flutter_appauth`, a public client `bms-mobile` whose tokens name `bms-backend`, which the API now requires; an offline token; sign-in and the buildings, for owners and assistants |
| E3.1 | Payment provider | Stripe, as HMS |
| E4.4 | When every list becomes a page | Decided: its own ticket, BM-41, after BM-36 (2026-12-07), to keep BM-36 reviewable |
| BM-9 | What XSS protection remains beyond the CSP | Ask the reporter what was meant |

## 7. Jira mapping

Project **BM**. Done (merged): BM-1, BM-3 to BM-6, BM-8, BM-11 to BM-14, BM-16
to BM-26, BM-28 to BM-33, each a section of `IMPLEMENTATION_STATUS.md`. BM-2
and BM-27 do not exist.

| Plan id | Jira | State |
|---|---|---|
| E1.1 .. E1.8 | BM-33 .. BM-40 | done; BM-40 is also E6.1 |
| E6.2 | BM-60 | done |
| E2.4 | BM-15 | open, nothing merged |
| E5.1 | BM-10 | open |
| E5.2 | BM-9 | open |
| - | BM-7 "Keycloak importing realm" | open in Jira; the realm sync of BM-11 does it |
| E2.1 .. E2.3, E3, E4, E5.3 .. E5.5, E6.3 .. E6.9 | not yet in Jira | - |
