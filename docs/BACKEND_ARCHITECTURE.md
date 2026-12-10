# Backend architecture

The long form behind `CONVENTIONS.md`'s Backend section: how the backend is put
together and why. Each section names the ticket that decided it; the
measurements and the alternatives are in `IMPLEMENTATION_STATUS.md` under that
id. The numbering is HMS's, written for Java: Spring Boot 4.1, Java 25, Maven,
Flyway, Keycloak. Where the siblings do it differently and BMS will follow,
the section says which phase of `REFACTORING.md` brings it.

## 1. Layout

One package per feature; a controller holds the HTTP, a service the rules, a
repository the queries. Java paths below are under
`backend/src/main/java/com/bms/`.

    backend/
      pom.xml                     Spring Boot 4.1, Java 25
      src/main/resources/
        application.yml           settings as ${BMS_*:default}; the datasource's SPRING_DATASOURCE_*
        db/migration/             Flyway, V1 to V11, forward only (BM-1)
        messages*.properties      the API's words in en, fr, de, es (BM-4, BM-29, BM-56)
        templates/, fonts/        the invoice PDF's Thymeleaf template and Mona Sans (BM-1, BM-13)
      src/main/java/com/bms/
        BuildingManagementApplication.java   the root, scheduling on
        common/                   BaseEntity, CurrencyCode (BM-5); exception/ the
                                  refusals and ApiExceptionHandler; i18n/ Messages (BM-4)
        config/                   security, the Keycloak client registration, locale,
                                  the sign in return path, OpenAPI, interceptors (BM-8)
        identity/                 registration, accounts in Keycloak, passwords,
                                  the registration rate limit (BM-3, BM-21, BM-24)
        user/                     AppUser, CurrentUserService, /me, roles,
                                  the provisioning filter, the suspension and
                                  password interceptors (BM-1, BM-8, BM-14, BM-24)
        access/                   AccessControl, the 11 permissions, assistants (BM-1, BM-19, BM-23)
        subscription/             dated periods, standing, trials (BM-14)
        admin/                    the administrator's Accounts (BM-14)
        building/                 buildings and their address (BM-1)
        apartment/                apartments and their room layout (BM-1)
        tenant/                   tenants and leases (BM-1)
        expense/                  expenses (BM-1)
        invoice/                  invoices, lines, numbers, status, the PDF (BM-1, BM-22)
        signing/                  the PAdES signature on an issued invoice (BM-26),
                                  its timestamp and validation data (BM-55)
        report/                   dashboard and profit and loss (BM-1)
        metrics/                  activity, request counts, the Metrics screen (BM-31)
        announcement/             the administrator's announcements (BM-30)

`identity/` and `user/` overlap (both touch accounts) and `config/` holds 15
classes of different kinds; phase 5b of `REFACTORING.md` may tidy both.

## 2. Versioning

The API is served at `/api/{version}`, `v1` by default (BM-35). The version is
a setting on every side, written down once on each: `bms.api.version`
(`BMS_API_VERSION`) read by `config/ApiVersion`, the frontend's `API` in
`core/api.ts` (the `API_VERSION` build variable, through `scripts/ng.mjs`), and
the realm's redirect URI (`API_VERSION`, applied by `keycloak-sync`). Compose
passes one `API_VERSION` to all three.

`WebConfig.configurePathMatch` prefixes the application's own controllers
(`com.bms` and `@RestController`), so a mapping names only its route:
`@RequestMapping("/buildings")`. springdoc's controllers are not ours and stay
at `/v3/api-docs` and `/swagger-ui.html`; actuator has its own handler mapping.
What is not a controller builds its paths from `ApiVersion`: the sign in,
callback and sign out URIs, the role rules and public paths in
`SecurityConfig`, the interceptors' patterns in `WebConfig`. The proxies
(nginx, Caddy, `proxy.conf.json`) match `/api` and need nothing.

One version is served at a time; Spring Framework 7's `configureApiVersioning`
is for serving several side by side, which nothing needs yet. Routes in this
document are written after the prefix: `/buildings` is `/api/v1/buildings`.

## 3. Identity (BM-3, BM-8, BM-14, BM-19, BM-21, BM-23, BM-24)

**Keycloak issues every identity; the backend is its only client the browser
meets.** Unlike A-Shop and HMS, which issue their own opaque tokens, BMS keeps
Keycloak (`REFACTORING.md`, section 0).

