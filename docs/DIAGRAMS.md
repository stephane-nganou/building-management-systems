# Diagrams

The system drawn: where it runs, how the backend, the Angular client and the
phone app are put together, every table, the major flows and the states a row
goes through. Every diagram is Mermaid, which GitHub renders in place, so a
change shows up as a readable diff. Each carries a short note on what it is
meant to answer; where a shape is unusual, the note says why the code is that
way.

**Keep this file with the code.** A change to a table, a package, a flow, a
state or the client's structure updates its diagram in the same pull request
(`CONVENTIONS.md`, Process). `DiagramsTest` fails when the ER diagram or
section 2's package table drifts from the code (BM-39); the other diagrams
are kept by hand.

The long forms are `BACKEND_ARCHITECTURE.md` and `CONVENTIONS.md`; the
reasoning is in `IMPLEMENTATION_STATUS.md` under the ticket id.

1. [Deployment and CI](#1-deployment-and-ci): the containers, production, CI
2. [Backend](#2-backend): layers and packages, access control, one vertical
   slice, how a failure becomes a status code
3. [Angular client](#3-angular-client): structure, which screens exist, which
   language answers
4. [Phone app](#4-phone-app): structure, signing in on a phone
5. [Entity relationships](#5-entity-relationships): the domain model and every
   table
6. [Sequences](#6-sequences): signing in, registering, an authorized request,
   creating an assistant, issuing an invoice, its PDF, profit and loss
7. [States](#7-states): an invoice's status

## 1. Deployment and CI

### Containers and their traffic


The four containers that serve a request, from one `docker-compose.yml`
(beside them: `keycloak-sync`, which applies the realm and exits, Mailpit,
which catches mail, and the optional log viewer). The arrow that matters is the one
that is missing: nothing leaves the browser for anything but the frontend's own
origin. nginx serves the bundle and forwards `/api` to the backend, so the
application is same origin with its API, holds a session cookie it cannot read,
and has no idea an identity provider exists.

The browser does meet Keycloak once, on the sign in page, and it gets there
because the backend redirected it rather than because the application knew
where to send it. That is a navigation, not a call: no script fetches it, no
code names it.

```mermaid
flowchart TB
    subgraph browser["Browser"]
        spa["Angular 22 app<br/>standalone, zoneless, signals"]
        nav["top level navigation<br/>only when the backend redirects"]
    end

    subgraph host["Docker host"]
        fe["frontend<br/>nginx, published on :4200<br/>serves the bundle and /contacts.json, proxies /api"]
        be["backend<br/>Spring Boot 4.1 :8080<br/>OAuth2 client and resource server"]
        kc["keycloak :8081<br/>realm bms, theme bms"]
        db[("postgres :5432<br/>bms + keycloak databases<br/>volume postgres-data")]
    end

    phone["Phone app (BM-40)<br/>Flutter, public client bms-mobile"]

    spa -->|"static bundle"| fe
    spa -->|"/api/v1/**, session cookie,<br/>XSRF header, Accept-Language"| fe
    fe -->|"proxy_pass /api"| be
    nav -.->|"sign in page, sign out"| kc
    phone -->|"/api/v1/**, Bearer token"| fe
    phone -.->|"sign in in the system browser,<br/>/token, /logout"| kc
    be -->|"authorization code exchange,<br/>userinfo, JWKS"| kc
    be -->|"admin REST API,<br/>client credentials"| kc
    be -->|"JDBC, Flyway on start"| db
    kc -->|"JDBC"| db
```

Three details here have caused real problems and are pinned deliberately:

- **Keycloak has two addresses, and the difference is not cosmetic.** The
  browser is sent to `http://localhost:8081`, which is therefore the `iss` claim
  of every token; the backend exchanges the code, reads userinfo and fetches
  keys over the container network at `http://keycloak:8080`. This is also why
  the OAuth2 client registration is written out in `KeycloakClientConfig`
  instead of being discovered from an `issuer-uri`: discovery yields one set of
  URLs, and this deployment needs two.
- **The API is proxied rather than published to the browser.** A cross origin
  API would need `SameSite=None` cookies, would put CORS in the path of every
  request, and would stop Angular's own forgery protection from applying, since
  it only adds its header to same origin requests.
- **Keycloak imports a realm only when it does not already have one.** Editing
  `docker/keycloak/realm-bms.json` changes nothing on a stack that has already
  started; `node scripts/sync-realm.mjs` applies it to a running instance.

The start scripts return once every service is healthy: they run
`docker compose up -d --build --wait`, which waits for each healthcheck and
fails on an unhealthy one. A service without a healthcheck counts as ready the
moment it runs, so the backend has one (`/actuator/health`) and nginx answers
its own `GET /health`. Every image is pinned as `version@digest`.

#### In production

`docker-compose.prod.yml` puts Caddy in front and closes everything else. The
browser meets one origin even on the sign in page, since Keycloak is served
under `/auth` on the application's own domain. Caddy sends `/api` to the
backend itself rather than through nginx, so the backend sees Caddy's
`X-Forwarded-Proto: https` and marks its cookies Secure.

Since BM-38 the server builds nothing: it pulls the backend and frontend
images a release pushed to Docker Hub (`scripts/release-<os>`), as
`BMS_VERSION` in `.env.prod` names them, and `scripts/prod.sh` runs every
compose command. Caddy's address is pinned on a fixed subnet, and the backend
and Keycloak believe forwarded headers from it alone, so no other container
can name the client. Every container drops every capability but those
measured to be needed. Backups are no container: host cron runs
`scripts/backup.sh`, which dumps both databases through the postgres
container, encrypts them with `age` and copies them off the server with
`rclone`. At every signed download the backend calls out to the timestamp
authority and the OCSP responders its certificates name (BM-55).

```mermaid
flowchart TB
    browser["Browser"]
    ops["Operator<br/>over an SSH tunnel"]

    registry[("Docker Hub<br/>BMS_IMAGE_REPOSITORY:<br/>BMS_VERSION-backend, -frontend")]
    offsite[("off-site rclone remote<br/>encrypted backups only")]
    tsa["timestamp authority, DigiCert<br/>and the OCSP responders<br/>its certificates name (BM-55)"]

    subgraph server["Linux server"]
        cron["host cron<br/>backup.sh 02:17, backup-age.sh 02:47"]
        local[("BMS_BACKUP_DIR<br/>*.sql.gz.age, 14 days")]

        subgraph host["Docker, project hausbuch, subnet 172.29.38.0/24"]
            caddy["caddy :80 :443, pinned 172.29.38.5<br/>Let's Encrypt, security headers"]
            fe["frontend<br/>nginx, the bundle and /contacts.json"]
            be["backend :8080<br/>trusts X-Forwarded-* from Caddy only"]
            kc["keycloak :8080 under /auth<br/>trusts X-Forwarded-* from Caddy only"]
            sync["keycloak-sync<br/>realm + users-prod.json, then exits"]
            db[("postgres<br/>bms + keycloak")]
        end
    end

    browser -->|"https://BMS_DOMAIN"| caddy
    caddy -->|"/api/*"| be
    caddy -->|"/auth/*, not admin or master"| kc
    caddy -->|"everything else"| fe
    ops -.->|"127.0.0.1:8081/auth/admin"| kc
    sync -->|"admin REST API"| kc
    be -->|"http://keycloak:8080/auth"| kc
    be --> db
    be -->|"at every signed download:<br/>RFC 3161 token, OCSP answers"| tsa
    kc --> db
    registry -->|"prod.sh pull"| fe
    registry -->|"prod.sh pull"| be
    cron -->|"pg_dump through prod.sh exec"| db
    cron -->|"age"| local
    local -->|"rclone copy"| offsite
```

#### CI

`.github/workflows/ci.yml`, named "CI", runs on every pull request and on a
push to `main`, five jobs side by side. A newer push to a pull request cancels
its older run; on `main` every push keeps its own. The token is read only, and
every action is pinned by commit. The same end to end suite runs before every
push through `.githooks/pre-push`; CI is the gate that holds when a hook is
skipped. Dependabot proposes every pin's next version weekly
(`.github/dependabot.yml`), and CI is that pull request's gate too.

```mermaid
flowchart LR
    pr["pull request,<br/>push to main"]
    hook["pre-push hook<br/>scripts/e2e.sh"]
    bot["Dependabot, weekly<br/>maven, npm, pub, actions,<br/>Dockerfiles, compose"]

    subgraph ci["ci.yml: CI"]
        backend["Backend<br/>mvn test, Postgres 18<br/>through Testcontainers"]
        frontend["Frontend<br/>npm test (Vitest),<br/>npm run build, budgets"]
        mobile["Mobile<br/>dictionaries regenerated and diffed,<br/>dart format, flutter analyze,<br/>flutter test"]
        e2e["End-to-end<br/>scripts/e2e.sh: the whole stack<br/>on its own compose project,<br/>Playwright, Chromium"]
        docker["Docker stack<br/>start-linux.sh --wait, health URLs,<br/>stop-linux.sh, nothing left,<br/>shellcheck, prod compose config,<br/>check-proxy-pins.sh, caddy validate"]
    end

    bot --> pr
    pr --> backend
    pr --> frontend
    pr --> mobile
    pr --> e2e
    pr --> docker
    e2e -->|"on failure"| report[("playwright-report<br/>kept 7 days")]
```

## 2. Backend

### Backend layers and packages


The backend is packaged by feature, not by layer: `com.bms.invoice` holds the
controller, the service, the repository, the entity and its DTOs. Every feature
has the same shape, and the ones that hold an owner's records reach sideways to
the same two shared things, `AccessControl` for scoping and `Messages` for
wording.

```mermaid
flowchart TB
    subgraph web["Web layer, @RestController"]
        c1["BuildingController<br/>ApartmentController<br/>TenantController"]
        c2["ExpenseController<br/>InvoiceController<br/>ReportController"]
        c3["AssistantController<br/>MeController<br/>AuthController<br/>AdminAccountController<br/>AnnouncementController<br/>AdminAnnouncementController"]
    end

    subgraph app["Application layer, @Service, @Transactional"]
        s1["BuildingService<br/>ApartmentService<br/>TenantService"]
        s2["ExpenseService<br/>InvoiceService<br/>ProfitLossService<br/>DashboardService"]
        s3["AssistantService<br/>AccountService<br/>CurrentUserService<br/>SubscriptionService<br/>AdminAccountService<br/>AnnouncementService"]
    end

    subgraph domain["Domain, JPA entities"]
        d1["AppUser, Building, Apartment,<br/>Tenant, Expense, Invoice, InvoiceLine,<br/>AssistantAssignment, SubscriptionPeriod,<br/>Announcement"]
    end

    subgraph data["Persistence, Spring Data JPA"]
        r1["*Repository extends JpaRepository"]
    end

    subgraph cross["Cross cutting"]
        ac["AccessControl<br/>may the caller touch this owner's data?<br/>may it be changed today?"]
        msg["Messages<br/>wording for the request's locale"]
        pdf["InvoicePdfRenderer<br/>Thymeleaf then openhtmltopdf<br/>PdfSigner signs an issued one,<br/>timestamped, with its validation data"]
        kcc["KeycloakAdminClient<br/>RestClient, five calls"]
        paging["PageQuery, Sorting, Paged<br/>every list a page, sorted<br/>only by the names it allows"]
    end

    subgraph infra["Infrastructure"]
        sec["SecurityConfig, session and bearer<br/>KeycloakClientConfig, written out<br/>KeycloakJwtAuthenticationConverter<br/>KeycloakAuthoritiesMapper<br/>UserProvisioningFilter<br/>SuspensionInterceptor"]
        exh["ApiExceptionHandler<br/>@RestControllerAdvice"]
        fly["Flyway V1__init.sql to<br/>V11__announcements.sql"]
    end

    web --> app
    app --> domain
    app --> data
    data --> domain
    app --> ac
    app --> msg
    app --> paging
    web --> pdf
    s3 --> kcc
    sec -.->|"authenticates every request"| web
    exh -.->|"turns every refusal into the error envelope"| web
    fly -.->|"owns the schema<br/>Hibernate only validates"| data
```

`Flyway` owning the schema while Hibernate is set to `validate` is what makes
the integration tests meaningful: a mapping that drifts from `V1__init.sql`
fails at startup rather than quietly reshaping a table.

### Packages

Every package under `com.bms`; a feature's `dto` package sits beside it and
is not listed. `DiagramsTest` fails when this table and the source tree
disagree (BM-39).

| Package | What it holds |
|---|---|
| `access` | `AccessControl`, assistants, their assignments and permissions |
| `admin` | the administrator's accounts: list, suspend, subscription periods |
| `announcement` | the service's announcements, read by all, written by the administrator |
| `apartment` | apartments of a building, their rooms and status |
| `building` | buildings, their address and currency |
| `common` | `BaseEntity` and `CurrencyCode`, shared by every feature |
| `common.exception` | the error envelope, `ErrorCode` and `ApiExceptionHandler` |
| `common.i18n` | `Messages`, the wording for the request's locale |
| `common.paging` | `PageQuery`, `Sorting` and `Paged`, the list contract |
| `config` | security, the Keycloak client, the API version, locales, OpenAPI |
| `expense` | expenses of a building or an apartment |
| `identity` | registration and passwords, `KeycloakAdminClient` |
| `invoice` | invoices, their lines, numbers and PDF |
| `metrics` | sign in activity and request statistics, the Metrics screen's data |
| `report` | the profit and loss statement and the dashboard |
| `signing` | `PdfSigner` and its key, the timestamp authority and the validation data |
| `subscription` | subscription periods and whether an owner's data is writable |
| `tenant` | tenants of an apartment |
| `user` | the local user record, its role, the account interceptors |

### Access control


Every read and every write in the application passes through `AccessControl`,
which answers one question: which owners' data may the caller touch under this
permission? Owners hold everything on their own data implicitly; an assistant
holds only what an `AssistantAssignment` grants.

```mermaid
classDiagram
    class AccessControl {
        <<service>>
        currentUserId() UUID
        canAccess(ownerId, permission) boolean
        require(ownerId, permission) void
        accessibleOwnerIds(permission) List~UUID~
    }

    class CurrentUserService {
        <<service>>
        provisionCurrent() void
        require() AppUser
        requireId() UUID
    }

    class AssistantAssignmentRepository {
        <<repository>>
        findOwnerIdsGranting(assistantId, permission) List~UUID~
        hasPermission(assistantId, ownerId, permission) boolean
        findByOwnerId(ownerId)
        findByAssistantId(assistantId)
    }

    class Permission {
        <<enumeration>>
        BUILDING_READ
        BUILDING_WRITE
        APARTMENT_READ
        APARTMENT_WRITE
        TENANT_READ
        TENANT_WRITE
        EXPENSE_READ
        EXPENSE_WRITE
        INVOICE_READ
        INVOICE_WRITE
        REPORT_READ
    }

    class UserProvisioningFilter {
        <<filter>>
        doFilterInternal(request, response, chain)
        shouldNotFilter(request) boolean
    }

    class KeycloakJwtAuthenticationConverter {
        <<converter>>
        convert(Jwt) AbstractAuthenticationToken
    }

    AccessControl --> AssistantAssignmentRepository
    AccessControl --> CurrentUserService
    AccessControl ..> Permission
    UserProvisioningFilter --> CurrentUserService
    KeycloakJwtAuthenticationConverter ..> UserProvisioningFilter : runs before
```

`accessibleOwnerIds` returns the caller's own id plus every owner who granted
them that permission, and services pass the list straight into a repository
query (`findByOwnerIdIn`, `findByApartmentBuildingOwnerIdIn`). Scoping is
therefore part of the query rather than a filter applied to rows already
loaded, so there is no path that reads a row it then has to discard.

`UserProvisioningFilter` creates the local `AppUser` before any request scoped
transaction opens. Doing it lazily inside a service silently did nothing
whenever the caller's outermost transaction was read only, because Hibernate
does not flush there.

### One vertical slice, class by class


Invoices, as the feature that touches the most: another service, a generator
backed by a database sequence, a template engine and a PDF library. Every other
feature is the same shape with fewer collaborators.

```mermaid
classDiagram
    class InvoiceController {
        <<restcontroller>>
        search(buildingId, apartmentId, status, from, to, PageQuery)
        get(id)
        create(request)
        changeStatus(id, status)
        pdf(id, locale) ResponseEntity
        delete(id)
    }

    class InvoiceService {
        <<service>>
        search(..., PageQuery) Paged~InvoiceResponse~
        get(id) InvoiceResponse
        create(request) InvoiceResponse
        changeStatus(id, status) InvoiceResponse
        delete(id) void
        require(id, permission) Invoice
    }

    class InvoiceRepository {
        <<repository>>
        search(ownerIds, ..., Pageable) Page~Invoice~
        findForReport(ownerIds, buildingId, statuses, from, to)
        findByIdAndApartmentBuildingOwnerIdIn(id, ownerIds)
    }

    class InvoiceNumberGenerator {
        <<component>>
        next(issueDate) String
    }

    class InvoicePdfRenderer {
        <<component>>
        render(invoice, locale) byte[]
    }

    class PdfSigner {
        <<component>>
        sign(pdf, signer, signedAt) byte[]
    }

    class SigningKey {
        <<record>>
        PrivateKey privateKey
        List~X509Certificate~ chain
    }

    class TimestampAuthority {
        stamp(signature) TimeStampToken
    }

    class ValidationData {
        embed(pdf) byte[]
    }

    class OcspClient {
        status(certificate, issuer) OCSPResp
    }

    class TenantService {
        <<service>>
        require(id, permission) Tenant
    }

    class InvoiceRequest {
        <<record>>
        UUID tenantId
        InvoiceType type
        LocalDate periodStart
        LocalDate periodEnd
        LocalDate issueDate
        LocalDate dueDate
        String notes
        List~InvoiceLineRequest~ lines
    }

    class InvoiceResponse {
        <<record>>
        from(invoice) InvoiceResponse
    }

    InvoiceController --> InvoiceService
    InvoiceController --> InvoicePdfRenderer
    InvoiceController ..> InvoiceRequest
    InvoiceController ..> InvoiceResponse
    InvoiceService --> InvoiceRepository
    InvoiceService --> TenantService
    InvoiceService --> InvoiceNumberGenerator
    InvoiceService --> AccessControl
    InvoiceService --> Messages
    InvoiceService ..> Invoice
    InvoiceRepository ..> Invoice
    InvoicePdfRenderer ..> Invoice
    InvoicePdfRenderer --> PdfSigner
    PdfSigner --> SigningKey
    PdfSigner --> TimestampAuthority
    PdfSigner --> ValidationData
    ValidationData --> OcspClient
```

The DTOs are records and never leave the boundary: a request record is
validated by Jakarta Bean Validation on the way in, a response record is built
by a static `from` on the way out, and no entity is ever serialized to JSON.
That is what keeps a lazy association from being touched after the transaction
has closed.

The controller reaching `InvoicePdfRenderer` directly, rather than through the
service, is deliberate: `pdf` is the one endpoint that needs the entity itself
and its lazy associations, so it carries `@Transactional(readOnly = true)` and
renders inside that transaction.

### How a failure becomes a status code

A refusal is a code, never a sentence (BM-36). Every path, ours, Spring MVC's
and Spring Security's, writes the same envelope,
`{"error": {"code", "message", ...extras}}`; the client words the code in its
own language.

```mermaid
flowchart LR
    subgraph thrown["Raised"]
        api["ApiException(ErrorCode, extras)<br/>building_not_found, account_exists, ..."]
        idp["IdentityProviderException"]
        bean["MethodArgumentNotValidException<br/>from @Valid"]
        mvc["Spring MVC's own<br/>405, unreadable body, unknown path"]
        other["anything else"]
        sec["Spring Security<br/>no session or token, role refused"]
    end

    subgraph handler["ApiExceptionHandler<br/>extends ResponseEntityExceptionHandler"]
        own["the ErrorCode's status"]
        internal["handleExceptionInternal<br/>the status kept, its generic code"]
        log["log.error with the trace"]
    end

    writer["ErrorEnvelopeWriter"]

    api --> own --> rcode["404, 403, 422, 429 (+ Retry-After)<br/>code + extras"]
    bean --> r422["422 validation_error<br/>fields: loc, msg, type"]
    mvc --> internal --> rmvc["400 bad_request, 404 not_found,<br/>405 method_not_allowed, ..."]
    idp --> log --> r502["502 identity_provider_unavailable"]
    other --> log --> r500["500 internal_error<br/>nothing echoed"]
    sec --> writer --> rsec["401 not_signed_in<br/>403 forbidden"]
```

A Keycloak failure is a 502 and never a 401. A misconfigured or unreachable
identity provider is our problem, not the caller's, so the reason is logged and
the caller is only told to try again later.

The words live in the client: `errors.<code>` in `i18n/en.ts`, `fr.ts` and
`de.ts`. `ErrorCode` and `i18n/error-codes.json` list the same codes
(`ErrorCodesFileTest`), and `error-codes.spec.ts` checks each has words in every
language. A screen stores a refusal as its key (`core/api-error.ts::refusal`),
so it is worded again when the language changes.

The backend bundles keep only what the server writes itself: the invoice PDF
and generated invoice lines. French there uses the typographic apostrophe.
Spring runs `MessageFormat` over any message that takes arguments, and there
`'` is an escape character that silently eats the text around it; `’` is both
safe and correct French.

## 3. Angular client

### Frontend structure


One bundle, standalone components, no NgModules, zoneless with signals. The
core services are the only shared state; every screen is a lazily loaded
component that injects the API classes it needs.

There is no identity library here and no configuration file. Every URL is
relative, because the API is served from this same origin, and signing in is a
navigation to a backend endpoint rather than a flow this code runs. `auth.ts` is
the whole of it: two navigations and an interceptor that reads a 401 as "ask the
backend to sign me in".

```mermaid
flowchart TB
    subgraph boot["Bootstrap"]
        main["main.ts"]
        appcfg["app.config.ts<br/>provideHttpClient(authInterceptor,<br/>acceptLanguageInterceptor)<br/>provideRouter"]
    end

    subgraph shell["Shell"]
        app["App<br/>sidebar from visibleEntries(), a drawer on phones,<br/>Announcements above every screen,<br/>router-outlet, confirm and toast hosts"]
        routes["app.routes.ts<br/>canMatch on every screen"]
    end

    subgraph core["core/, never imports features/"]
        session["SessionService<br/>signal Me, signedIn(), can(),<br/>visibleEntries(), landingRoute()"]
        auth["auth.ts<br/>AuthService signIn() / signOut()<br/>authInterceptor: 401 means sign in<br/>AuthApi: register, change password"]
        guards["guards.ts<br/>authGuard, permissionGuard,<br/>ownerGuard, passwordChangeGuard"]
        api["api.ts<br/>API, the one version"]
        paging["paging.ts<br/>Page, PageQuery, getPage,<br/>readAll: every row of a list"]
        data["one data module per domain:<br/>buildings, apartments, tenants, expenses,<br/>invoices, reports, assistants, me,<br/>accounts, announcements, metrics<br/>each its types and its Api: page() for a table,<br/>list() every row"]
        i18n["TranslationService<br/>language signal, translate()<br/>acceptLanguageInterceptor"]
        theme["ThemeService<br/>theme signal, data-theme on html"]
        nav["navigation.ts<br/>NAV_ENTRIES"]
        pipes["TranslatePipe (t), MoneyPipe (money: currency),<br/>DayPipe (day), WhenPipe (when), LabelPipe (label)<br/>impure on purpose"]
        lang["LanguageSwitcher, ThemeSwitcher"]
        ui["Dialog (native dialog), ConfirmService,<br/>ToastService, IconButton, Icon, Pager (a page of a list),<br/>announcement-banner.ts: AnnouncementsFeed<br/>(asks every 5 minutes) and the banner"]
        look["Facade (floorsOf), Brand, Gate, ChartView"]
    end

    subgraph features["features/name/name-page.ts, .html, .spec.ts, lazy loaded"]
        pages["DashboardPage, BuildingsPage, ApartmentsPage,<br/>TenantsPage, ExpensesPage, InvoicesPage,<br/>ReportsPage, AssistantsPage, AccountsPage,<br/>MetricsPage, AnnouncementsPage, HomePage,<br/>RegisterPage, PasswordPage, SuspendedPage,<br/>LandingPage, NoAccessPage"]
    end

    main --> appcfg
    appcfg --> routes
    appcfg --> auth
    routes --> guards
    guards --> session
    guards --> auth
    auth --> i18n
    auth --> api
    app --> auth
    app --> session
    app --> nav
    session --> data
    session --> nav
    pages --> data
    pages --> pipes
    pages --> ui
    pages --> look
    app --> ui
    data --> api
    data --> paging
    pipes --> i18n
    lang --> i18n
    lang --> theme
```

The pipes are impure, which normally deserves an argument. A pure pipe caches
on its argument, and the argument here is the message key, which does not
change when the language does; the old wording would stay on screen. An impure
pipe reads the language signal on every run, which both registers the
dependency with the view and recomputes once it is marked dirty.

The look lives in `src/styles/`, SCSS partials under one `styles.scss`:
`_tokens.scss` holds every colour, space and size, the type scale and the self
hosted Mona Sans; `_theme-magic.scss` and `_theme-ocean.scss` restate tokens;
`_breakpoints.scss` holds the widths a media query names; `_base`, `_shell`,
`_components`, `_home` and `_metrics` style by class, on tokens alone, so a
screen's template carries no styles of its own. `npm run lint:styles` refuses
a literal outside the tokens and checks WCAG AA contrast in every theme.

`Facade` is the one drawing: a building as its floors, a lit window
per let apartment. The dashboard, the building list, empty states and the
register page all use it.

### Which screens exist


The sidebar and the router read the same list, `NAV_ENTRIES`, so a screen can
never be advertised in the navigation while its route refuses to load.

"Signed in" is not a flag the page can read any more, because the session is a
cookie it cannot see. It is a question with one answer: whether `/api/v1/me`
replies. That is also why the password screen is guarded from both sides, so it
exists exactly while it is required and not a moment longer.

```mermaid
flowchart TB
    start(["Router matches a path"]) --> load["authGuard: session.load(),<br/>once per session"]
    load --> signed{"did /api/v1/me answer?"}
    signed -->|"no, it was 401"| login["AuthService.signIn(currentPath)<br/>navigates to /api/v1/auth/login/keycloak"]
    login --> stop1(["route does not match"])
    signed -->|yes| handed{"mustChangePassword?"}
    handed -->|yes| pw(["UrlTree to /password,<br/>the only screen there is"])
    handed -->|no| kind{"guard on this route"}
    kind -->|"permissionGuard(P)"| perm{"session.can(P)?"}
    kind -->|"ownerGuard"| own{"session.owner()?"}
    kind -->|"authGuard only"| ok(["component chunk is fetched"])
    kind -->|"passwordChangeGuard"| pwdone{"still required?"}
    pwdone -->|yes| ok
    pwdone -->|no| fall
    perm -->|yes| ok
    own -->|yes| ok
    perm -->|no| fall["falls through to the empty path"]
    own -->|no| fall
    fall --> landing["LandingPage navigates to<br/>session.landingRoute()"]
    landing --> first{"any visible entry?"}
    first -->|yes| firstpage(["the first screen they may see"])
    first -->|no| noaccess(["/no-access"])
```

The guards are `canMatch`, not `canActivate`, because only `canMatch` stops the
router from matching the route at all, which is what keeps the lazy chunk from
being downloaded: an assistant gets no hint that the screen exists. A
redirecting route cannot carry a guard, which is why the empty path is a small
component that navigates on rather than a `redirectTo`.

The backend does not trust any of this. Every request is scoped again by
`AccessControl`; the guards decide what to render, not what is allowed.

### Which language answers


One choice in the browser drives four different places.

```mermaid
flowchart TB
    subgraph choose["Choosing"]
        stored{"localStorage<br/>bms.language?"}
        stored -->|set| use["TranslationService.language signal"]
        stored -->|unset or unknown| navlang{"navigator.language<br/>starts with fr or de?"}
        navlang -->|yes| frde["fr or de"] --> use
        navlang -->|no| en["en"] --> use
    end

    use --> ui["Screens<br/>impure pipes read the signal,<br/>views recompute with no reload"]
    use --> htmllang["document.documentElement.lang<br/>for screen readers"]
    use --> hdr["acceptLanguageInterceptor<br/>Accept-Language on every request"]
    use --> uilocales["keycloak.login({ locale })<br/>ui_locales on the sign in page"]

    hdr --> resolver["AcceptHeaderLocaleResolver<br/>supported: en, fr, de, es; default en"]
    resolver --> msgs["Messages.get(code, args)<br/>messages.properties / _fr / _de"]
    use --> errwords["errors.* keys in the dictionaries<br/>a refusal worded by its code"]
    msgs --> lines["Generated invoice lines,<br/>stored once at creation"]
    resolver --> pdfwords["Invoice PDF template wording"]
    uilocales --> theme["Keycloak bms theme,<br/>every language"]
```

The resolver's list of supported locales, `LocaleConfig.SUPPORTED`, is closed on
purpose, so a header asking for something else falls back to English rather
than to whatever locale the container happens to run under. The same list
decides which `ui_locales` reach the sign in page, and
`spring.messages.fallback-to-system-locale` is off so that English, which has no
`messages_en` of its own, never resolves to the server's language.

The English dictionary is the source of truth for the keys: `MessageKey` is
derived from it and French and German are typed as `Record<MessageKey, string>`,
so a key missing from either fails the build rather than leaving a blank on
screen. On the backend, `MessageBundleParityTest` holds every
`messages_xx.properties` to the English keys.

## 4. Phone app

### Structure

`flutter_mobile_app/lib` (BM-40), HMS's layout with no state library.
`Services` builds one `ApiClient` and hands it to `Auth`; `BmsApp` rebuilds on
`Auth` and the language. Keycloak sits behind `Authenticator`, so the tests
sign in with a fake. The long form is `MOBILE_APP_ARCHITECTURE.md`.

```mermaid
classDiagram
    direction LR
    class Services {
        <<core/services.dart>>
        +ApiClient client
        +Auth auth
        +start()
    }
    class ApiClient {
        <<core/api_client.dart>>
        -Session _session
        +onSessionEnded
        +restore() start() signOut()
        +get()
        single-flight refresh, one retry
    }
    class Authenticator {
        <<core/authenticator.dart, interface>>
        +signIn() Session?
        +refresh(session) Session?
        +signOut(session)
    }
    class KeycloakAuthenticator {
        flutter_appauth: code + PKCE
        http: refresh, logout
    }
    class Store {
        <<core/store.dart, interface>>
        +read() write() clear()
    }
    class SecureStore
    class MemoryStore
    class Auth {
        <<core/auth.dart, ChangeNotifier>>
        +bool signedIn
        +restore() signIn() signOut()
    }
    class Session {
        <<core/session.dart>>
        +accessToken
        +refreshToken offline
    }
    class BmsApp {
        <<app.dart>>
        signed in ? BuildingsPage : SignInPage
        keyed on the session
    }
    class SignInPage {
        <<features/sign_in_page.dart>>
    }
    class BuildingsPage {
        <<features/buildings_page.dart>>
        readMe() then readBuildings()
    }
    class ApartmentsPage {
        <<features/apartments_page.dart>>
        readMe() then readApartments(),
        readActiveTenants() under TENANT_READ
    }
    class Paging {
        <<core/paging.dart>>
        +readAll() every page of 200,
        until the total
    }
    class Reading {
        <<core/reading.dart>>
        loading, failed + retry,
        Message or Ready, pull to refresh
    }

    Services --> ApiClient
    Services --> Auth
    ApiClient --> Authenticator : refresh, sign-out
    ApiClient --> Store
    ApiClient --> Session
    Auth --> ApiClient
    Auth --> Authenticator : sign-in
    Authenticator <|.. KeycloakAuthenticator
    Store <|.. SecureStore
    Store <|.. MemoryStore
    BmsApp --> Auth : listens
    BmsApp --> SignInPage
    BmsApp --> BuildingsPage
    BuildingsPage --> ApartmentsPage : pushes
    BuildingsPage --> Reading
    ApartmentsPage --> Reading
    BuildingsPage --> Paging : every building
    ApartmentsPage --> Paging : every apartment, tenant
```

### Signing in on a phone

The authorization code flow with PKCE, run by the app itself as the public
client `bms-mobile`, where the browser's is run by the backend (section 6).
The password is typed on Keycloak's page in the system browser, never in the
app. The access token names `bms-backend` as its audience, which the API
requires of every bearer token; the refresh token is an offline one, good for
30 days unused.

```mermaid
sequenceDiagram
    autonumber
    actor U as Owner
    participant P as Phone app
    participant C as System browser
    participant K as Keycloak
    participant A as Backend

    U->>P: Sign in
    P->>C: /protocol/openid-connect/auth<br/>bms-mobile, code + PKCE S256,<br/>scope openid offline_access, prompt=login
    C->>K: GET the sign in page
    K-->>C: bms theme
    U->>C: credentials
    C->>K: POST
    K-->>C: 302 app.bms.mobile:/oauth2redirect?code=...
    C->>P: the redirect, to AppAuth in the app's own task
    P->>K: POST /token, code + verifier, no secret
    K-->>P: access token (aud bms-backend), offline refresh token
    P->>P: SecureStore keeps the pair
    P->>A: GET /api/v1/me, Bearer
    A->>A: issuer, signature, audience
    A-->>P: 200, then GET /buildings
    Note over P,K: A 401 later spends the refresh token once at<br/>/token; refused, the session ends. Sign-out<br/>forgets the pair, then POSTs /logout with it.
```

## 5. Entity relationships

### Domain model


Ownership is the spine. Everything hangs off an `AppUser` through a `Building`,
which is what makes the one scoping question in
[Access control](#access-control) sufficient for the whole application.

```mermaid
classDiagram
    class BaseEntity {
        <<abstract>>
        UUID id
        Instant createdAt
        Instant updatedAt
    }

    class AppUser {
        String keycloakId
        String email
        String firstName
        String lastName
        boolean mustChangePassword
        boolean suspended
        getFullName() String
        updateProfile(email, firstName, lastName)
        requirePasswordChange()
        passwordChosen()
        suspend()
        reactivate()
    }

    class SubscriptionPeriod {
        AppUser owner
        LocalDate startsOn
        LocalDate endsOn
        String note
        covers(day) boolean
        endOn(day)
    }

    class Building {
        AppUser owner
        String name
        Address address
        String notes
        CurrencyCode currency
        update(name, address, notes, currency)
    }

    class Address {
        <<embeddable>>
        String street
        String city
        String postalCode
        String country
        asSingleLine() String
    }

    class Apartment {
        Building building
        String label
        Integer floor
        BigDecimal sizeSqm
        RoomLayout rooms
        BigDecimal baseRent
        BigDecimal utilitiesAdvance
        ApartmentStatus status
        changeStatus(status)
    }

    class RoomLayout {
        <<embeddable>>
        int rooms
        int bedrooms
        int bathrooms
        int kitchens
        int toilets
    }

    class Tenant {
        Apartment apartment
        String firstName
        String lastName
        String email
        String phone
        LocalDate leaseStart
        LocalDate leaseEnd
        BigDecimal deposit
        boolean active
        moveTo(apartment)
    }

    class Expense {
        Building building
        Apartment apartment
        ExpenseCategory category
        BigDecimal amount
        LocalDate incurredOn
        String description
        String vendor
    }

    class Invoice {
        Apartment apartment
        Tenant tenant
        String invoiceNumber
        InvoiceType type
        InvoiceStatus status
        LocalDate periodStart
        LocalDate periodEnd
        LocalDate issueDate
        LocalDate dueDate
        String notes
        CurrencyCode currency "its building's, when created"
        addLine(description, quantity, unitPrice, unit)
        getTotal() BigDecimal
        transitionTo(status)
    }

    class InvoiceLine {
        Invoice invoice
        String description
        BigDecimal quantity
        BigDecimal unitPrice
        String unit
        getAmount() BigDecimal
    }

    class AssistantAssignment {
        AppUser owner
        AppUser assistant
        Set~Permission~ permissions
        replacePermissions(updated)
    }

    BaseEntity <|-- AppUser
    BaseEntity <|-- Building
    BaseEntity <|-- Apartment
    BaseEntity <|-- Tenant
    BaseEntity <|-- Expense
    BaseEntity <|-- Invoice
    BaseEntity <|-- InvoiceLine
    BaseEntity <|-- AssistantAssignment
    BaseEntity <|-- SubscriptionPeriod

    AppUser "1" <-- "0..*" Building : owner
    AppUser "1" <-- "0..*" SubscriptionPeriod : owner
    Building *-- Address
    Building "1" <-- "0..*" Apartment
    Apartment *-- RoomLayout
    Apartment "1" <-- "0..*" Tenant
    Building "1" <-- "0..*" Expense
    Apartment "0..1" <-- "0..*" Expense : optional
    Apartment "1" <-- "0..*" Invoice
    Tenant "1" <-- "0..*" Invoice
    Invoice "1" *-- "1..*" InvoiceLine
    AppUser "1" <-- "0..*" AssistantAssignment : owner
    AppUser "1" <-- "0..*" AssistantAssignment : assistant
```

Three things the shapes are saying:

- **`InvoiceLine` is a composition**, cascaded and orphan removed, and it stores
  the description as text. A generated line such as "Rent 1A" is written in the
  language of whoever created the invoice and never translated again, exactly
  like a line a user typed.
- **`getAmount()` rounds per line**, half up to two places, and `getTotal()`
  sums the rounded amounts. The reports aggregate the same way, so a total never
  disagrees with the printed invoice by a cent.
- **`Address` and `RoomLayout` are embeddables**, so their columns live on the
  owning table and there is no join for something that has no life of its own.

### Entity relationship diagram

Every table, as the eleven Flyway migrations leave them (13 tables;
`flyway_schema_history` is Flyway's own). Foreign keys carry their delete
behaviour, because it is the part that is invisible in the class diagram and
matters most when something is removed. A relation is drawn
`PARENT ||--o{ CHILD : fk_column`, labelled with the child's column, so a
test can read it (BM-39); `|o` marks a nullable key. Entities are the tables'
names in upper case.

```mermaid
erDiagram
    APP_USER {
        uuid id PK
        varchar keycloak_id UK "the Keycloak sub claim"
        varchar email UK "lower(email), BM-24"
        varchar first_name
        varchar last_name
        varchar role "OWNER ASSISTANT ADMIN NONE (BM-19, BM-23)"
        uuid created_by_owner_id FK "an assistant's creator, on delete set null"
        boolean must_change_password "handed over, not yet replaced"
        boolean suspended "refused everywhere by the administrator"
        timestamptz created_at
        timestamptz updated_at
    }

    SUBSCRIPTION_PERIOD {
        uuid id PK
        uuid owner_id FK "on delete cascade"
        date starts_on
        date ends_on "inclusive, may be starts_on minus 1"
        varchar note
        timestamptz created_at
        timestamptz updated_at
    }

    ASSISTANT_ASSIGNMENT {
        uuid id PK
        uuid owner_id FK "on delete cascade"
        uuid assistant_id FK "on delete cascade"
        timestamptz created_at
        timestamptz updated_at
    }

    ASSISTANT_PERMISSION {
        uuid assignment_id PK,FK "on delete cascade"
        varchar permission PK
    }

    BUILDING {
        uuid id PK
        uuid owner_id FK "on delete cascade"
        varchar name
        varchar street
        varchar city
        varchar postal_code
        varchar country
        varchar notes
        varchar currency "EUR XAF XOF USD GBP CHF"
        timestamptz created_at
        timestamptz updated_at
    }

    APARTMENT {
        uuid id PK
        uuid building_id FK "on delete cascade"
        varchar label "unique per building"
        integer floor
        numeric size_sqm
        integer rooms
        integer bedrooms
        integer bathrooms
        integer kitchens
        integer toilets
        numeric base_rent
        numeric utilities_advance
        varchar status "VACANT OCCUPIED MAINTENANCE"
        timestamptz created_at
        timestamptz updated_at
    }

    TENANT {
        uuid id PK
        uuid apartment_id FK "on delete cascade"
        varchar first_name
        varchar last_name
        varchar email
        varchar phone
        date lease_start
        date lease_end "null while open ended"
        numeric deposit
        boolean active
        timestamptz created_at
        timestamptz updated_at
    }

    EXPENSE {
        uuid id PK
        uuid building_id FK "on delete restrict (BM-20)"
        uuid apartment_id FK "nullable, on delete set null"
        varchar category
        numeric amount
        date incurred_on
        varchar description "the reason"
        varchar vendor
        timestamptz created_at
        timestamptz updated_at
    }

    INVOICE {
        uuid id PK
        uuid apartment_id FK "on delete restrict (BM-20)"
        uuid tenant_id FK "on delete restrict (BM-20)"
        varchar invoice_number UK "INV-yyyy-nnnnnn"
        varchar type "RENT COLD_WATER"
        varchar status "DRAFT SENT PAID CANCELLED"
        date period_start
        date period_end
        date issue_date
        date due_date
        varchar notes
        varchar currency "kept from issue"
        timestamptz created_at
        timestamptz updated_at
    }

    INVOICE_LINE {
        uuid id PK
        uuid invoice_id FK "on delete cascade"
        varchar description
        numeric quantity
        numeric unit_price
        varchar unit
        timestamptz created_at
        timestamptz updated_at
    }

    ANNOUNCEMENT {
        uuid id PK
        varchar kind "INFO or WARNING"
        varchar message_en "required"
        varchar message_fr "null falls back to English"
        varchar message_de "null falls back to English"
        varchar message_es "null falls back to English"
        timestamptz starts_at
        timestamptz ends_at "shown until just before"
        timestamptz created_at
        timestamptz updated_at "keys a dismissal"
    }

    USER_ACTIVITY {
        uuid user_id PK,FK "on delete cascade"
        date day PK "a UTC day, purged after 13 months"
        varchar role
        integer sign_ins
    }

    API_STAT_DAILY {
        date day PK
        varchar method PK "standard methods, else OTHER"
        varchar route PK "the controller's pattern, or UNMATCHED"
        smallint status PK
        bigint requests
        bigint total_ms
        bigint max_ms
    }

    APP_USER ||--o{ BUILDING : owner_id
    APP_USER ||--o{ SUBSCRIPTION_PERIOD : owner_id
    APP_USER ||--o{ ASSISTANT_ASSIGNMENT : owner_id
    APP_USER ||--o{ ASSISTANT_ASSIGNMENT : assistant_id
    APP_USER |o--o{ APP_USER : created_by_owner_id
    APP_USER ||--o{ USER_ACTIVITY : user_id
    ASSISTANT_ASSIGNMENT ||--o{ ASSISTANT_PERMISSION : assignment_id
    BUILDING ||--o{ APARTMENT : building_id
    BUILDING ||--o{ EXPENSE : building_id
    APARTMENT ||--o{ TENANT : apartment_id
    APARTMENT |o--o{ EXPENSE : apartment_id
    APARTMENT ||--o{ INVOICE : apartment_id
    TENANT ||--o{ INVOICE : tenant_id
    INVOICE ||--o{ INVOICE_LINE : invoice_id
```

Constraints not visible above, all enforced in the database:

| Constraint | Table | What it prevents |
|---|---|---|
| `uq_assignment_owner_assistant` | `assistant_assignment` | the same assistant assigned twice to one owner |
| `ck_assignment_not_self` | `assistant_assignment` | an owner assisting themselves |
| `uq_apartment_building_label` | `apartment` | two apartments called `1A` in one building |
| `ck_tenant_lease_range` | `tenant` | a lease that ends before it starts |
| `ck_invoice_period`, `ck_invoice_due` | `invoice` | a period or a due date running backwards |
| `invoice_number_seq` | sequence | duplicate invoice numbers under concurrent creation |
| `ck_announcement_range` | `announcement` | an announcement that ends before, or as, it starts |

`announcement` stands alone: it belongs to the service rather than to any
owner, so nothing points at it and it points at nothing (BM-30). So does
`api_stat_daily`, which names no user and no address (BM-31).

Issued records outlive what they belong to (BM-20): an invoice refuses the
delete of its tenant or apartment, and an expense the delete of its building
(`on delete restrict`); the services delete draft invoices first and refuse
the rest with a reason. An expense keeps its building when the apartment it
named is deleted (`on delete set null`), because the money was still spent.
Deleting the owner who created an assistant clears `created_by_owner_id`
(V7). Everything else cascades from the owner down.

The one relationship in the diagram the schema does not enforce is that an
invoice has at least one line. `InvoiceService.create` guarantees it, by
generating the rent lines itself when none were supplied and refusing any other
type without them, but nothing stops a row being inserted around it.

## 6. Sequences

### Signing in


The authorization code flow, run by the backend. The application's part is one
navigation: it asks the backend to sign the browser in and says which page to
come back to. It never learns where the browser went in between.

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant B as Angular app
    participant G as authGuard
    participant A as Backend
    participant K as Keycloak
    participant F as UserProvisioningFilter
    participant DB as Postgres

    U->>B: opens http://localhost:4200/buildings
    B->>G: router matches a route, canMatch runs
    G->>A: GET /api/v1/me
    A-->>G: 401, never a redirect
    Note over G,A: A redirect to another host is unreadable to a<br/>background request. The browser would follow it<br/>and hand back an opaque failure.
    G->>A: navigate to /api/v1/auth/login/keycloak<br/>?redirect=/buildings&ui_locales=fr
    A->>A: LoginReturnPathFilter keeps the path in the session
    A-->>K: 302 to /protocol/openid-connect/auth<br/>code + PKCE S256, ui_locales
    K-->>U: sign in page, bms theme, in that language
    U->>K: credentials
    K-->>A: 302 to /api/v1/auth/callback/keycloak with the code
    A->>K: code + verifier, client secret
    K-->>A: ID token, access token
    A->>K: userinfo
    A->>A: realm_access.roles from the ID token<br/>to ROLE_OWNER / ROLE_ASSISTANT
    A-->>B: 302 to http://localhost:4200/buildings<br/>Set-Cookie: JSESSIONID, HttpOnly
    B->>G: guards run again, now with a session
    G->>A: GET /api/v1/me, cookie only
    A->>F: filter chain, /api/** only
    F->>DB: find app_user by keycloak_id
    alt no local record yet
        F->>DB: insert app_user
    else profile changed in Keycloak
        F->>DB: update email and name
    end
    A->>DB: read delegations for this user
    A-->>B: MeResponse: owner flag, permissions,<br/>mustChangePassword, delegations
    B->>B: session signal set, sidebar renders
    G-->>B: true, the route matches
```

No token is ever handed to the page. That is the point of the shape: an
injected script can act as the user for as long as the tab is open, which no
architecture prevents, but it cannot carry a credential away and use it
somewhere else afterwards. The cookie is `HttpOnly`, so it is not readable, and
`SameSite` keeps it from riding another site's request; the writes that a
cookie alone could otherwise authorize are covered by the forgery token in
[An authorized request, end to end](#an-authorized-request-end-to-end).

The profile is still loaded by the guards rather than an app initializer.
Angular starts every initializer at once without waiting for the one before,
and a failed `/api/v1/me` is deliberately not remembered, so the next guard tries
again rather than stranding the user because the backend was a moment slower to
start than the browser.

**First sign in with a password somebody else chose.** An owner creates an
assistant and reads them a generated password. Keycloak would normally handle
that with a required action on its own account page, which is exactly the page
this application no longer sends anyone to, so the obligation is a column on
`app_user` instead and the screen is ours.

```mermaid
sequenceDiagram
    autonumber
    actor H as Assistant
    participant B as Angular app
    participant G as authGuard
    participant P as PasswordPage
    participant A as AuthController
    participant S as AccountService
    participant K as Keycloak
    participant DB as Postgres

    H->>B: signs in with the handed over password
    Note over H,K: An ordinary password as far as Keycloak is<br/>concerned, so the sign in flow just works.
    B->>G: canMatch on /expenses
    G->>A: GET /api/v1/me
    A-->>G: mustChangePassword: true
    G-->>B: UrlTree to /password, no other screen matches
    H->>P: new password, twice
    P->>A: POST /api/v1/auth/password, XSRF header
    A->>S: changePassword(userId, newPassword)
    S->>DB: load app_user inside this transaction
    S->>K: PUT reset-password, temporary false
    S->>DB: must_change_password = false
    A-->>P: 204
    P->>A: GET /api/v1/me again
    P-->>H: lands on the first screen they may see
```

The current password is not asked for. Proving it would mean sending it back to
Keycloak through the direct access grant this system deliberately leaves
disabled, and the caller has already proved as much as that would: a session
cookie no script can read, or an access token of their own.

`AccountService.changePassword` takes an id rather than the record, because
`CurrentUserService.require` reads it in a transaction of its own that has
already committed. Flipping the flag on that detached entity would take the
change no further than memory.

### Registering as an owner


The one endpoint reachable without signing in. It has to assign the `owner`
realm role, which only the backend can do, which is why Keycloak's own
registration stays switched off and the themed sign in page links here instead.
It is also the one place a password passes through this application at all, on
its way to Keycloak, and it is never stored on our side.

```mermaid
sequenceDiagram
    autonumber
    actor U as New landlord
    participant B as RegisterPage
    participant A as AuthController
    participant S as AccountService
    participant KC as KeycloakAdminClient
    participant K as Keycloak
    participant DB as Postgres

    U->>B: name, email, password
    B->>A: POST /api/v1/auth/register, no session
    A->>S: createOwner(email, first, last, password)
    S->>DB: find by email, ignoring case
    alt the email is already taken
        S-->>B: 422 account_exists, worded by the client
    else free
        S->>KC: createUser(..., role = owner)
        KC->>K: POST /token, client_credentials as bms-backend
        K-->>KC: service account token
        KC->>K: POST /admin/realms/bms/users
        K-->>KC: 201 Location: .../users/{id}
        KC->>K: PUT .../reset-password, temporary false
        KC->>K: GET /roles/owner then POST role-mappings/realm
        KC-->>S: keycloak id
        S->>DB: insert app_user, mirrored straight away
        A-->>B: 201, id, email, name
        B-->>U: "ready" panel, button to sign in
    end
    U->>B: signs in, as under Signing in
```

The local record is written here rather than left to the provisioning filter,
so an owner can create an assistant and grant them work before that assistant
has ever signed in.

Every failure of the Keycloak admin API becomes a 502 through
`IdentityProviderException`. The admin client's own HTTP errors used to escape
untouched, so a realm missing the `bms-backend` client answered registration
with a bare 401 and an empty body, which reads as "you are not signed in" on an
endpoint that needs no sign in.

### An authorized request, end to end


Listing buildings, which is the shape of every read in the application. The
point of the diagram is where the owner scoping happens: inside the query.

It is also where the two kinds of caller meet. A browser presents the session
cookie this backend gave it; anything else presents its own access token. The
security chain resolves either into an authenticated principal carrying the
same realm roles, and `CurrentUserService` reads claims rather than a
particular kind of token, so nothing below this point knows the difference.

```mermaid
sequenceDiagram
    autonumber
    participant B as Angular
    participant SEC as Security filter chain
    participant F as UserProvisioningFilter
    participant C as BuildingController
    participant S as BuildingService
    participant AC as AccessControl
    participant AR as AssistantAssignmentRepository
    participant R as BuildingRepository
    participant DB as Postgres

    B->>SEC: GET /api/v1/buildings, Accept-Language: fr<br/>session cookie, or Bearer token
    alt a browser this backend signed in
        SEC->>SEC: read the session, OidcUser principal
    else any other client
        SEC->>SEC: validate the JWT against the cached JWKS
        SEC->>SEC: realm roles to authorities, JwtAuthenticationToken
    end
    SEC->>F: authenticated, same authorities either way
    F->>DB: create or refresh app_user
    F->>C: chain continues
    C->>S: list()
    S->>AC: accessibleOwnerIds(BUILDING_READ)
    AC->>AR: findOwnerIdsGranting(me, BUILDING_READ)
    AR->>DB: select owner ids from assignments granting it
    AC-->>S: [my own id, ...owners who granted it]
    S->>R: findByOwnerIdInOrderByNameAsc(ownerIds)
    R->>DB: select ... where owner_id in (...)
    S->>R: countPerBuilding(ids), one query for every apartment count
    S-->>C: List of BuildingResponse
    C-->>B: 200, JSON
```

A write takes the same path with one addition: a request carrying the session
cookie must also carry the forgery token, which the backend sets as a readable
cookie and Angular returns in `X-XSRF-TOKEN`. A request carrying a bearer token
is exempt, because it brought its own credential rather than an ambient one and
no other site can make the browser attach it.

An assistant with no `BUILDING_READ` grant gets an empty list, not a 403,
because the query simply matches nothing. A 403 is raised only where a specific
resource was named: `AccessControl.require` and the `require(id, permission)`
methods on the services, which throw a `*_not_found` `ApiException` for a resource outside
the caller's scope so that a probe cannot tell "not yours" from "does not
exist".

The apartment counts are one grouped query rather than one per building. It is
the only place a list endpoint could have gone quadratic.

### Creating an assistant


An owner adds an assistant by email. If that email is already someone's
account, they are simply granted access; if it is not, an account is created and
a generated password comes back once and never again, to be handed over and then
replaced on the screen in [Signing in](#signing-in).

```mermaid
sequenceDiagram
    autonumber
    actor O as Owner
    participant B as AssistantsPage
    participant C as AssistantController
    participant S as AssistantService
    participant AS as AccountService
    participant K as Keycloak
    participant DB as Postgres

    O->>B: email, name, ticks permissions
    B->>C: POST /api/v1/assistants
    C->>S: grant(request)
    S->>DB: find app_user by email
    alt the person already has an account
        S->>DB: upsert assistant_assignment, replace permissions
        S-->>B: assistant, no password
    else brand new person
        S->>AS: createAssistant(email, first, last)
        AS->>AS: GeneratedPassword.next()
        AS->>K: create user, ordinary password, role assistant
        AS->>DB: insert app_user
        AS-->>S: account + the generated password
        S->>DB: insert assistant_assignment with the permissions
        S-->>B: assistant + password, shown once,<br/>must_change_password on the new record
    end
    B-->>O: hand the password over

    Note over O: later
    O->>B: reset password
    B->>C: POST /api/v1/assistants/{id}/password
    C->>S: resetPassword(assignmentId)
    S->>AS: resetPassword(user)
    AS->>K: PUT reset-password, temporary true
    S-->>B: a fresh password, again shown once
```

Keycloak marks the password temporary, so the assistant's first sign in carries
an `UPDATE_PASSWORD` required action and they choose their own. The password is
never stored on our side, which is why the response can only ever show it at
the moment it was generated.

Assistants cannot delegate further: `AssistantService` reads the owner from the
current user and refuses an assignment whose subject is the caller
(`assistant_self`), and `require` treats an assignment belonging to
another owner as not found.

### Issuing a rent invoice


```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant B as InvoicesPage
    participant C as InvoiceController
    participant S as InvoiceService
    participant TS as TenantService
    participant AC as AccessControl
    participant G as InvoiceNumberGenerator
    participant M as Messages
    participant R as InvoiceRepository
    participant DB as Postgres

    U->>B: tenant, type RENT, period, dates
    B->>C: POST /api/v1/invoices, Accept-Language
    C->>S: create(request)
    S->>TS: require(tenantId, INVOICE_WRITE)
    TS->>AC: accessibleOwnerIds(INVOICE_WRITE)
    TS->>DB: tenant scoped to those owners, or NotFound
    S->>G: next(issueDate)
    G->>DB: select nextval('invoice_number_seq')
    G-->>S: INV-2026-000042
    S->>S: new Invoice, validates period and due date
    alt lines were supplied
        S->>S: add each line as given
    else no lines, type RENT
        S->>M: invoice.line.rent, invoice.line.utilitiesAdvance, invoice.line.month
        M-->>S: wording in the caller's language
        S->>S: rent line, then a utilities advance line if it is above zero
    else no lines, any other type
        S-->>B: 422 invoice_lines_required, nothing is saved
    end
    S->>R: save, cascading the lines
    R->>DB: insert invoice + invoice_line
    S-->>C: InvoiceResponse with the total
    C-->>B: 201
```

Invoice numbers come from a Postgres sequence rather than a count, so two
invoices created at the same moment cannot collide. The generated lines are
translated once, at this moment, and stored as text: making them follow the
reader would mean storing a code instead, and no line a user types could work
that way.

### Downloading an invoice as PDF


```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant B as InvoicesPage
    participant C as InvoiceController
    participant S as InvoiceService
    participant P as InvoicePdfRenderer
    participant T as Thymeleaf
    participant O as openhtmltopdf
    participant G as PdfSigner
    participant DB as Postgres
    participant X as Timestamp authority,<br/>OCSP responders

    U->>B: Download
    B->>C: GET /api/v1/invoices/{id}/pdf, Accept-Language: fr
    Note over C: @Transactional(readOnly = true) on the method,<br/>so lazy associations can still be walked
    C->>S: require(id, INVOICE_READ)
    S->>DB: invoice scoped to accessible owners
    C->>P: render(invoice, locale)
    P->>DB: apartment, building, owner (lazy, inside the transaction)
    P->>T: process("invoice", context)
    T-->>P: styled HTML, labels resolved from messages_fr.properties
    P->>O: withHtmlContent, fast mode, run
    O-->>P: PDF bytes
    opt sent, paid or cancelled: a draft is not signed
        P->>G: sign(pdf, issuer name, now)
        opt BMS_SIGNING_TSA_URL set
            G->>X: RFC 3161 request over the signature value
            X-->>G: timestamp token, kept in the signature (B-T)
            G->>X: OCSP request for each certificate with its issuer
            X-->>G: good answers, stored in a second update (B-LT)
        end
        G-->>P: PDF with a PAdES signature, an incremental update
    end
    C-->>B: 200, application/pdf<br/>Content-Disposition attachment, filename INV-2026-000042.pdf
    B-->>U: browser saves the file
```

The wording around the lines follows the download request; the line
descriptions keep the language they were written in. An issued invoice is
signed afresh at every download with the key `SigningKey` loaded at startup, and
its footer says so (BM-26). With an authority set, the signature is dated by
it and the document carries the certificates and OCSP answers to check it
offline (BM-55); an authority or responder that fails is logged and left out,
so the download never fails on it. `Content-Disposition` is
in the CORS exposed headers, otherwise the browser would hide the filename from
the app.

### Profit and loss


```mermaid
sequenceDiagram
    autonumber
    participant B as ReportsPage
    participant C as ReportController
    participant P as ProfitLossService
    participant AC as AccessControl
    participant IR as InvoiceRepository
    participant ER as ExpenseRepository

    B->>C: GET /api/v1/reports/profit-loss?from&to&buildingId
    C->>P: report(from, to, buildingId)
    P->>P: refuse to > from reversed, report_date_order
    P->>AC: accessibleOwnerIds(REPORT_READ)
    P->>IR: findForReport(ownerIds, buildingId, {SENT, PAID}, from, to)
    Note over P,IR: by issue date. Drafts and cancelled invoices are not income
    loop each invoice
        P->>P: bucket by building, add invoice.getTotal()
    end
    P->>ER: search(ownerIds, buildingId, null, from, to)
    loop each expense
        P->>P: bucket by building, add amount, also total by category
    end
    P-->>C: totals, per building results sorted by name, category breakdown
    C-->>B: 200
```

The totals are aggregated in memory rather than summed in SQL, so that they add
up the rounded per line amounts the invoice itself prints. A `sum()` over
`quantity * unit_price` in the database would round once at the end and could
differ by a cent from the documents the tenant received.

`DashboardService` reuses this service for the year to date position, calling
`report(1 January, today, null)` alongside its own portfolio counts and rent
roll, so the dashboard and the report can never disagree.

## 7. States

### Invoice status


```mermaid
stateDiagram-v2
    [*] --> DRAFT : created
    DRAFT --> SENT : handed to the tenant
    DRAFT --> PAID
    DRAFT --> CANCELLED
    DRAFT --> [*] : deleted
    SENT --> PAID
    SENT --> CANCELLED
    SENT --> DRAFT
    PAID --> CANCELLED
    CANCELLED --> CANCELLED : refused, cancelledIsFinal
    PAID --> PAID : refused unless cancelling, paidOnlyCancel
```

Two rules, both in `Invoice.transitionTo`: cancelled is final, and a paid
invoice may only be cancelled. Deletion is narrower still and lives in
`InvoiceService.delete`: only a `DRAFT` may be deleted, because a document a
tenant has already received has to stay on the record.

Apartments have a simpler cycle with no rules attached, `VACANT`, `OCCUPIED`
and `MAINTENANCE`, set directly by the user.