**The browser: a session.** The Angular app never names Keycloak, holds no
token and carries no identity library. Signing in is a navigation to
`/auth/login/keycloak`; Spring Security runs the authorization code flow
with PKCE (`oauth2Login`) and hands back an `HttpOnly` session cookie. The sign
in page is the only part of Keycloak anybody sees, and the browser gets there
because the backend redirected it. `LoginReturnPath` keeps where to come back
to, as a path only. Writes carry a forgery token (`XSRF-TOKEN` cookie, echoed
in a header, plain request handler), since a cookie alone travels whether or
not the user meant it to. An unauthenticated request is a 401, never a
redirect; the app turns it into a sign in itself.

**Other clients: a bearer token.** A phone app does its own authorization code
flow with Keycloak and sends `Authorization: Bearer` to the same endpoints
(`oauth2ResourceServer`); only a `Bearer` header excuses the forgery token,
and so does `POST /auth/register`, which rides no session.
`CurrentUserService` reads claims through `ClaimAccessor`, so an `OidcUser` and
a `Jwt` resolve to the same user, roles and permissions.

**The client registration is written out** in `KeycloakClientConfig`, not
discovered: the browser reaches Keycloak at its public address, the backend
over the container network. Realm roles reach the ID token through a mapper in
the realm export; the `basic` scope carries `sub`, the only stable id.

**Roles.** Realm roles `owner`, `assistant` and `admin`, mapped to
`ROLE_OWNER`, `ROLE_ASSISTANT` and `ROLE_ADMIN`. `SecurityConfig` requires
`ROLE_ADMIN` for `/admin/**` and `ROLE_OWNER` for `/assistants/**` and
`POST /buildings`; everything else but the public paths
(`/auth/register`, the sign in and callback paths, sign out,
`/actuator/health/**` and `/actuator/info`, and the OpenAPI document and
Swagger UI at `/v3/api-docs/**` and `/swagger-ui*`) needs
a session or a token. The local record keeps the role too (`AccountRole`:
`OWNER`, `ASSISTANT`, `ADMIN`, or `NONE` for a role-less account, which owns
nothing), set at creation and refreshed from the token on every request, and,
for an assistant, the owner who created it (`created_by_owner_id`).

**Owners and assistants.** Every record belongs to an owner. A user always sees
their own data; an assistant sees an owner's only where that owner granted the
matching permission, one of 11: `BUILDING_READ`, `BUILDING_WRITE`,
`APARTMENT_READ`, `APARTMENT_WRITE`, `TENANT_READ`, `TENANT_WRITE`,
`EXPENSE_READ`, `EXPENSE_WRITE`, `INVOICE_READ`, `INVOICE_WRITE`,
`REPORT_READ`. `AccessControl.accessibleOwnerIds(permission)` is the one
scoping question every lookup asks; a foreign id is a 404. Landlords register
themselves (`POST /auth/register`, the `owner` role, an unverified address
Keycloak confirms at the first sign in). Assistants never sign up: an owner
creates them, the app returns a password once to hand over, and only the
creating owner may reset it. An owner or administrator is never linked as an
assistant.

**Accounts in Keycloak.** `KeycloakAdminClient` calls the admin REST API with a
plain `RestClient` as the `bms-backend` client's service account: create a user
with its password in one call, reset a password, disable and enable. A
Keycloak failure is a 502. Registration mirrors the account locally at once, so
an owner can grant work to an assistant who never signed in.
`UserProvisioningFilter` creates the local record of anyone else on their first
request, before any transaction opens.

**Obligations, checked on every request.** `PasswordChangeInterceptor` refuses
an account still holding a handed over password everything but `/me` and
`/auth/password`; changing it needs the current one, checked by signing in
through `bms-password-check`, a client that does nothing else.
`SuspensionInterceptor` refuses a suspended account everything but `/me`.
Both are interceptors (`WebConfig`), so the refusal is answered in the error
envelope, which a filter would bypass.

**The realm.** `docker/keycloak/realm-bms.json` holds the realm, its roles, the
clients and the service account, secrets and redirect URIs as `${NAME:default}`
placeholders. Brute force protection (ten failures lock an account), a password
policy (12 to 128 characters, not the username or email) and `verifyEmail` are
set. Keycloak imports it only when the realm is absent, so the `keycloak-sync`
service runs `scripts/sync-realm.mjs` on every start: realm settings applied,
missing roles and seeded users added (never replaced), clients replaced. The
login theme `docker/keycloak/themes/bms` restyles `keycloak.v2` and links to
the app's own registration page.

## 4. Errors (BM-4, BM-14, BM-36)

Every refusal is one envelope, as in A-Shop and HMS:

```json
{"error": {"code": "building_not_found", "message": "Building not found", "id": "..."}}
```

The **code** is the contract: lower-case, stable, never given a new meaning
once released. The **message** is English, for developers, and never shown to
a user; the client words the code itself (`errors.<code>` in `i18n/en.ts`,
`fr.ts`, `de.ts`). Anything else the refusal names (an `id`, an `email`, a
`label`, a `permission`) sits beside the code. Every code, with its status and
message, is one `ErrorCode` constant; `frontend/src/app/i18n/error-codes.json`
is the client's copy, kept equal by `ErrorCodesFileTest`.

| Raised | Answer |
|---|---|
| `ApiException(ErrorCode, extras)` | the code's status, the code, the extras |
| `IdentityProviderException` | 502 `identity_provider_unavailable`, the reason logged only |
| Bean validation (`@Valid`) | 422 `validation_error`, `fields: [{"loc": ["body", "<field>"], "msg", "type"}]` (HMS's shape) |
| `@Valid PageQuery`, a list's `limit` or `offset` | 422 `validation_error`, its `loc` `["query", "<field>"]` |
| `Sorting`, a name the list does not allow | 400 `invalid_sort`, with `allowed` |
| Spring MVC's own (`ResponseEntityExceptionHandler`) | its status, kept: 400 `bad_request`, 404 `not_found`, 405 `method_not_allowed` (with `Allow`), 406, 413, 415, 503 |
| Not signed in (Spring Security) | 401 `not_signed_in`, with `WWW-Authenticate` |
| Role or forgery token refused (Spring Security), method security | 403 `forbidden` |
| `REGISTRATION_TOO_MANY` | 429, with `Retry-After` in seconds |
| Anything else | 500 `internal_error`, logged with its trace, never echoed |

`ApiExceptionHandler` extends `ResponseEntityExceptionHandler` and overrides
`handleExceptionInternal`, so a wrong method stays a 405 rather than falling
into the catch-all (`REFACTORING.md` finding 6). Spring Security refuses before
any controller, so its two handlers write the same envelope through
`ErrorEnvelopeWriter`. A test asserts a refusal with
`support/Refusals.assertRefused(result, status, code)`; `ErrorEnvelopeTest`
covers each row once.

A new refusal is an `ErrorCode` constant, a line in `error-codes.json`, and
`errors.<code>` in the three dictionaries; the tests on both sides fail until
all are there.

## 5. Lists (BM-24, BM-41)

One contract for every list, the siblings' (`common/paging/`):

    GET /api/v1/expenses?limit=50&offset=100&sort=-amount,incurredOn

    {"items": [...], "total": 1234, "limit": 50, "offset": 100}

- A list is always a page: `@Valid PageQuery` binds `limit` (50 by default,
  1 to 200) and `offset` (0 or more) from the query; out of range is a 422
  `validation_error` whose `loc` is `["query", "limit"]`. The total is in the
  body, so a pager needs no second request.
- `sort` is a comma list of the answer's own field names, `-` for
  descending, from the names the list allows (`Sorting.of`); anything else is
  400 `invalid_sort` with `allowed`. The primary key is always appended, so
  pages never overlap. Names are the JSON's camelCase, not HMS's snake_case.
- `OffsetPageable` hands the repository any offset: Spring's `PageRequest`
  starts only at a multiple of its size. A paged `@Query` carries no `order by`
  of its own, since Spring Data appends the sort to it.
- Admin accounts are filtered by standing, sorted and cut in memory
  (`Sorting.comparator`, `Paged.of(list, query)`), as the standing is worked out
  per owner.

| List | Default order | Also sortable by |
|---|---|---|
| `/buildings` | `name` | `currency` |
| `/apartments` | `label` | `floor`, `sizeSqm`, `baseRent`, `utilitiesAdvance`, `status` |
| `/tenants` | `lastName` | `firstName`, `email`, `leaseStart`, `leaseEnd`, `active` |
| `/expenses` | `-incurredOn` | `amount`, `category`, `vendor` |
| `/invoices` | `-issueDate,-invoiceNumber` | `dueDate`, `status`, `type`, `periodStart`, `periodEnd` |
| `/assistants` | `email` | - |
| `/admin/accounts` | `email` | `name`, `createdAt`, `buildings`, `assistants`, `status`, `endsOn` |
| `/admin/accounts/{id}/periods` | `-startsOn` | `endsOn` |
| `/admin/announcements` | `-startsAt` | `kind`, `endsAt` |
| `/announcements` | `startsAt` | `kind`, `endsAt` |

`GET /assistants/permissions`, a fixed enum, is the one array, and
`PagingIntegrationTest` fails on any other route answering one. The reports and
the dashboard keep their own unpaged queries. The client reads a page for a
table and every page of 200 for a select or the dashboard (`readAll`).

## 6. Rate limiting (BM-21)

`RegistrationRateLimit`, an interceptor on `POST /auth/register`, allows 5
sign ups per client address per hour (`bms.registration.max-per-hour`), then
answers 429 `registration_too_many`, with `Retry-After` in seconds. The counts live in memory,
which holds for one backend replica only. Sign in attempts are Keycloak's to
limit (brute force protection, section 3).

## 7. Request metrics (BM-31)

`RequestStatsFilter` runs before security, so 401 and 403 are counted. It keeps
counts and timings in memory by route pattern (or `UNMATCHED`), method (a
standard one, or `OTHER`) and status, and `RequestStats` adds them to the day's
row of `api_stat_daily` once a minute and at shutdown; totals are added, never
replaced, so two instances could share the table. `ActivityRecorder` writes one
`user_activity` row per user and UTC day, at most once a day per user;
`LoginSuccessHandler` counts sign ins. `MetricsRetention` deletes activity older
than 13 months at 03:15 UTC. `MetricsQueries` answers the administrator's
Metrics screen (`GET /admin/metrics`).

## 8. Logging (BM-28)

Spring Boot's console logging at `INFO` for `com.bms`, to Docker, rotated in
production (10 MB, five files). Nothing is shipped and no service writes a
file: `scripts/logs*.sh` wrap `docker compose logs`, and Dozzle shows them on
localhost behind the `logs` compose profile. A Keycloak failure logs its reason
here and sends the caller a neutral message.

## 9. Testing (BM-1)

`mvn test` runs 168 tests (`@Test` methods at BM-33). Integration
tests extend `support/AbstractIntegrationTest`: a real Postgres 18 through
Testcontainers, Flyway applied, the Keycloak admin client mocked, signed in
with a JWT from `support/Jwts` or a session through `oidcLogin()`.
`support/ScenarioBuilder` and `support/TestData` build owners, buildings and
invoices; `support/Pdfs` reads a PDF's words and signatures back.

The guard tests, which fail when a new route or bundle skips a rule:

- `ReadOnlyIntegrationTest` sends every write as a lapsed owner and fails on a
  non-GET route its list does not name (BM-14).
- `MessageBundleParityTest` holds every `messages_xx.properties` to the English
  keys (BM-29).
- `AuthenticationIntegrationTest` covers the half a token cannot reach: a
  session resolving like a token, a 401 rather than a redirect, the forgery
  token required of a session only, and the password obligation (BM-8, BM-24).
- `InputLimitsIntegrationTest` covers the bounds one request may ask for
  (BM-24).

## 10. Signing (BM-26, BM-55)

`InvoiceController` serves `GET /invoices/{id}/pdf`: `InvoicePdfRenderer`
renders the Thymeleaf template with openhtmltopdf (Mona Sans, `GSUB` dropped),
and for a sent, paid or cancelled invoice `PdfSigner` adds a PAdES baseline B
signature with PDFBox and BouncyCastle; a draft stays unsigned. The PDF is first
saved again with a classic cross-reference table, since PDFBox numbered the
signature's objects from the stream's last listed one. `SigningKey` reads the
PKCS12 keystore of `SigningProperties` (`secrets/signing.p12` in production);
without one only a development machine starts
(`BMS_SIGNING_ALLOW_SELF_SIGNED`), on a certificate made at every start.
Signed at every download, never stored: a new key applies to every invoice.

With `BMS_SIGNING_TSA_URL` set (BM-55), `TimestampAuthority` adds an RFC 3161
token over the signature value (PAdES B-T), and `ValidationData` appends a
second update, a document security store with the certificates of the
signature and its timestamp and an `OcspClient` answer for each (B-LT). What
cannot be had is left out with a warning, so the invoice still downloads.
Tests run against `support/StandInAuthority`, a root, timestamp authority
and OCSP responder on a local port.

## 11. Buildings, apartments and tenants (BM-1, BM-5, BM-20)

`/buildings`, `/apartments` (created under
`/buildings/{buildingId}/apartments`) and `/tenants` (created under
`/apartments/{apartmentId}/tenants`), each read and written with its
permission. A building keeps its books in one currency (`CurrencyCode`: EUR,
XAF, XOF, USD, GBP, CHF), which everything under it carries. An apartment has a
label unique in its building, a room layout, rent and a status (`VACANT`,
`OCCUPIED`, `MAINTENANCE`); a tenant a lease, a deposit and an active flag. A
delete of a tenant or apartment is refused while issued invoices hang off
it (section 12), and of a building while it has expenses (section 13).

## 12. Invoices (BM-1, BM-5, BM-20, BM-22)

`/invoices`: rent and cold water, numbered `INV-<year>-<6 digits>` from a
Postgres sequence. A rent invoice without lines gets its lines generated
(rent, then a utilities advance), stored as text. The status moves forward
only (`InvoiceStatus.canBecome`, `POST /invoices/{id}/status`); only a draft
may be deleted, and a draft goes with its tenant or apartment while an issued
one refuses their delete (V8). An invoice keeps the currency it was issued in
and rounds its lines to that currency's digits.

## 13. Expenses (BM-1, BM-20)

`/expenses`: a category, an amount, a reason and a date, on a building and
optionally an apartment; filtered by building and period, paged. An expense
keeps its building (`on delete restrict`) and loses only its apartment
(`on delete set null`).

## 14. Reports (BM-1, BM-5)

`/reports/summary` feeds the dashboard (portfolio counts, rent roll, year to
date) and `/reports/profit-loss` the statement: income from `SENT` and
`PAID` invoices by issue date, expenses by category, per building and in total,
one total per currency and never added across. A report spans less than a
year. Totals are summed in memory from the rounded lines.

## 15. Subscriptions (BM-14, BM-23)

An owner's subscription is a history of dated periods, both ends included,
starting with a 30 day trial (`BMS_SUBSCRIPTION_TRIAL_DAYS`). Outside every
period the owner's data is read only, for them and their assistants: every
write asks `AccessControl.requireWritable` about the record's owner. Revoking
or narrowing an assistant stays allowed. "Today" is the backend's clock, UTC.

## 16. Assistants (BM-3, BM-19, BM-23)

`/assistants`, for owners only: list, the grantable permissions, create (an
account in Keycloak, or a link to an existing assistant), change permissions,
reset the password (the creator only), revoke. Suspension of the owner closes
their data to every assistant at once; `/me` still lists the delegation,
with its status.

## 17. Announcements (BM-30)

`/admin/announcements` for the administrator (create, edit, delete) and
`/announcements` for everybody signed in: those showing now, an information
or a warning, English required and French and German falling back to it, from
`starts_at` to just before `ends_at`. They belong to no owner and are deleted
for good. Dismissal is the browser's (`id@updatedAt` in `localStorage`).

## 18. Administration (BM-14, BM-31)

`/admin/accounts`, for the administrator: list owners with their standing,
sign one up, add or end periods, suspend and reactivate (Keycloak first, so a
refusal there leaves the record as it was). `/admin/metrics` is section 7.

## 19. Known limitations

- The session lives in the backend's memory, and so do the registration rate
  limit and the request counts: a second replica needs Spring Session on
  Postgres or Redis first, and a crash loses at most a minute of counts.
- Signing out is a `GET`, so ending the Keycloak session stays one browser
  navigation; a forged sign out costs the user a sign in.
- Keycloak only imports an absent realm; a changed export reaches an existing
  one through `keycloak-sync` on the next start, which never removes anything
  (a dropped client, such as the old `bms-frontend`, stays, inert).
- The `bms-backend` client secret defaults to `bms-backend-secret` in the realm
  export and `application.yml`, for development; production refuses it, but a
  deployment put together some other way would inherit it.
- Going back to the previous release (`BMS_VERSION`) is safe only while no
  migration ran: Flyway is forward only (BM-38).
- No alerting: `backup-age.sh` detects a stale or plain backup, but nothing
  alerts on it until its cron line is given an alert; nor on a certificate
  Caddy could not renew or a service that keeps restarting.
- A subscription runs out at midnight UTC, not the owner's midnight. The
  administrator's list counts one owner at a time, a handful of queries each.
- A role change in the middle of a day keeps the day's first role in
  `user_activity`.
- A self-signed signing certificate shows the signer as unknown; the
  development certificate changes at every start. Without
  `BMS_SIGNING_TSA_URL`, or when the authority or a responder cannot be
  reached, the signature has no timestamp or no validation data; no B-LTA
  (BM-55).
- Mona Sans ships three times (frontend, Keycloak theme, the PDF's static cuts)
  and the palette twice more (the theme's `bms.css`, the invoice template): a
  change to the look is made in all of them.
- The currency list lives twice, `CurrencyCode` and `CURRENCIES`.
