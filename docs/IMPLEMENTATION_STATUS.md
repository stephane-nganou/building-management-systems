# Implementation status

One section per Jira ticket, in the order they were merged, newest last. Each
records the decisions agreed before or during implementation (with the
alternatives), what was built, what was verified, the bugs the verification
found, and the known limitations. The rules these sections accumulate are
distilled in `CONVENTIONS.md`; read that first, and grep this file for a ticket
id, route or file when the reasoning is needed. Do not read it whole.

The long forms are `BACKEND_ARCHITECTURE.md` and `DIAGRAMS.md`; what is still
to build is `PLAN.md`.

## Standing notes

- **Verification.** Every ticket is walked against a running stack, a throwaway
  one (`scripts/e2e.sh`'s project) unless a section says otherwise: every screen
  it touches at 1440 and 390 wide, in light and dark, in every theme (Classic,
  Magic, Ocean blue) and every language (English, French, German, Spanish), watching the
  wire for a request leaving our own origin, then the whole Playwright suite. A
  section's "Verified" records what that found.
- **Bite-checks.** A test that guards a rule is confirmed to fail with the
  guarded code broken (or against the old code); a section says so where it
  was done.
- **Counts.** Test counts are from a full run when the ticket closed: backend
  (`mvn test`), frontend unit (`npm test`), end to end (`scripts/e2e.sh`).

### BM-1 Foundation: backend, frontend, invoices and reports - DONE

The whole first version: a Spring Boot backend, an Angular client, Postgres,
Keycloak, and the domain of the product overview in `CLAUDE.md`.

**Built**

- `backend/`: Spring Boot 4.1.1, Java 25 (the current LTS; Boot 4.1 supports 17
  to 26, and `java.version` makes a newer JDK compile to 25), Maven. Buildings,
  apartments (room layout, rent, status, a label unique per building), tenants
  (lease dates, deposit, one active tenant per apartment), expenses (category,
  reason, optional apartment, filtered by building and period), invoices (rent
  and cold water, a status flow, a PDF from a Thymeleaf template through
  openhtmltopdf), assistant delegation, a dashboard (portfolio counts, rent
  roll, year to date) and the profit and loss per building and in total, with
  an expense breakdown by category. OpenAPI at `/swagger-ui.html`.
- Flyway `V1__init.sql`, validated against the JPA mappings by every
  integration test.
- `frontend/`: Angular 22, standalone and zoneless, a lazy route per feature.
- `docker-compose.yml`: Postgres 18, Keycloak 26.7.3, backend and frontend;
  start and stop scripts for mac, linux and windows.
- 24 backend tests, integration tests on Postgres 18 through Testcontainers:
  invoice totals, rounding and status rules, the API, owner isolation,
  assistant permissions, PDF rendering and the report maths.

**Decisions**

- *Flyway over Liquibase*: migrations stay plain, versioned Postgres SQL that
  reads and reviews like the schema it produces. Liquibase's changelog
  abstraction buys database portability this project does not need.
- *Income counts `SENT` and `PAID` invoices*, by issue date. Drafts and
  cancelled invoices are excluded. Report totals are aggregated in memory so
  they always match the rounded per line amounts printed on the invoice.
- *Invoice numbers come from a Postgres sequence* (`INV-<year>-<6 digits>`),
  which stays unique under concurrent creation. A count based scheme would race.

**Bug found**

- Keycloak issued tokens without a `sub` claim, because the client's scope list
  overrode the realm default and dropped `basic`. That is the only stable user
  identifier, so every local user was created with a null id. **Keycloak's
  `basic` client scope is now required.**
- A new user whose first request only read data was never saved: provisioning
  ran inside the caller's read only transaction, where Hibernate does not
  flush. **A user record is now created by a servlet filter**, before any
  request scoped transaction opens, with a regression test for the read first
  path.
- The Postgres 18 volume is mounted at `/var/lib/postgresql`, not `.../data`.

**Verified** against the running stack: sign in, create a building, apartment
and tenant, issue a rent invoice, download its PDF, record an expense and read
the profit and loss.

### BM-3 Registration, assistant accounts and end to end tests - DONE

New landlords had no way to get an account, and an owner could not create an
assistant: granting access required the assistant to have signed in already.

**Built**

- `POST /api/auth/register` and a public `/register` page: the Keycloak account
  gets the `owner` realm role and is mirrored locally at once.
- An owner creates an assistant under **Assistants** and gets a password once,
  to hand over; `POST /api/assistants/{id}/password` issues a fresh one.
- `/api/me` reports the caller's role and effective permissions; the sidebar
  lists only what they hold.
- A Keycloak login theme (`docker/keycloak/themes/bms`) whose footer links
  "Register here" to our page.
- Playwright against the real stack: `scripts/e2e.*` bring it up on its own
  compose project, wait for every part, run the suite and tear it down; a
  committed pre-push hook (`.githooks/pre-push`, installed by
  `scripts/install-hooks.*`) runs it before every push, and GitHub Actions on
  every pull request beside the backend and frontend unit tests.
- Backend 35 tests, frontend 15 unit tests, 5 end to end specs: the link to
  registration, signing up and landing on a full portfolio, the duplicate email
  refusal, an owner creating an assistant who then has to choose a password and
  sees only their one granted screen, and adding a building with an apartment.
  Frontend unit tests for the session and the route guard logic that decides
  which screens exist, a refused profile being what "signed out" means.

**Decisions**

- *Accounts are created through the Keycloak admin REST API* with a plain
  `RestClient`, driven by the `bms-backend` client's service account. The
  official admin client would pull a whole JAX-RS stack in for four calls.
  Boot 4 does not auto configure a `RestClient.Builder` bean here, so the
  client is built directly.
- *Registration mirrors the account locally straight away* rather than waiting
  for the provisioning filter, so an owner can create an assistant and grant
  them work before that assistant has ever signed in.
- *Route guards are `canMatch`, not `canActivate`*, because only `canMatch`
  stops the router from matching the route at all, which is what keeps the lazy
  chunk from being fetched. A redirecting route cannot carry a guard either, so
  the empty path is a small component that navigates on, rather than a redirect.
- *The sign in page is themed rather than replaced.* It is the one page of
  Keycloak anyone still sees. Keycloak's own registration stays off, because
  signing up has to assign the owner role, which only our backend does. The
  theme copies one 56 line template from `keycloak.v2` and changes its footer
  to point at our page.
- *Syncing the realm never overwrites a role.* Keycloak's partial import
  replaces a role by deleting and recreating it, which drops it from every user
  who held it: the demo owner stops being an owner, and worse, an assistant who
  loses their marker is treated as one. Roles are added and never replaced;
  clients, where redirect URIs and secrets actually drift, are replaced
  (`scripts/sync-realm.mjs`).
- *A Keycloak failure is a 502, never a 401.* The admin client's own HTTP
  errors used to escape untouched, so a realm missing the `bms-backend` client
  answered registration with a bare 401 and an empty body. That reads as "you
  are not signed in" on an endpoint that needs no sign in. The reason is
  logged; the caller is only told to try later.

**Bug found** (by the end to end suite, both invisible to unit tests)

- Signing in looped for ever. Angular starts every app initializer at once
  without waiting for the one before, so the one that loaded the profile read
  "signed out" and bounced the browser back. **The profile is now loaded by the
  guards**, which run after bootstrap and can await an answer.
- The redirect back from Keycloak carried the `#error=login_required` fragment
  that check-sso leaves behind, which Keycloak rejected as an invalid
  `redirect_uri`.
- **A failed profile request is not remembered**, so the next guard tries again
  rather than stranding the user on the empty page because the backend was a
  moment slower to start than the browser.

**Verified** against a throwaway stack: register from the browser, sign in with
the new account and see the `owner` role in its token, create an assistant and
confirm the account carries the `assistant` role, and confirm the password is
returned once and never again on a later read.

**Known limitations**

- Write actions are still shown inside a screen an assistant may only read; the
  backend refuses them, but the buttons are there.
- The end to end stack uses the same ports as the development one, because the
  realm's redirect URIs name them, so the two cannot run at once.
- Shell scripts and the hook need the executable bit set in git itself
  (`git update-index --chmod=+x`). Windows checkouts run with
  `core.fileMode=false`, so a local `chmod` is not recorded, and a script
  committed without it fails on Linux and macOS, including in CI.

### BM-4 English and French - DONE

The app runs in either language, switched from the sidebar without a reload.
The choice reaches every screen, the API's error messages, Keycloak's sign in
page and the invoice PDF.

**Decisions**

- *Translation is a runtime lookup, not Angular's build time i18n.* `$localize`
  produces a bundle per language, served under its own path, which needs the web
  server to route and a full rebuild to change a word. A signal held dictionary
  serves both languages from one bundle and switches without a reload.
- *The English dictionary is the source of truth for the keys.* `MessageKey` is
  derived from it and French is typed as `Record<MessageKey, string>`, so a key
  missing from French fails the build. A unit test covers the half TypeScript
  cannot see: a key left holding the English text.
- *The translation pipes are impure.* A pure pipe caches on its argument, and
  the argument here is the message key, which does not change when the language
  does. An impure pipe reads the language signal on every run.
- *Enum labels are looked up per family, not humanised from the value.* The old
  `LabelPipe` turned `COLD_WATER` into "Cold water", which only works in
  English, and `MAINTENANCE` is an apartment under works and an expense on
  upkeep, with a separate French word for each.
- *The backend answers in the language of `Accept-Language`.* Exceptions carry
  a message code and its arguments rather than a finished sentence, and the
  handler resolves them against `messages.properties`. The resolver's list of
  languages is closed, so an unknown one falls back to English.
- *French messages use the typographic apostrophe.* Spring runs MessageFormat
  over any message that takes arguments, and there `'` is an escape character
  that silently eats the text around it. `’` is both safe and correct French.
- *Generated invoice lines keep the language they were written in.* "Rent 1A"
  and "Utilities advance" are stored on the invoice when it is created, like a
  line the user typed. Making them follow the reader would mean storing a code
  instead of text, and no line the user writes could work that way.
- *The end to end suite pins the browser language* (`locale: 'en-GB'`), or the
  specs would assert English against a French app on a French machine.
- *The sidebar is asserted with `toHaveText`, never with a read into an array.*
  Angular is zoneless, so setting the language schedules change detection and
  the DOM catches up a tick later. Locally a one-off read loses that race every
  time; on a contended CI runner it did not, and the suite went red twice.
  `toHaveText` polls, so a busy machine is slow rather than red.

**Built**: unit tests for the translation service and its dictionaries and the
formatting pipes; end to end specs for switching the app to French and back,
and a French browser landing on a French registration page.

**Verified** against a throwaway stack: switch the whole app to French and back
and watch it hold across a reload, land on a French registration page from a
French browser, read the Keycloak sign in page in both languages, and download
the same invoice as a French and an English PDF. The language tests read the
words back out of a rendered PDF with PDFBox, since a template that resolved no
messages would still be a valid PDF.

**Known limitations**

- Error messages already on screen are plain strings, so switching language
  leaves the last one in the language it was raised in. The next action
  replaces it.
- `docker/keycloak/themes/bms/login/messages` only holds the keys the theme
  adds. Everything else on the sign in page comes from Keycloak's own bundles.

### BM-6 The system drawn out - DONE

An architect joining the project had to read the code to learn its shape.

**Built**: `docs/ARCHITECTURE_DIAGRAMS.md` (now `DIAGRAMS.md`, BM-33): the
containers and who talks to whom, the backend and frontend layouts, the domain
model, the schema, and the sequence of signing in, registering, an authorized
request, creating an assistant, issuing an invoice, rendering its PDF and the
profit and loss. Each diagram carries a note saying what it answers, and where
a shape is unusual, why the code is that way.

**Decisions**

- *Mermaid in Markdown, not image files.* GitHub renders it in the browser, so
  no toolchain is needed to read one, and a change shows up as a readable diff
  rather than a new binary. An exported PNG or a `.drawio` file would need a
  round trip through a tool nobody has installed, which is how diagrams stop
  being updated. `;` terminates a statement in a Mermaid sequence diagram, so it
  cannot appear inside message text.

**Verified**: every block parsed with mermaid 11 before committing.

**Known limitations**: the diagrams are kept by hand and nothing checks them
against the code (phase 7 of `REFACTORING.md`, BM-39).

### BM-8 Keycloak behind the backend - DONE

The Angular app knew Keycloak (its URL, realm and client id) and ran the flow
itself with keycloak-js. It now knows one host, its own.

**Built**

- Signing in is a navigation to `/api/auth/login/keycloak`; Spring Security
  runs the authorization code flow, handles the callback and hands back an
  `HttpOnly` session cookie. `oauth2Login` and `oauth2ResourceServer` share one
  filter chain, so other clients present a bearer token to the same endpoints.
- `must_change_password` on `app_user` (V2), reported by `/api/me` and cleared
  by `POST /api/auth/password` on our own screen; a unit test holds an account
  owing a password to no screen but the one that takes it.
- The `bms-frontend` public client is gone; realm roles are mapped into the ID
  token; the diagrams are redrawn.
- Backend 50 tests, frontend 31, end to end 8, among them a walk through every
  screen that fails if a request leaves our origin or anything reaches Keycloak.
  `AuthenticationIntegrationTest` covers the half a token cannot reach: a
  browser session through `oidcLogin()` resolves to the same user and roles a
  token does, an unauthenticated call is refused rather than redirected, the
  forgery token is required of a session and not of a token, and the handed
  over password obligation is set and cleared.

**Decisions**

- *The browser is signed in by the backend, not by the page.* The alternative
  was a sign in form of our own posting to the backend, which the ticket first
  suggested and which would have been prettier. It needs the resource owner
  password grant, which OAuth 2.1 removes outright: it hands the user's
  password to the client, cannot carry multi factor or federation, and trains
  people to type credentials into pages the identity provider did not serve.
- *No token in the page, deliberately.* Nothing JavaScript can read survives
  cross site scripting, whatever the storage. A backend for frontend does not
  prevent an injected script from acting as the user while the tab is open;
  what it prevents is a credential carried off and used elsewhere, later.
  Containment, not immunity.
- *The API is proxied, not published.* nginx serves the bundle and forwards
  `/api`, so the application and its API are one origin: the session cookie
  needs no `SameSite=None`, CORS leaves the browser's path, and Angular's own
  forgery protection applies, since it only adds its header to relative URLs.
  `frontend/proxy.conf.json` does the same for `ng serve`.
- *Forgery protection is on, and exempts bearer callers.* A session cookie is
  ambient; the token cookie a script has to read and echo proves intent. A
  bearer token is a credential no other site can make a browser attach. The
  plain request handler is used rather than the XOR default, whose encoding
  assumes a server side template.
- *The OAuth2 client registration is written out, not discovered.* An
  `issuer-uri` would couple boot order to Keycloak being up, and discovery
  yields one set of URLs where this deployment needs two: the browser is sent
  to `http://localhost:8081`, while the code exchange, userinfo and keys go over
  the container network. `KeycloakClientConfig` sets each endpoint, and
  `end_session_endpoint` by hand.
- *Realm roles are put into the ID token by a mapper in the realm export.*
  Keycloak writes them to the access token only by default, and the ID token
  backs a browser session. Without it every owner would arrive holding no role.
- *`CurrentUserService` reads claims, not a token type.* A browser's principal
  is an `OidcUser` and a mobile client's a `Jwt`; both are `ClaimAccessor`s
  over the same claims, so no service, permission check or test knows which
  arrived.
- *The obligation to change a handed over password is ours, not Keycloak's.*
  Keycloak discharges a required action on its own account pages, where this
  application no longer sends anyone. The current password was not asked then:
  proving it would have meant sending it to Keycloak through the direct access
  grant deliberately left disabled (BM-24 added a client for exactly that).
- *`AccountService.changePassword` takes an id, not the record.*
  `CurrentUserService.require` reads the user in a transaction of its own, so
  flipping the flag on that detached entity would go no further than memory.
- *The sign in return path is a path, never a URL.* It is stashed in the
  session and joined to the configured frontend address on the way back;
  anything not beginning with a single slash is dropped. `ui_locales` is
  checked against the languages we have, for the same reason.
- *An unauthenticated request gets 401, never a redirect.* A 302 towards
  another host is unreadable to a background request: the browser follows it
  and hands back an opaque failure. The application turns the 401 into a sign
  in itself, once, guarded by a flag.

**Verified** against a throwaway stack: sign in without the application ever
naming Keycloak, walk every screen while watching the wire for a call that
leaves our own origin, create an assistant and watch them replace the handed
over password on our own screen, and sign out at both ends.

**Known limitations**

- Signing out is a `GET`, so that ending the Keycloak session stays one browser
  navigation. A forged sign out costs the user a sign in.
- The session lives in the backend's memory; a second replica needs Spring
  Session on Postgres or Redis first.
- Removing `bms-frontend` from the realm export does not remove it from a realm
  Keycloak already has; it is inert, since nothing holds its id.

### BM-11 The realm applied on every start - DONE

**Bug found**: against a development database whose realm predated BM-8, sign
in failed with "Invalid parameter: redirect_uri". `--import-realm` skips a
realm that already exists (`Strategy: IGNORE_EXISTING`), so that stack kept a
`bms-backend` client with no redirect URIs.

**Built**: the one-shot `keycloak-sync` compose service (`node:24-alpine`) runs
`scripts/sync-realm.mjs` against `http://keycloak:8080` once Keycloak is
healthy, and the backend waits for it with `service_completed_successfully`.
A plain `docker compose up` gets it too, and users are left untouched.

**Decisions**: wiping the volume was rejected because the same Postgres holds
the application data.

**Verified**: after one start with the sync, `bms-backend` carries its callback
URI and the sign in form loads; the end to end suite still passes on a
throwaway stack.

**Known limitations**: the sync never removes anything, and it adds roles but
never overwrites them. `node scripts/sync-realm.mjs` applies a change to a
running Keycloak by hand.

### BM-13 Visual design "Lights on" - DONE

**Built**: Mona Sans served from our own origin, a night and lamplight palette,
and each building drawn as its floors with a lit window per let apartment. The
sign in page and the invoice PDF match. Unit tests for how a facade stacks
apartments into floors and lights them, the delete confirmation and the
toasts.

**Decisions**

- *The facade is data, not decoration.* A building is drawn as its floors, one
  window per apartment, lit when let, dark when vacant, struck through under
  works. Lamplight is kept for that meaning and for keyboard focus, and nothing
  else is amber. The dashboard street needs `BUILDING_READ` and
  `APARTMENT_READ`; without both it shows the per building table, and the
  building list drops its thumbnails, rather than drawing buildings as empty.
- *Dialogs are the native `<dialog>` opened with `showModal`.* It traps focus,
  closes on Escape and hands focus back for free. `Dialog` focuses the first
  field, or the first answer, so a confirmation starts on Cancel. A backdrop
  click closes only when the press began on the backdrop too. A failed save
  shows inside the dialog, since the page behind it is covered.
- *Tabular figures are off.* Mona Sans draws them as a monospace set with a
  slashed zero, which read as a second typeface in every table. Right aligned
  proportional figures still line up well enough for money.
- *The sign in page is restyled by one sheet on top of keycloak.v2.*
  `theme.properties` lists the parent's `css/styles.css` then ours, PatternFly
  5's variables do most of the work, and no template beyond `login.ftl` is
  copied. It is pinned to light. The realm is now shown as Hausbuch.

**Bug found**: PDFBox 3 applies the font's `liga` feature as it writes, so "ti",
"tt" and "ff" became single glyphs with no character behind them, and text
copied out of the invoice lost those letters ("Désigna on").
`InvoicePdfRenderer` now loads each static cut itself, drops `GSUB` and hands
the fonts to openhtmltopdf; the language test looks for those words.

**Verified** against the development stack: every screen at 1440 wide in light
and dark and at 390 wide on a phone, each dialog, the delete confirmation and
the drawer, the sign in page in both languages, and an invoice PDF in both
languages, read back with PyMuPDF for its embedded fonts and rendered to check
the layout.

**Known limitations**

- Mona Sans ships three times: variable woff2 in `frontend/public/fonts` and in
  the Keycloak theme, static TTF cuts in the backend for the PDF, which cannot
  read variable fonts. The palette is repeated in the theme's `bms.css` and the
  invoice template. A change to the look has to be made in all three.
- The Claude in Chrome screenshot tool times out while a native modal dialog is
  open, although the page keeps responding; dialogs were shot with a scratch
  Playwright script.

### BM-14 Subscriptions and the administrator - DONE

**Built**: dated subscription periods per owner, a 30 day trial to start
(V3, V4); outside every period the owner's data is read only, for them and
their assistants. An `admin` realm role and an **Accounts** screen: sign owners
up, add or end periods, suspend and reactivate. `ReadOnlyIntegrationTest` sends
every write the API has as a lapsed owner and expects the refusal, and fails if
a non-GET route exists that its list does not name. Frontend unit tests that an
administrator and a suspended account each see only their own screens; an end
to end spec of an administrator signing an owner up and ending their
subscription.

**Decisions**

- *A subscription is a history of dated periods, both ends included.* An owner
  may change their data on a day some period covers; outside every period it is
  read only. There are no plans or prices, and no payment: an administrator
  records what was paid for. "Extend" is adding the next period.
- *An owner is anyone who has ever had a period.* Roles live in Keycloak, so
  the administrator's list needs a mark of its own. Every way an owner comes to
  exist gives them a trial: registration, an administrator signing them up, and
  the first request of an owner made in Keycloak directly, the seeded demo
  owner among them. Nothing deletes a period, because that would take the
  owner off the list where they are renewed. Ending a period on the day it began cuts it to end the day before it
  starts, which V4 lets the check constraint hold.
- *The migration had to guess, and the token corrects it.* V3 gave a trial to
  everyone who is nobody's assistant, which also caught an assistant never
  assigned or since revoked. When anyone whose token does not make them an
  owner makes a request, any period they hold is removed.
- *Read only is enforced where each record is loaded for writing.* Every write
  already went through its service's `require(id, permission)` with a `*_WRITE`
  permission, and that now asks `AccessControl.requireWritable` about the
  record's owner. Building creation and assistant management act on the
  caller's own account and ask directly. It is per owner: an assistant for one lapsed and one paying
  owner keeps working for the second. The refusal is a 403 whose `detail`
  explains it, and the screens now show `detail`.
- *Suspension is refused in an interceptor, not by Keycloak alone.* Disabling
  the account stops new sign ins, but a browser session lives in the backend.
  `SuspensionInterceptor` refuses a suspended account every endpoint but
  `/api/me`. An interceptor rather than a filter, because it runs after the
  request's language is resolved. Keycloak is changed first, so a refusal there
  leaves our record as it was.
- *An administrator is not an owner.* `Roles.isOwner` treats `admin` like
  `assistant`. `/api/admin/**` needs `ROLE_ADMIN`, the chain's first role rule.
- *The sync adds seeded users that are missing.* Users go through the same
  `SKIP` pass as roles, so a missing one is created and an existing one is never
  replaced.
- *A bare date is a calendar day.* `new Date('2026-10-29')` is UTC midnight,
  the 28th anywhere west of Greenwich, so `DayPipe` read every due date a day
  early there. A date with no time is now read as local midnight.

**Verified** against the development stack and its existing data: V3 and V4
applied, every non-assistant got a trial, and the sync added the `admin` role
and user on the first start and skipped all six on the second. Signed in as
`admin`, landed on Accounts alone, ended the demo owner's subscription, then
signed in as that owner and saw the banner and a refused building with the
backend's reason. The Keycloak disable call was replayed against Keycloak 26.7:
a `PUT` of `{"enabled": false}` answers 204 and leaves email, names and roles
untouched.

**Known limitations**

- "Today" for a subscription is the backend's clock, UTC in the container, so a
  period runs out at midnight UTC rather than at the owner's own midnight.
- The administrator's list counts one owner at a time, a handful of queries
  each: fine for tens of customers, worth one grouped query before thousands.
- A write button stays on screen while an owner's data is read only; pressing
  it shows why, and the banner says so up front.

### BM-12 Themes: Classic, Magic and Ocean blue - DONE

**Built**: three themes, chosen from the sidebar or the gate and remembered in
the browser; Classic still follows the system's light or dark. Unit tests for
the theme service; an end to end spec choosing a theme in the app and on the
registration page and finding it kept after a reload.

**Decisions**

- *A theme is a set of tokens, not a stylesheet of its own.* Every colour the
  rail, the street, the toast, the focus ring and the logo used to hardcode is
  a token in `tokens.css`, and `themes.css` overrides them under
  `:root[data-theme]`, with radii, shadows and a texture. One stylesheet per
  theme would have repeated some 1,400 lines and fetched on every switch. The
  lit window keeps its meaning in all three: candlelight under the stars in
  Magic, noon sun over the harbour in Ocean blue. Neither new theme follows the
  system's light or dark, so Classic's dark block names the others to stay out
  of their way, and a fourth theme has to be added there too.
- *The theme is set before the first paint.* A one line script in `index.html`
  copies `bms.theme` from `localStorage` onto `<html>`, so a dark theme never
  flashes light. `ThemeService` owns the choice after that; a new browser starts
  on Classic.

**Verified** against the development stack: every screen at 1440 wide in light
and dark and at 390 on a phone, shot before and after the colours moved into
tokens and compared pixel by pixel. Classic came out identical but for the
switcher's own row and 2/255 of anti-aliasing noise on one select, which two
shots of the same build also show. Then the same screens in Magic and Ocean
blue, with the system set to light and to dark.

**Known limitations**: the sign in page and the invoice PDF stay Classic. The
sign in page is Keycloak's and cannot read our storage, and an invoice is a
document for the tenant.

### BM-5 Currencies - DONE

**Built**: each building keeps its books in EUR, XAF, XOF, USD, GBP or CHF (V5);
an invoice keeps the one it was issued in. `CurrencyIntegrationTest` covers a
building's currency reaching everything under it, an invoice keeping its own
after the building changes, whole francs on the line and on the PDF, and
reports keeping one total per currency. Frontend unit tests for the per
currency totals; an end to end spec for a building in CFA francs showing its
rent in whole francs.

**Decisions**

- *Currency belongs to the building, not the owner.* An owner may hold
  buildings in different countries, and an assistant may work for owners in
  different ones. Every response with an amount carries its building's
  currency, and the `money` pipe is given it. Totals are kept per currency, on
  the dashboard, in the profit and loss and under the expense list, and never
  added across: there are no exchange rates anywhere. A figure holding more
  than one currency is set a step smaller, because a rent roll in CFA francs
  runs to millions.
- *An invoice keeps the currency it was issued in.* It is copied from the
  building at creation and not updatable, so changing a building's currency
  relabels its rent, deposits and expenses, as the form warns, but never a
  document a tenant already has. Its lines round to the currency's own digits,
  none for CFA francs. The deployment wide `bms.invoice.currency` is gone.
- *The currency list is closed.* `CurrencyCode` and `CURRENCIES` in `models.ts`
  name the same six; an unknown code is a 400. Taking every ISO 4217 code would
  mean trusting each one renders on the PDF.

**Verified** against the development stack and its existing data: V5 took the
schema from v4 to v5 and every existing building and invoice came out in euros.
An owner with a Berlin building in euros and a Douala one in CFA francs saw
each figure on the dashboard and the profit and loss as one line per currency,
"FCFA 1,500,000" fitting beside euros at 1440 and 1100 wide, and the building
form in French showed "euro (EUR)" with the warning that changing it converts
nothing.

**Known limitations**: the list lives twice, `CurrencyCode` and `CURRENCIES`;
adding one means both, and a look at the invoice PDF.

### BM-16 The production stack - DONE

**Built**: `docker-compose.prod.yml`, one domain behind Caddy with Let's
Encrypt, Keycloak in production mode under `/auth`, secrets from
`.env.production`, nightly backups; `scripts/start-prod.sh`, `stop-prod.sh`; the
deployment guide (now `GO_LIVE.md` and `RESTORE.md`, BM-33).

**Decisions**

- *One realm definition, and the people are per environment.* The export keeps
  the realm, its roles, the client and the service account; the secret and the
  redirect URIs are `${NAME:default}` placeholders whose defaults are the
  development values, resolved by Keycloak on import and by `sync-realm.mjs`
  the same way (which refuses a placeholder with neither). The demo users moved
  to `users-demo.json`, production's administrator to `users-prod.json`,
  seeded from `KEYCLOAK_USERS_FILE`. A second realm file was rejected: two
  copies of the client and its mappers drift. The administrator must change
  their password at the first sign in through `requiredActions`; a credential
  marked `temporary` in a partial import is not enforced, which was found by
  signing in.
- *One domain, Keycloak under `/auth`.* Caddy sends `/api` straight to the
  backend rather than through nginx, which would overwrite `X-Forwarded-Proto`
  with its own `http`. The backend trusts forwarded headers
  (`SERVER_FORWARD_HEADERS_STRATEGY=framework`), so its cookies are Secure; it
  builds every redirect from `BMS_FRONTEND_BASE_URL` either way.
  Keycloak runs `start` with `KC_HTTP_RELATIVE_PATH=/auth`, which moves its
  health endpoint to `/auth/health` too. Its admin console is refused at the
  edge and bound to 127.0.0.1, reached over an SSH tunnel with
  `KC_HOSTNAME_ADMIN` pointing there.
- *Backups are dumps on the same host.* `pg_dump` of both databases on start and
  at 02:00 UTC, kept 14 days, written aside and moved into place so a partial
  file never looks complete. Getting them
  off the server is the operator's, and said so; both are restored together,
  because application records are keyed on Keycloak ids.

**Verified** on the production stack on this machine with
`BMS_DOMAIN=localhost`, where Caddy issues a certificate of its own: every
service healthy, only 80, 443 and Keycloak's console on 127.0.0.1 published,
HTTP redirected to HTTPS, the issuer `https://localhost/auth/realms/bms`, and
`/auth/admin`, the admin API and the master realm answering 404. In a browser
the demo owner was refused, the seeded administrator was made to choose a new
password on the themed page and landed on Accounts, and the session and forgery
token cookies came back Secure. A backup was taken, the application's users
deleted, both dumps restored, and the administrator signed in again with the
password chosen before the backup. The development stack still seeds its demo
users, on a fresh realm and on an existing one, and the end to end suite passes.

**Known limitations**

- The production stack builds its images on the server from a checkout: no
  registry and no tag to roll back to; going back is a `git checkout` and
  another start.
- No alerting: nothing reports a failed backup, a certificate Caddy could not
  renew or a service that keeps restarting; `docker compose ps` and the logs
  are the only view.
- The `bms-backend` client secret defaults to `bms-backend-secret` in the realm
  export and `application.yml`, for development (BM-24 made production refuse
  it).

### BM-17 A plan for a first, free pilot - DONE

**Built**: `docs/GO-LIVE-PART-1.md`, going live for about 10 EUR a month:
server, off-site backups, monitoring, legal pages and agreements, a rehearsal,
inviting pilot users and collecting their feedback. It lists what is missing
before real users arrive: email, brute force protection, legal pages, account
deletion and export, and the silent end of a trial. An analysis document; no
code changed. What it still asks for is in `PLAN.md`.

### BM-18 Adversary review - DONE

**Built**: `docs/ADVERSARY_REVIEW.md` (a folder until BM-33): a code read, then
attacks on a local production stack, torn down with its volumes afterwards.
Fourteen findings and a missing header; nothing fixed in the review itself.

**Measured**: one Critical, an account takeover through the assistant grant and
password reset that reached the administrator, confirmed live; deleting a
tenant, apartment or building destroyed its issued invoices; a sent invoice
could be walked back to draft and deleted; registration and the grant
enumerated accounts with no rate limit. Owner isolation, the edge and the
injection defences held.

**Decisions**: each finding became a ticket (BM-19 to BM-24), named in the
review's Status column.

### BM-19 An account carries its role, and an assistant its creator - DONE

Closes finding 1 of the adversary review.

**Decisions**: an owner could add any existing account as their assistant and
then reset its password, which handed them any other owner's account and,
through it, the administrator. The local record now keeps the account's role
(V6, set at creation and refreshed from the token) and, for an assistant, the
owner who created it. An owner or administrator can no longer be linked as an
assistant, and only the creator may reset an assistant's password. A shared
assistant is still linked by other owners, but only the creator holds the
reset. V7 then corrects V6: an account holding a subscription period is an
owner even if it was linked as someone's assistant, which is exactly the
takeover being closed; and deleting the owner who created an assistant clears
the creator instead of being refused.

**Verified** live against the production stack: granting another owner or the
administrator is now 422, resetting a password for an assistant one did not
create is 422, while creating an assistant and resetting one's own still work.
Four regression tests; backend 87.

### BM-20 Issued records outlive what they belong to - DONE

Closes finding 2.

**Decisions**: deleting a tenant, apartment or building used to cascade away its
invoices, sent and paid ones included, and a building its expenses, although
the profit and loss for tax is built from them. Such a delete is now refused
with a message saying why; a tenant who left is marked inactive instead. Draft
invoices were never issued and still go with their parent, deleted by the
service first. The foreign keys from `invoice` to `tenant` and `apartment`, and
from `expense` to `building`, are `on delete restrict` (V8), so the database
refuses the same delete whatever the code path. A cancelled invoice counts as
issued: its number was used. An apartment's expenses stay, unlinked.

**Verified**: nine integration tests, six of which fail against the old code
(`IssuedRecordsIntegrationTest`); backend 97.

### BM-21 Verified addresses, a hardened realm, rate limited sign ups - DONE

Closes findings 3, 4 and 6.

**Decisions**

- *Realm*: brute force protection (ten failures lock an account, longer each
  time, up to 15 minutes), a password policy (12 to 128 characters, not the
  username or email), and `verifyEmail`, carried to an existing realm by the
  sync. The policy also applies to imported users, so the demo passwords are
  now `owner-demo-pass` and so on.
- *Verification*: a self-registered owner is created unverified, and Keycloak
  itself stops their first sign in and emails the link; the backend sends no
  email. Owners an administrator creates and assistants an owner creates stay
  verified: someone who knows them typed the address. Opened in the same
  browser, the link finishes the sign in; opened on another device, Keycloak
  asks for one click and offers a way back to the application, the client's
  `baseUrl`.
- *Mail*: Mailpit catches everything in development and the end to end suite,
  which reads it through its API. Production needs an SMTP relay (`BMS_SMTP_*`)
  and will not start without one.
- *Password set atomically*: the account and its password are created in one
  Keycloak call, so a password the policy refuses leaves no account behind; our
  validation mirrors the policy.
- *Rate limit*: `POST /api/auth/register` allows 5 sign ups per client address
  per hour (`bms.registration.max-per-hour`), then 429. An interceptor, so the
  refusal is translated; the counts live in memory, one replica only.
- *Kept on purpose*: "An account already exists" stays, so a real user is told
  why; the rate limit makes harvesting emails through it slow.

**Verified** live on the development stack: sign up, sign in stops for
verification, the email arrives in Mailpit, the link finishes the sign in; ten
wrong passwords lock the account even against the right one. Backend 101,
frontend 58, end to end 13.

### BM-22 An invoice's status only moves forward - DONE

Closes finding 5.

**Decisions**: a draft may be sent or cancelled, a sent invoice paid or
cancelled, a paid one cancelled (a refund), and a cancelled one nothing. A sent
invoice used to be able to go back to draft, the one state that can be
deleted, so an issued invoice could vanish without a trace. Draft straight to
paid is refused too: an invoice is issued before it is paid. The table is
`InvoiceStatus.canBecome`; the interface already offered only the forward
moves.

**Verified**: a unit test checks all sixteen pairs and an integration test
replays the review's chain; both fail against the old code. Backend 104.

### BM-23 Suspension, assistants and role-less accounts - DONE

Closes findings 7, 8 and 9, with the behaviour decided first.

**Decisions**

- *Only the `owner` role makes an owner.* A missing role used to count as
  owning, for accounts made before roles existed; none exist now, and the
  fallback made any role-less principal, the backend's own service account
  included, an owner with a trial. A role-less account is now `NONE`: it owns
  nothing, gets no trial, and cannot be linked as an assistant. Managing
  assistants and starting a building need the role in `SecurityConfig` itself.
- *Suspension closes an owner's data to their assistants too.* The assignment
  queries skip suspended owners, so every screen loses them at once; `/api/me`
  still lists the delegation, with its status, so the assistant is told why. An
  expired subscription stays readable, not changeable.
- *A lapsed owner can still cut an assistant off.* Revoking, or narrowing
  permissions, only reduces risk, so neither needs a writable subscription;
  widening them, adding an assistant or resetting a password does.

**Verified**: `ReadOnlyIntegrationTest` encoded the two old rules; it now names
the revoke as the one write allowed while expired. Six new integration tests,
five failing against the old code. Backend 110, frontend 58.

### BM-24 The smaller hardening items - DONE

Closes findings 10 to 15.

**Decisions**

- *Only a bearer token excuses the forgery token.* Any `Authorization` header
  used to skip the CSRF check while a session cookie on the same request still
  authenticated it. Proved first: a session with `Authorization: Basic ...` and
  no token wrote a password (204). The header must now start `Bearer `, read
  case insensitively.
- *One account per email, ignoring case.* `V9__unique_email.sql` adds a unique
  index on `lower(email)`, since every lookup is `findByEmailIgnoreCase`. The
  migration fails on a database that already holds such a pair; none should,
  as Keycloak refuses duplicate emails.
- *No start with a known client secret.* `KeycloakProperties` refuses a blank
  secret, and the committed `bms-backend-secret` unless
  `BMS_KEYCLOAK_ALLOW_DEFAULT_SECRET=true`, which the development compose file
  and the integration tests set. The production compose file guards every use
  of a secret with `:?`, not only the first.
- *Changing a password needs the current one.* Checked by signing in with it
  through `bms-password-check`, a confidential client with direct access grants
  and nothing else, holding the same secret as `bms-backend` (one process holds
  both). The session that check opens is ended at once, and a wrong guess
  counts towards the lockout. Only `invalid_grant` is the user's mistake;
  `invalid_client` is logged as ours. The sync writes the client into an
  existing realm, and now only signs in as clients with a service account. For
  an account handed a password, the current one is the one it was handed.
- *The API holds an account to choosing its password.* `PasswordChangeInterceptor`
  refuses it everything but `/api/me` and `/api/auth/password`.
- *Bounded requests.* Money `@Digits(10, 2)`, quantity `@Digits(9, 3)`, size
  `@Digits(6, 2)`, matching their columns, so an oversized amount is a 400 and
  not a 500 (proved first). At most 50 invoice lines; a report spans less than
  a year from its start, a whole leap year included. Invoices and expenses come a page at a time as `PagedModel` (default
  50, at most 200), newest first, id as tie-breaker; `sort` is ignored, since
  it would reach the JPQL. Buildings, apartments and tenants stay whole lists:
  they fill dropdowns and are bounded by a portfolio. The expenses screen totals
  only the page on screen, and says so.
- *A strict Content-Security-Policy on the app.* nginx sends it with
  `index.html`, so development and production are the same; Keycloak's pages
  keep Keycloak's. The theme script is allowed by its hash. Angular's critical
  CSS inlining is off: it loads the stylesheet through an `onload` handler the
  policy blocks. `e2e/csp.spec.ts` fails on any violation, which is how a
  changed theme script with a stale hash would show.

**Verified**: `InputLimitsIntegrationTest` covers the amounts, the line cap, the
one year report and the paged lists with their size cap and ignored sort.

**Known limitations**: a deployment put together outside the production compose
file would still inherit the development client secret from the realm export.

### BM-28 Container logs - DONE

**Built**: `scripts/logs.sh`, `logs-windows.ps1` and `logs-prod.sh` follow or
save every service's logs; a Dozzle web viewer behind the `logs` compose
profile.

**Decisions**: logs are read where Docker keeps them. No log shipping and no
files written by the services: every container already logs to Docker, rotated
in production, so the scripts wrap `docker compose logs` (follow, or save to a
git-ignored `logs/`). Dozzle reads the same logs through the Docker socket,
behind the `logs` profile, off by default and switched on with
`COMPOSE_PROFILES=logs`, which Compose reads itself; `--viewer` starts it on
demand. It answers on localhost only, production reaching it over an SSH
tunnel, and shows only this stack's containers (`name=bms-` in development,
the `hausbuch` project label in production; a stray container stays hidden,
checked). Its container actions and shell stay off. A plain
`docker compose down` leaves a profile service running (checked), so the stop
scripts name the profile.

### BM-25 A landing page for visitors - DONE

**Built**: `/` for a visitor: what Hausbuch does, the free month, questions and
contact; anybody signed in goes past it into the app. Contacts are placeholders
in `features/home-content.ts`. Frontend unit tests for the quiet profile
request, the visitor guard and the landing page's headline, buttons and
contacts; `openSignIn` in `e2e/support.ts` is how a spec reaches the sign in
form now.

**Decisions**: whether anybody is signed in is only known by asking for
`/api/me`, and its 401 used to send the browser to Keycloak from the
interceptor. That request now carries `QUIET_UNAUTHORIZED`, so a refusal only
leaves nobody signed in; `authGuard` and the guards of the password and
suspended screens already called `signIn` themselves, so every screen still
asks for it. Every other request keeps the interceptor's sign in. `visitorGuard`
matches the landing page only while nobody is signed in, and the existing `''`
route behind it still redirects everybody else. A backend that is down
therefore shows the landing page. Sign out and a failed sign in, which return
to `/`, end there too. The page uses only what the CSP already allowed: the
street is the app's own facade, and the icons are inline.

**Verified** against a throwaway stack: a visitor at `/` sees the landing page
and not Keycloak, its free month buttons open the registration page, its sign
in button reaches Keycloak and comes back into the app, a deep link such as
`/buildings` still asks to sign in, somebody signed in who opens `/` lands on
their first screen, and signing out ends on the landing page. Looked at 1440 and
390 wide, light and dark, in every theme and both languages, with no horizontal
scroll at 390; the CSP spec now walks the landing page too.

**Known limitations**: `scripts/e2e.ps1` stops at its first `docker ps` under
Windows PowerShell 5.1, which drops the double quotes inside
`{{.Label "com.docker.compose.project"}}` ("function "com" not defined");
PowerShell 7 passes them. The steps were run by hand.

### BM-29 German - DONE

**Built**: German everywhere English and French are, addressed with "Sie":
every screen, API error, sign in page and invoice PDF. `LanguageIntegrationTest`
covers the three languages and `MessageBundleParityTest` the bundles' keys;
frontend tests for German detection, formats and a check that every translation
keeps the English `{placeholders}`.

**Decisions**

- *The system locale fallback is off.* English has no `messages_en`, so Spring
  looked for the server's own language next. Once `messages_de` existed, every
  English request on a German machine was answered in German, which the
  language tests caught on the development machine.
  `spring.messages.fallback-to-system-locale: false` makes English the base
  bundle wherever the server runs.
- *One list of languages in the backend.* `LocaleConfig.SUPPORTED` decides both
  `Accept-Language` and which `ui_locales` reach Keycloak; the second, hand kept
  list in `LocalizedAuthorizationRequestResolver` is gone.
- *Each language picks its PDF date format.* `invoice.datePattern` is a
  message: `dd/MM/yyyy` in English and French, `dd.MM.yyyy` in German.
  `ofLocalizedDate` would have turned English month first.
- *Bundle parity is tested*, as the compiler already does for the frontend.
- German says "Sie", like the French "vous". The landing page's last question
  names all three languages.

**Verified** against a throwaway stack: a German browser lands on a German
landing page and registration page, its sign in button opens Keycloak's page in
German with our own "Hier registrieren" link, the signed in app switches to
German and back, and an invoice created in German downloads with German wording,
dotted dates and its umlauts intact. Looked at 1440 and 390 wide.

**Bug found**: a third language button pushed the sidebar footer past the rail
(measured: "Se déconnecter" 40px over, "Abmelden" 7px); it now wraps.

**Known limitations**: adding a language is a frontend dictionary and its entry
in `core/i18n.ts`, a `messages_xx.properties` with `invoice.datePattern`, a
locale in `LocaleConfig.SUPPORTED`, the realm's `supportedLocales`, `locales=`
in the theme's `theme.properties` and a theme `messages_xx.properties`, and the
language's tests.

### BM-31 The administrator's metrics - DONE

**Built**: the **Metrics** screen: active users, sign ins, owners by
subscription, sign ups and trial conversions, what owners create most, API
traffic, errors and the busiest and slowest routes, over 7, 30, 90 or 365 days,
in Chart.js. V10: `user_activity`, `api_stat_daily`. `MetricsIntegrationTest`
covers who may read them, the range, counting per UTC day, owners by status and
a conversion, active users by role, sign ins, request counts by route pattern
and status (refusals and invented methods included) and the 13 month purge.
Frontend tests for the chart configuration and the metrics' mapping, plain
functions, since jsdom has no canvas.

**Decisions**

- *Active means any request that day, not a sign in.* A session lasts days.
  `user_activity` holds one row per user and day (user, role, sign ins), written
  at most once a day per user thanks to an in-memory note of who was seen; rows
  older than 13 months are deleted at 03:15 UTC. Sign ins are counted in
  `LoginSuccessHandler`, which also provisions the user, since the callback never
  reaches the provisioning filter. A bearer token client is active but never
  signs in here.
- *Requests are counted in memory and added once a minute* and at shutdown
  (`api_stat_daily`, by route pattern and status, no user). A write per request
  would put a round trip on every call. Totals are added, not replaced, so two
  instances can share the table. The filter runs before security, so 401 and
  403 are counted; a request no controller matched is `UNMATCHED`, which keeps
  one row per route rather than per address. Only standard methods
  keep their name, anything else is `OTHER`: the review found that an invented
  method overflowed the column and failed the minute's flush, and random ones
  would have grown the counts in memory without end. A test sends three.
- *Days are UTC days*, the same span wherever the server runs. Owners by status
  use the subscription's own today, as the Accounts screen does.
- *A converted trial is an owner who had one and was later given any other
  period.* There is no payment record to tell paid from granted.
- *Chart.js, loaded only with the Metrics screen* (56 kB gzipped, nothing in the
  initial bundle), registering only the parts drawn. A canvas cannot read CSS
  variables, so the chart reads the theme's tokens and redraws on a theme,
  light/dark or language change. The four series colours are a validated
  categorical palette with its own dark steps, checked for colour blind
  separation against every theme's surface; two sit under 3:1 on light
  surfaces, so every chart has a legend and a table of its numbers. Statuses
  (4xx, 5xx) keep their own colours. "Most used" is a ranking of totals, not
  seven series over time.

**Verified** against a throwaway stack after the end to end suite had run
through it: the Metrics screen showed that traffic, the owners it had signed up
and their trials, in every theme at 1440 and 390 wide with no horizontal
scroll; the charts stopped drawing within half a second of loading; switching
the period fetched the new range; no CSP violation was logged.

**Known limitations**: counts held in memory are lost if the backend dies, at
most a minute's worth; a role change in the middle of a day keeps the day's
first role in `user_activity`.

### BM-26 Signed invoices - DONE

**Built**: an issued invoice's PDF carries a PAdES signature by the application
and a line saying so. `PdfSignerTest` signs a PDF and verifies it with
BouncyCastle, finds an altered copy no longer verifies, and checks both
revisions end in a cross-reference table; `SigningKeyTest` and
`SigningPropertiesTest` cover the keystore, the development certificate and the
startup refusals; `InvoiceSignatureIntegrationTest` covers a draft left
unsigned, a sent, paid or cancelled invoice signed, and the signature line in
all three languages. `support/Pdfs` reads a PDF's words and signatures. An end
to end spec downloads a newly registered owner's invoice unsigned as a draft
and signed once sent; `registerOwner` in `e2e/support.ts` makes that owner.

**Decisions**

- *A PAdES baseline B signature inside the PDF*, not a verification code printed
  on it: any PDF reader can check it offline, and an edit after signing shows.
  The CMS carries the signing certificate's hash and no signing time of its own;
  the time is the signature dictionary's.
- *Sent, paid and cancelled invoices are signed; drafts are not.* A draft may
  still change and should not pass for the real thing.
- *Signed at every download*, not once and stored. Nothing about an issued
  invoice can change, so a fresh signature says the same thing, and a new key
  applies to every invoice at once. The date on the line is the download's.
- *The key is a PKCS12 keystore*, mounted as a compose secret in production.
  Without one only a development machine starts
  (`BMS_SIGNING_ALLOW_SELF_SIGNED`), with a certificate it makes at every start:
  the same guard as the Keycloak client secret.

**Bug found**: openhtmltopdf writes a cross-reference stream, which does not
list itself, and PDFBox numbered the signature's objects from the highest one
listed, so the update reused the stream's number; pyHanko refused the file.
**The PDF is saved again with a classic cross-reference table before signing.**

**Verified** against the development stack: a newly registered owner's draft
downloaded unsigned, and once sent it downloaded signed. pyHanko read that file
in strict mode and found the signature intact and valid over the entire file,
`ETSI.CAdES.detached` with SHA-256, untrusted only because the development
certificate is self-signed. Its first page, rendered with PyMuPDF, shows the
signature line under the payment terms. A keystore made with the `openssl`
steps in `GO_LIVE.md` was read back by Java as a private key entry.

**Known limitations**: a self-signed certificate proves nothing to a tenant:
readers show the signature as valid but its signer as unknown. Production wants
a document signing certificate from a certificate authority on Adobe's Approved
Trust List. The development certificate changes at every start, so a PDF
downloaded before a restart verifies against one nobody has any more. No
trusted timestamp (PAdES B-T) and no long term validation data: both need an
outside timestamp authority, and without them a signature is only as good as
its certificate's validity on the day it is checked.

### BM-30 The administrator's announcements - DONE

**Built**: the **Announcements** screen: an information or a warning, in English
with optional French and German, shown above every screen to everybody signed
in between two date-times; each user can dismiss one until it is next edited
(V11). `AnnouncementIntegrationTest` covers who may manage and read them, only
those showing now being read, a blank translation stored as none, an edit
changing `updatedAt`, deleting, and the refusals for a window running backwards
and a missing English text. Frontend tests for the language with its English
fallback, the dismissal key, an announcement's phase and the round trip through
a `datetime-local` field.

**Decisions**

- *Its own endpoint, asked every five minutes*, not a field of `/api/me`, which
  is read once per session: a maintenance notice published at noon would never
  reach somebody who signed in that morning. The administrator's screen asks at
  once after every change. The refresh is a background request
  (`QUIET_UNAUTHORIZED`), so a lapsed session does not pull anybody to the sign
  in page mid-sentence; their next action will.
- *All three texts travel together* and the browser picks one, so switching
  language changes the banner without asking again. English is required; a
  blank translation is stored as none and falls back to it.
- *Dismissed per browser, per version.* Closing one stores `id@updatedAt` in
  `localStorage`, which an edit changes. Only keys of what is still showing are
  kept. `AnnouncementsFeed` starts and stops with the signed in shell, so
  nothing is asked after signing out.
- *Signed in users only.* The landing, registration and sign in pages show none,
  so nothing about the service is readable without an account.
- *Instants, not days.* From `starts_at` to just before `ends_at`, entered in
  the administrator's time zone and stored in UTC; the database refuses one
  that ends before, or as, it starts.
- *Deleted for good*, unlike issued records: an announcement belongs to no
  owner's books.

**Verified** against a throwaway stack: an administrator published a warning
with a French translation, saw it at once, and a newly registered owner found it
above their portfolio, in French after switching language and in English after
switching back, then dismissed it and found it still gone after a reload. The
screen and the banners were looked at 1440 wide in Classic light and dark and in
German, and 390 wide in Magic in French and in Ocean blue, with no horizontal
scroll. The suites then held 167 backend tests, 93 frontend unit tests and 27
end to end tests in 12 specs.

**Known limitations**

- An announcement can reach a user up to five minutes after it starts, or stay
  up to five minutes after it ends. Every open tab adds one small request per
  five minutes to the API traffic. Nobody is told by email, and there is no
  preview.
- Native `<input type="date">` and `datetime-local` follow the browser's own
  locale, not the app's, so a date field can show a different separator from
  the table beside it.

### BM-32 Refactoring study - DONE

**Built**: `docs/REFACTORING.md`: eight phases, one ticket each, to the
documentation format, API versioning, error envelope, Angular layout, CI and
operations of A-Shop and HMS, and a phone app. No code changed.

**Decisions**

- *A document only.* Each phase becomes its own ticket, so a change of format,
  of every API path or of every error never lands in one pull request.
- *HMS wins where A-Shop and HMS differ*: it is A-Shop's format refined.
- *Java, Keycloak, Flyway and the package per feature stay*, the siblings'
  rules translated to them (section 4 of the plan). Moving identity to the
  siblings' own tokens would mean migrating every account and losing the login
  theme, for no gain this project needs.
- *Adopted*: the API versioned by URL, the `{"error": {"code"}}` envelope
  translated by the client, one `### BM-nn` section per ticket here, and a last
  phase for a Flutter app.
- *Docs first.* Phase 1 changes only documents, so every later phase has a
  `CONVENTIONS.md` to update and a ticket section to append. Alternatives were
  code first with the docs rewritten last, or area by area.
- *Review findings are recorded, not applied*: section 8 of the plan, where a
  finding contradicts a step, wins.

**Verified**: every figure the plan quotes about this repository (the 11
controller mappings, the 23 frontend and 276 test `/api` literals, the 40 error
keys, the 75 decisions, the 13 tables, the image tags, the branch and commit
names) was measured with the commands in its appendix, and every statement
about A-Shop and HMS was read in their repositories at the commits it names.

### BM-33 The documentation format of A-Shop and HMS - DONE

Phase 1 of `REFACTORING.md`: documents only, no code changed, so every later
phase has a `CONVENTIONS.md` to update and a section here to append.

**Decisions** (put to the user first)

- *The product name in titles*: "BMS - Hausbuch", the code's id and the name
  users see, mirroring "HMS - Hotel Management System". Alternatives: "BMS -
  Building Management System", or "Hausbuch" alone.
- *Sections in merge order*, as HMS, so each builds only on what came before
  (BM-14 before BM-12 and BM-5). Alternative: by ticket number.
- *Comments that named `DEPLOYMENT.md`* in the production compose file, its
  example settings, `backup.sh`, `start-prod.sh` and `logs-prod.sh` now name
  `GO_LIVE.md` or `RESTORE.md`: comment-only edits. Alternative: leave them for
  phase 6.
- *The ER diagram gained `user_activity` and `api_stat_daily`* (BM-31), and now
  matches the eleven migrations: V6's role and creator, V8's restrict rules,
  V9's email index. Alternative: leave that to BM-39.
- *One commit per step of the plan*, each checked before the next; the renames
  are commits of their own, so `git log --follow` keeps the history.
- Per the plan's review findings: the README stays, in HMS's sections (#8);
  `BACKEND_ARCHITECTURE.md` section 5 records the siblings' list contract as
  the target (#11); BM-32 reads "Refactoring study" here (#13).

**Built**

- `CLAUDE.md` (61 lines to 50) in HMS's shape, importing `@docs/CONVENTIONS.md`.
- `docs/CONVENTIONS.md`: 64 rules under Process, Backend, Frontend and Tooling,
  each `**Rule.** Why. (BM-nn, path::Symbol)`, from the 76 "Deliberate
  decisions" and the siblings' Process rules. The decisions with no ticket were
  attributed by the commit that first wrote them (`git log -S`); three came from
  commits without an id, attributed to the pull request that merged them.
- This file (980 lines to one section per ticket): the table rows, "For BM-nn"
  passages, decisions, test notes and rough edges moved into their ticket;
  BM-1, BM-6, BM-17 and BM-18, which had no passage, filled from their commits.
- `docs/BACKEND_ARCHITECTURE.md` in HMS's numbering, for Java, with Keycloak
  under Identity (the README's "How access works" moved there).
- `docs/DIAGRAMS.md` (`git mv` of `ARCHITECTURE_DIAGRAMS.md`), the 18 sections
  regrouped under HMS's seven, a CI diagram added, ER relations written
  `PARENT ||--o{ CHILD : fk_column`, the "section N" references named.
- `docs/PLAN.md`, `docs/RELEASE_NOTES.md` (`## Unreleased`, `## v1.0.0`, 11
  migrations), `docs/GO_LIVE.md` and `docs/RESTORE.md` (from `DEPLOYMENT.md`,
  deleted), `docs/ADVERSARY_REVIEW.md` (`git mv` of the folder's README) with a
  Status column naming BM-19 to BM-24, and the missing CSP as finding 15.

**Verified**

- Every `BM-nn` of the old status file is in the new one (`grep -o 'BM-[0-9]*'
  | sort -u`, old against new: none missing), every ticket in `git log` has a
  section, and none is empty.
- Every rule in `CONVENTIONS.md` names a ticket and a file that exists, and its
  symbol is in that file: a script checked all 64; run before `RELEASE_NOTES.md`
  existed, it failed on that one rule.
- Every old decision, rough edge and "not built" bullet was looked for in the
  new documents by its code spans or its words; the ones the script could not
  match were reworded, and each was found by hand.
- No link names a renamed file (`grep -rn ARCHITECTURE_DIAGRAMS`,
  `DEPLOYMENT.md`, `ADVERSARY_REVIEW/`): the mentions left are history ("was",
  "now") and `REFACTORING.md`'s own plan. Every relative Markdown link resolves.
- A new session loads `CONVENTIONS.md`: `claude -p` with no tools quoted its
  first Process rule word for word.
- The 14 foreign keys of the migrations are the 14 relations drawn; the
  diagrams were not rendered locally (the Mermaid CLI's browser was not run),
  and are checked by GitHub's rendering on the pull request.

**Review**: three reviewers read the change, for accuracy against the code, for
fidelity to the old status file, and for the format against HMS and the
ticket. Fixed from it: the delete rules (an expense refuses only its building's
delete), the registration POST's exemption from the forgery token, every
public path, the theme blocks' real files (`tokens.css`, `metrics.css`),
`X-Frame-Options` on the app's pages only, 168 tests; the test inventory, the
V9 upgrade hazard, BM-16's operations facts and some twenty rationales the
rewrite had condensed away, put back in their sections; the one ER relation
drawn `||--|{`, the release heading's date, and the first line of
`RESTORE.md`'s log (BM-16's laptop restore, where the plan had it start empty).
Left: the ER entities stay upper case, unlike HMS's lower case table names.

**Known limitations**

- `DIAGRAMS.md` and the rules are still kept by hand until BM-39's tests.
- BM-7, BM-9, BM-10 and BM-15 are open in Jira with nothing merged; `PLAN.md`
  maps them.

### BM-34 Process and CI in the siblings' shape - DONE

Phase 2 of `REFACTORING.md`: the branch and commit names, one pinned `ci.yml`
with a Docker stack job, Dependabot, and every image pinned by digest. Done in
the order of review finding #12: `--wait` and the health endpoints first, so
the Docker job has something to wait for.

**Decisions** (put to the user first)

- *nginx moves to the stable series, 1.30.8*, from 1.27 (an old mainline), as
  HMS; Dependabot proposes its patches only. Alternative: the newest 1.27.
- *Production starts with `--wait` too*, with the frontend's healthcheck in
  `docker-compose.prod.yml`; BM-38's `prod.sh` keeps it. Alternative: leave
  production to BM-38.
- *The Testcontainers image is pinned* to the compose files' Postgres and
  moved by hand. Alternative: leave it floating.
- *HMS's job names*: Backend, Frontend, End-to-end, Docker stack. Alternative:
  today's names plus the new job.
- *Keycloak 26.8.2 is kept, with the `kc-admin-api` scope* (see Bugs).
  Alternative: pin 26.7.3 and move later. The scope is optional on
  `bms-backend` and asked for by the client credentials request only, so a
  user's token never carries the admin API's audience (a default scope would
  have put it in every token).
- *Each image pinned at the newest release of its current series*: Postgres
  18.7, Caddy 2.11.9, Keycloak 26.8.2, node 24.23.0, nginx 1.30.8, mailpit
  1.34.1, Dozzle 11.6.1, Maven 3.9.16, Temurin 25.0.5. Dependabot never
  proposes a Postgres major: a new major does not open the old data directory.
- The env example keeps its name, `.env.production.example`; BM-38 renames it
  and updates `ci.yml` with it.

**Built**

- `frontend/nginx.conf.template`: `location = /health`. Healthchecks for the
  development backend (`/actuator/health`) and both frontends (`wget` at
  `127.0.0.1`). The four start scripts run `up -d --build --wait`; they also
  print the demo users' real passwords (`owner-demo-pass`, not `owner`).
- `.github/workflows/ci.yml` (`git mv` of `e2e.yml`, named "CI"): read-only
  token, superseded pull request runs cancelled, every action pinned by commit
  with its release, the frontend's production build, and the Docker stack job:
  start, three health URLs, stop, no `bms-` container left, `shellcheck`, the
  production compose file resolved on the example with dummy secrets,
  `caddy validate` on the image the production compose names.
- `.github/dependabot.yml`: maven, npm, github-actions, docker (both
  Dockerfiles), docker-compose; weekly, one group each.
- Every image in both compose files, both Dockerfiles and
  `AbstractIntegrationTest` as `version@digest` (Testcontainers by digest
  alone).
- `KeycloakAdminClient.accessToken` asks for `scope=kc-admin-api`;
  `realm-bms.json` makes the scope optional on `bms-backend`.
- CONVENTIONS: the naming rule (Process), the pinning, `--wait` and CI rules
  (Tooling), the admin API scope (Identity). `DIAGRAMS.md` section 1: the CI
  diagram with four jobs and Dependabot, the start scripts' wait. README,
  `GO_LIVE.md` and `RELEASE_NOTES.md` follow.

**Verified**

- `--wait` with a one-shot service: a throwaway compose file showed an
  exit-0 service does not fail it, and a service with no healthcheck counts
  as ready as soon as it runs, which is why the backend and frontend needed
  one. The development stack came up healthy and the three URLs answered.
  Bite-check: a backend healthcheck that cannot pass makes `start-mac.sh` exit
  1 with "container bms-backend is unhealthy". After the stop script, no `bms-`
  container is left.
- `caddy validate` passes on the Caddyfile and fails on a broken one
  ("unrecognized directive: reverse_proxie"). The production compose file
  resolves with the eight blank secrets given; it does not need
  `secrets/signing.p12`. `shellcheck scripts/*.sh` is clean. The frontend's
  production build has no budget warning (413 kB initial).
- Every digest is the tag's multi-arch index (`docker buildx imagetools
  inspect`); Caddy's and nginx's match HMS's pins. Keycloak's `keycloak.v2`
  `login.ftl`, which the sign in theme copies, is identical in 26.7.3 and
  26.8.2.
- The `kc-admin-api` fix: the same token got 200 from 26.7.3 and 401 from
  26.8.2, and the Host header made no difference. With the scope assigned, the
  token gains the audience `http://localhost:8081/admin/realms/bms` and gets
  200. A realm created before the change takes the scope from `keycloak-sync`
  on start (sign up answered 201). `theServiceAccountAsksForTheAdminApiAudience`
  is bite-checked: it fails with the scope line removed.
- CI on the pull request: the four jobs green on the first run. Bite-check in
  CI: a commit breaking the Caddyfile (`reverse_proxie`) failed the Docker
  stack job at "Caddy accepts its configuration" alone, every other step
  green; the next commit reverts it.
- Suites: backend 168 (`mvn test`, in the pinned Maven image, as this machine
  has no JDK), frontend unit 93, end to end 27. No screen changed, so there
  was no walk in a browser; the end to end suite signs in through the 26.8.2
  sign in page.

**Bugs found**

- *Keycloak 26.8.2 answered every admin call with 401*: signing up, adding an
  owner and adding an assistant failed (7 end to end specs). 26.8.2's admin
  API checks the token's audience, which only the new `kc-admin-api` client
  scope adds; Keycloak gives it to its own clients on upgrade, not to ours.
- *Testcontainers refused `postgres:18.7-alpine@sha256:...`*: it reads the
  tag as part of the image name, which then is no substitute for `postgres`.
  Pinned by digest alone.
- *This machine's `node_modules` held Windows' esbuild*; `npm ci` restored it.

**Review**: three reviewers, for correctness, conventions and simplicity. None
found a bug. From the simplicity review: the timeout comment above `jobs:`
reworded, and the scope test calls `resetPassword` like its neighbour. Left:
the Playwright cache's two install steps (from the CI timeouts fix), the
dev/prod healthcheck timings, and `scripts/e2e.sh`'s own wait loop, which
`--wait` could replace (a follow-up).

**Known limitations**

- `.github/modernize/` was never tracked (its own `.gitignore` is `**/*`), so
  there was nothing to remove in git; a local copy is deleted by hand.
- Branch protection is changed by hand in GitHub to require the four new job
  names.

### BM-35 The API versioned by URL - DONE

Phase 3 of `REFACTORING.md`, with review findings #1 to #5 applied: the API is
served at `/api/{version}`, `v1` by default, and moving to a new version is a
setting, `API_VERSION`, not a code change.

**Decisions** (put to the user first)

- *The sign in flow moves under the version too* (`/api/v1/auth/login`,
  `/callback`, `/logout`), so one prefix covers everything the backend
  answers. Alternative: keep it at `/api/auth` as not part of the data API.
- *The signed PDF metric matches the route's end*, `like
  '%/invoices/{id}/pdf'`, so it counts every version and the days stored
  before. Alternative: a Flyway migration rewriting the stored routes, which
  writes `v1` down. The Metrics screen's routes table shows the old and the
  new path side by side until the old rows age out.
- *HMS's `scripts/ng.mjs`* turns `API_VERSION` into the esbuild define, since
  `angular.json` holds only a literal. Alternative: a fixed define there.
- The realm's redirect URI is `/api/${API_VERSION:v1}/auth/callback/*`, so it
  follows the setting too, given to `keycloak-sync` and production's first
  import.

**Built**

- `config/ApiVersion` (`bms.api.version: ${BMS_API_VERSION:v1}`), `prefix()`
  and `path()`. `WebConfig.configurePathMatch` prefixes `com.bms`
  `@RestController`s only; the 21 mappings (11 class-level, 10 method-level in
  `ApartmentController` and `TenantController`) lose `/api`.
- `SecurityConfig` (public paths, role rules, the register CSRF exemption,
  sign in, callback, sign out), `KeycloakClientConfig`'s redirect URI and
  `WebConfig`'s interceptor patterns are built from `ApiVersion`.
  `RequestStatsFilter` and `UserProvisioningFilter` still test `/api/`.
- Tests: `support/Api.path`, the 260 literals rewritten in a mechanical commit
  of their own (green before the prefix moved); `ApiVersionIntegrationTest`
  and `ApiVersionSettingIntegrationTest` (`v2`: the API, the sign in redirect
  and a role rule move with the setting; the old paths are 404).
- Frontend: `core/api.ts::API` from the `BMS_API_VERSION` define, the 46 URLs
  and `auth.ts`'s sign in and sign out built on it; `npm start`, `build` and
  `watch` go through `scripts/ng.mjs`. `e2e/support.ts::API` reads
  `API_VERSION`, for the two specs that call the API directly.
- `frontend/Dockerfile` `ARG API_VERSION`; both compose files give one
  `API_VERSION` to the frontend build, the backend (`BMS_API_VERSION`) and
  `keycloak-sync`; `.env.production.example` names it.
- Docs: `BACKEND_ARCHITECTURE.md` section 2 (routes there are now written
  after the prefix), two CONVENTIONS rules, `CLAUDE.md`, `DIAGRAMS.md`'s
  paths, `RELEASE_NOTES.md`, `PLAN.md`.

**Verified**

- `grep -rn "/api" backend/src frontend/src` finds `ApiVersion`, the two
  `startsWith` filters, comments, imports of `./api`, `API`'s own line and its
  spec, and `ApiVersionIntegrationTest`'s check that `/api/me` is gone.
- `/v3/api-docs` answers 200 and `/swagger-ui.html` redirects, in a test and
  on the stack.
- The whole stack built with `API_VERSION=v2`: the end to end suite (27)
  passed against it, sign in, sign out and registration included, and the
  served bundle calls `/api/v2`. `ng serve` takes the define too.
- Bite-check: the metrics query with the old `route = '/api/invoices/{id}/pdf'`
  makes `aDownloadedInvoiceIsCountedAsAPdf` read 0.
- The production compose file resolves on the example with `v1` in all four
  places. The production build has no budget warning (413 kB initial).
- Suites: backend 184, frontend unit 94, end to end 27 (on `v1` and on `v2`).
  No screen changed, so there was no walk in a browser.

**Bugs found**: none in the code. The first `redirect_uri` assertions assumed
an encoded parameter; Spring sends it as is.

**Review**: three reviewers, for bugs, conventions and simplicity. No bug.
Taken: `config/` counts 15 classes, `apiVersion` is no longer exported,
production's first realm import gets `API_VERSION`. Left: the comment prose
on `ApiVersion` and `api.ts`, and the `v1` in `support/Api.java`, which
mirrors `application.yml`'s default.

**Known limitations**

- A phone client calling `/api/...` must add `/v1` (`RELEASE_NOTES.md`).
- One version is served at a time; two side by side would be Spring's
  `configureApiVersioning`, not needed yet.

### BM-36 One error envelope with stable codes - DONE

Phase 4 of `REFACTORING.md`, with review findings #6 and #7 applied: every
refusal is `{"error": {"code", "message", ...extras}}`, as in A-Shop and HMS.
The code is a stable contract the client words; the message is English, for
developers. This replaces `ProblemDetail` with a server-translated `detail`.

**Decisions** (put to the user first)

- *One `ErrorCode` enum* holds every code with its status and English message;
  `ApiException(ErrorCode, extras)` replaces the five localized exceptions.
  The ticket's `ApiException(status, code, extras)` is the same three things,
  with status and code kept together so they cannot disagree. Alternative:
  thin subclasses per status, the code a string at each of ~45 throw sites.
- *Values travel as named extras* (`id`, `email`, `label`, `permission`)
  beside the code, and the client's texts interpolate them. Alternative: drop
  the values from the texts.
- *The client's code list is a committed file*, `i18n/error-codes.json`, kept
  equal to the enum by a backend test. Alternative: generate it in CI, which
  chains the jobs and makes a local `npm test` need a backend run first.
- *E4.4, every list a page*, stays its own ticket, BM-41, although `PLAN.md`
  suggested folding it in here; this change already touches every screen.
- Mine, not asked: the not-found texts lose the id (a UUID helps no reader),
  and `invoice_lines_required` loses the invoice type (the form shows it, and a
  translated value stored at error time would not follow a language switch).

**Built**

- `common/exception/`: `ErrorCode` (40 codes from the `error.*` keys, plus
  the framework's: `bad_request`, `not_signed_in`, `forbidden`, `not_found`,
  `method_not_allowed`, `not_acceptable`, `payload_too_large`,
  `unsupported_media_type`, `validation_error`, `internal_error`,
  `service_unavailable`; 50 in all), `ApiException`, `ErrorEnvelope`,
  `ErrorEnvelopeWriter`. `ApiExceptionHandler` extends
  `ResponseEntityExceptionHandler`: `handleExceptionInternal` keeps Spring's
  status and headers (`Allow` on a 405) and picks the code by status; bean
  validation is `422 validation_error` with HMS's `fields` (`loc`, `msg`,
  `type`); anything else is a logged `500 internal_error`.
- `SecurityConfig`: a 401 entry point (the bearer one, for `WWW-Authenticate`,
  then the envelope) for the session and the resource server, and a 403
  access denied handler. `RegistrationRateLimit` sets `Retry-After`.
- The `error.*` keys left the three bundles; `MessageBundleParityTest` guards
  the invoice wording that remains.
- Tests: `support/Refusals.assertRefused(result, status, code)`, used by all
  ~80 refusal checks (a mechanical rewrite; each code read back from a run);
  `ErrorEnvelopeTest`, one case per row of `BACKEND_ARCHITECTURE.md` section
  4; `ErrorCodesFileTest`. `LanguageIntegrationTest` now checks a refusal is
  the same in every language; its PDF checks stay.
- Frontend: `core/api-error.ts` from HMS, plus `refusal(failure, fallback,
  values)`; the `refusal` pipe. The 19 `error?.detail ?? translate(...)` sites
  store a `Refusal` (key and values), so a message follows a language switch.
  `errors.<code>` in en, fr, de; `error-codes.spec.ts`.
- Playwright: the duplicate sign up read in three languages; an owner adding
  themself as an assistant, in three; an invoice deleted meanwhile, in three;
  a German owner told "Das Gebäude wurde nicht gefunden." `support.ts` gains
  `switchLanguage` and `callApi`.
- Docs: `BACKEND_ARCHITECTURE.md` section 4 (HMS's `Raised | Answer` table),
  CONVENTIONS (an Errors section, and rules for tests and the client),
  `DIAGRAMS.md` (the failure flow redrawn, codes in the sequences), README,
  `RELEASE_NOTES.md`, `PLAN.md`.

**Verified**

- Bite-checks: without `extends ResponseEntityExceptionHandler` the 405, 400,
  404 and 422 cases of `ErrorEnvelopeTest` answer 500; `ErrorCodesFileTest`
  fails with a code missing from the JSON; `error-codes.spec.ts` fails in each
  language with a key missing (the type check fails first when only English
  loses it).
- Over the wire on the stack: signed out, `GET /api/v1/buildings` answers 401
  `not_signed_in` with a body (it was empty), and `DELETE` 403 `forbidden`
  (the forgery token is checked first). The signed in 405 with `Allow` is
  `ErrorEnvelopeTest`'s.
- Walk: Claude in Chrome was not connected, so the walk ran in Playwright's
  Chromium with screenshots read back: the assistant refusal at 1440 and 390,
  light and dark, Classic, Magic and Ocean blue, English, French and German
  (36 views), the sentence right in each; no request left the origin but the
  Keycloak sign in.
- Production build without a budget warning (427 kB initial).
- Suites: backend 181, frontend unit 105, end to end 30.

**Bugs found**: none in the code. My first scripted rewrite of the screens
changed `editingId`'s type instead of `error`'s; the type check caught it.

**Review**: three reviewers, for bugs, conventions and simplicity. No bug.
Taken: the stale "translated" wording in CONVENTIONS, `BACKEND_ARCHITECTURE.md`
and `SuspensionInterceptor`; `answer(ErrorCode)` for the three empty calls; the
writer named `errorWriter`; `Refusals`' import order; the untested
`AccessDeniedException` handler removed (no method security is used). Left:
`apiErrorCode`, `isInvalidField` and `apiErrorDetail` are used only by their
spec, kept because the ticket copies HMS's helper whole for the screens and
the phone app to come; `BY_STATUS` repeats seven status pairs of `ErrorCode`,
kept as plainer than a filtered lookup.

**Known limitations**

- A refusal raised in a servlet filter (`UserProvisioningFilter`) bypasses the
  advice and is not in the envelope.
- Method security, if added, needs an `AccessDeniedException` handler, or its
  refusal becomes a 500.
- Spring Security 7's bearer entry point names RFC 9728 metadata,
  `/.well-known/oauth-protected-resource`, which nginx does not proxy.
- A phone client reads `error.code` instead of `detail` (`RELEASE_NOTES.md`).

### BM-41 Every list a page - DONE

`PLAN.md` E4.4 and `REFACTORING.md` finding #11: every list the API answers
is a page in the siblings' contract, `{items, total, limit, offset}`, sorted
only by names the list allows. Split out of BM-36 to keep that change
reviewable. Before it, expenses and invoices were Spring `PagedModel`s with
`sort` ignored, and every other list returned every row.

**Decisions** (put to the user first)

- *A select, the dashboard and a facade still read every row*, a page of 200
  at a time (`readAll`), so the server never answers an unbounded list.
  Alternatives: one request of 200 (wrong past 200 rows, silently), or the
  dashboard's lots and counts moved into `/reports/summary` (out of scope).
- *A limit out of 1 to 200, or a negative offset, is 422 `validation_error`*,
  HMS's answer, its `loc` `["query", "limit"]`. Alternatives: clamp, as Spring
  did, or 400 `bad_request` without the field.
- *The pager shows the range, "51–100 of 123"*, as HMS's. Alternative: keep
  "Page 2 of 5".
- *Every list is a page but `GET /assistants/permissions`*, a fixed enum; the
  showing announcements and an account's periods are pages too.
- *Sort names are the answer's camelCase field names* (`-issueDate`), not the
  ticket's and HMS's snake_case (`-created_at`), since BMS's JSON is camelCase.
  Following that rule, `createdAt` is not offered: no answer carries it.
- *Binding*: a validated `@Valid PageQuery` record (the existing
  `MethodArgumentNotValidException` path) rather than a custom argument
  resolver; the client keeps `list()` returning every row and adds `page()`,
  so no select moved. Chosen between two designs, a minimal and a clean one.

**Built**

- `common/paging/`: `PageQuery` (validated, with defaults), `Sorting` (an
  allow-list per list, the `id` tiebreak, `invalid_sort` with `allowed`, and a
  comparator for a list sorted in memory), `OffsetPageable` (any offset;
  `PageRequest` starts only at a multiple of its size), `Paged` (from a Spring
  `Page`, or cut from a sorted list).
- Ten list routes take `@Valid PageQuery` and answer `Paged`. Each paged
  finder sits beside the ordered one the reports and the dashboard still use;
  the per-parent finders (`findByBuildingId`, `findByApartmentId`) became paged
  outright. The `order by` left the expense, invoice and showing announcement
  `@Query`s, since Spring Data appends the sort. Admin accounts are filtered,
  sorted and cut in memory, as their standing is worked out per owner.
  `spring.data.web.pageable.max-page-size` is gone, as nothing binds Spring's
  `Pageable` from a request any more.
- `ErrorCode.INVALID_SORT` (400), in `error-codes.json` and the three
  dictionaries. `ApiExceptionHandler` words a field error's `loc` as `body` or
  `query`, by where it was read.
- Frontend: `Page<T>` is the new shape; `core/api.ts` has `page()` per list,
  `list()` through `readAll`, and one `getPage`. `bms-pager` takes the page and
  an `offset` model, shows the range, hides on a single page and steps back
  from a page emptied by a delete. All eight list screens page their table; a
  filter resets the offset through `linkedSignal`. `pager.range` replaces
  `pager.position`.
- Tests: `PagingIntegrationTest` (the shape, any offset, past the end, the
  422s, `invalid_sort`, paging and sort for buildings, apartments, tenants,
  expenses, invoices and assistants, the same-day tiebreak, and
  `noRouteAnswersAWholeList` over every route); paging and sort for accounts
  and periods in `AdminAccountIntegrationTest`, for both announcement lists in
  `AnnouncementIntegrationTest`; `SortingTest`. The paging cases of
  `InputLimitsIntegrationTest` moved there. Frontend `pager.spec.ts`,
  `readAll` in `api.spec.ts`; Playwright `paging.spec.ts`, 51 buildings paged
  and all 51 in the apartments filter.

**Verified**

- Bite-checks: `OffsetPageable` rounding the offset down to a page start fails
  the any-offset test; the old `order by` put back in the expense search fails
  the sort test (`-amount` came out by date); a list route answering a bare
  list fails `noRouteAnswersAWholeList`; the pager's previous step without its
  floor, and the pager without its step-back, each fail their spec. Without
  the `id` tiebreak `SortingTest` fails, but the same-day integration test
  still passes: Postgres happened to return those rows in a steady order, so
  the unit test is the guard.
- Walk on the e2e stack in Playwright's Chromium, screenshots read back: an
  owner with 51 buildings, 52 apartments and 52 expenses; the buildings
  screen at 1440 and 390, light and dark, Classic, Magic and Ocean blue,
  English, French and German (36 views), the pager's range right in each; the
  dashboard counting all 51 buildings and 52 apartments; expenses' second
  page, "51–52 of 52", its total marked as the page's; the other list screens
  and the administrator's accounts and announcements. No request left the
  origin but the Keycloak sign in.
- Production build without a budget warning (428 kB initial).
- Suites: backend 195, frontend unit 112, end to end 31.

**Bugs found**: none in the code. My first `paging.spec.ts` counted 52
options for 51 buildings: `hasText` is a case-insensitive substring match,
and "All buildings" matched too; the spec now matches the names exactly.

**Review**: three reviewers, for bugs, conventions and simplicity. No bug, no
convention broken. Taken: the pager takes the page and owns the step-back (two
inputs and a line fewer per screen); one `getPage` for the ten page requests;
`Sorting.orders` and `PageQuery.DEFAULT_LIMIT` private; the comparator leaves
the tiebreak to its caller; one list of announcement sort names. Left:
`OffsetPageable`'s length, which is `Pageable`'s.

**Known limitations**

- `readAll` is sequential: an owner with thousands of apartments makes the
  dashboard ask a page of 200 at a time. Moving the dashboard's lots and
  counts into `/reports/summary` would end that.
- Admin accounts still cost a few queries per owner on every page, as the
  whole list did before; the standing would need a query of its own to page
  in the database.
- No screen offers a sort yet; the API takes one.
- An offset that is a page past the end answers an empty page with the true
  total, which the pager steps back from; an API client has to do the same.

### BM-37 The Angular client in HMS's layout - DONE

`REFACTORING.md` phase 5, with findings #9, #10 and #14: the client laid out as
HMS's, in many small commits, each leaving the app as the user knew it. Styles
are SCSS partials on tokens, `shared/` is gone into `core/`, one data module
per domain, one folder per page, page tests, `preboot.js`, and Playwright
projects by file name.

**Decisions** (put to the user first)

- *Every size a token now*, not colours only with sizes left for later: about
  280 sizes and 30 colours moved into `_tokens.scss` at their exact values.
  Space is a scale named by its pixel size (`--space-16: 16px`): with 25
  distinct steps, an ordinal scale would have read `--space-16` as 18px. What
  the scale does not cover is named for its role (`--measure`, `--dialog`,
  `--avatar`). Breakpoints are Sass variables in `_breakpoints.scss`, as a
  media query cannot read `var()`; HMS has no breakpoint to show the way.
  Alternatives: colours only and a follow-up ticket; role names only (about
  150 tokens, many alike).
- *Suites per commit, the end to end suite and the walk per step*: `npm test`,
  the production build and the lints after every commit; Playwright, the
  screenshot comparison and the walk after each of the eight steps.
  Alternative: everything after every commit, the ticket's letter.
- *Page specs for the eleven pages that read data*; the static ones have no
  list states. Alternative: a smoke spec for every page.
- *A list that fails to load now says so.* Eight list pages showed nothing at
  all when their read failed; only the dashboard, reports and metrics had an
  alert. A failed state with nothing to test was the choice between adding it
  (taken) and testing what was there with a ticket for the gap. The one change
  a user can see, and only when a read fails.
- *5b skipped*: the backend tidy-up stays a ticket of its own if wanted.
- *"Core never imports features" is `npm run lint:layers`*, a node script like
  the style checks, not a Vitest spec: a spec cannot read files without
  `@types/node`, a dependency not worth adding for one check.
- *`e2e:compose` replaces `e2e`*, as the name `scripts/e2e.sh` and `e2e.ps1`
  call. Every run in BMS is against the composed stack, so the two would have
  been the same command.

**Built**

- Styles: `src/styles.scss` uses the partials in the old order: `_tokens`,
  `_theme-magic`, `_theme-ocean` (one per theme, from `themes.css`), `_base`,
  `_shell`, `_components`, `_home`, `_metrics`; `inlineStyleLanguage: scss`.
  The chart hues moved from `metrics.css` into the tokens and Magic's theme.
- `npm run lint:styles`: HMS's `check-styles.mjs`, made to report every hit
  with its line and to skip comments; `check-contrast.mjs` with BMS's own
  pairs (ink on ground and surface, buttons, toasts, the rail, focus) in
  Classic, Classic dark, Magic and Ocean blue. Both in CI's Frontend job, with
  `npm run lint:layers`.
- `shared/` into `core/` with `git mv`; its `announcements.ts` became
  `announcement-banner.ts`, as `core/announcements.ts` is now the data module.
- `models.ts` and `api.ts` split into `core/buildings.ts`, `apartments.ts`,
  `tenants.ts`, `expenses.ts`, `invoices.ts`, `reports.ts`, `assistants.ts`,
  `me.ts`, `accounts.ts`, `announcements.ts` and `metrics.ts`, each its types
  and its `*Api`, the declarations moved unchanged. `AdminApi` became
  `AccountsApi` and `MetricsApi` (`get`), its announcement calls joined
  `AnnouncementsApi` (`page`, `create`, `update`, `remove`), `AuthApi` joined
  `auth.ts`. `core/api.ts` holds `API`; `core/paging.ts` the list contract.
- Seventeen pages into `features/<name>/<name>-page.ts` and `.html`, a commit
  each, largest first; their specs and helpers beside them. Landing keeps its
  empty inline template. No page had styles to move.
- `src/testing/page.ts` (HMS's, cut to a cookie session: `renderPage` signs in
  through a stub `MeApi`, `read`, `settled`, `UNAVAILABLE`, `pageOf`),
  `portfolio.ts` and `metrics.ts` fixtures, and eleven page specs. The metrics
  spec swaps the chart for a stub, as jsdom has no canvas or `matchMedia`.
- `public/preboot.js` sets `data-theme` and `<html lang>` as `theme.ts` and
  `i18n.ts` decide them; the inline script and its hash left `index.html` and
  the CSP, and nginx serves the file `no-cache`.
- Playwright: `desktop` and `mobile` (Pixel 5) projects by file name, the
  thirteen specs renamed `*.desktop.spec.ts` (thirteen, not twelve: BM-41 added
  `paging.spec.ts`), and `dashboard`, `invoices` and `tenants` on a phone: the
  rail a drawer, nothing scrolling sideways, a dialog within the screen.

**Measured**

- Step 1: the built CSS before and after the move differs in two
  declarations, both Sass's equivalent rewriting (`rgb(255 255 255 / .08)` as
  `rgba(255,255,255,.08)`, a `calc` inside `min` unwrapped).
- Production build without a budget warning: 431.6 kB initial (428 kB
  before); the stylesheet 36.1 kB (30.4 kB), as `var(--...)` is longer than
  the literal it replaced.

**Verified**

- Screenshots of every screen, as the owner and the administrator, at 1440
  and 390, in Classic light, Classic dark, Magic and Ocean blue (104 shots),
  taken before step 2 and compared pixel by pixel after the colour tokens, the
  size tokens, the page moves and at the end: identical but for Metrics, which
  counts the run's own requests, and a few dozen channel values on the
  invoices screen that move between runs of the same build (a button
  enabling as the tenants arrive). French and German read by eye at both
  widths. The new failed state seen in a browser, dark.
- Bite-checks: a page without its failed branch, and the dashboard without its
  loading line, each fail their spec; an import from `features/` in core fails
  `lint:layers`; the preboot test fails with `preboot.js` blocked.
- Suites: backend 195, frontend unit 144 (112 before), end to end 35 (32
  desktop, 3 mobile).

**Bug found**: none in the old code beyond the silent failed state above. The
review found one in mine: nginx cached `preboot.js` for a year with the hashed
files, so a theme added later would have reached returning browsers' first
paint a year late. It is now `no-cache`, asserted in the preboot test.

**Review**: three reviewers, for bugs, conventions and simplicity. Taken:
`preboot.js` never cached; `signInAsOwner` for the phone specs;
`check-contrast`'s `hex` renamed `resolve`; two doc paragraphs rewrapped.
Left: `preboot.js` keeps its own copy of the theme and language lists, as it
must stay plain JavaScript for the CSP; `PLAN.md:82` and `:118` still name
`features/home-content.ts` and `invoice-signature.spec.ts`, recorded here
rather than corrected.

**Known limitations**

- Field borders (`--line-strong`) are about 1.5:1 on the surface, under WCAG's
  3:1 for a control's boundary; `check-contrast` does not check them, since
  darkening them is a visible change for a ticket of its own.
- The space scale has 25 steps, several used once (7px, 13px, 26px); folding
  it into fewer moves pixels, which is design work.
- On Metrics at 390 wide the page is wider than the screen (the route tables);
  so it was before.

### BM-38 Releases, off-site backups, the restore drill - DONE

`REFACTORING.md` phase 6, with finding #12: production run the HMS way. One
`prod.sh`; released images, pushed by a script that refuses a version with no
release notes; encrypted backups of both databases, copied off the server; a
restore drill, run and logged. Also only Caddy names the client, and every
production container drops its capabilities.

**Decisions** (put to the user first)

- *Docker Hub*, `greatness/bms`, as HMS (`greatness/h_m_s`); this machine was
  logged in. Alternative: GitHub's registry beside the code.
- *The off-site target is chosen on deploy day.* The scripts take any `rclone`
  remote, proven here with a folder remote, as HMS was; `GO-LIVE-PART-1.md`
  plans a Hetzner Storage Box. Alternatives: Backblaze B2 or the Storage Box
  named now.
- *Host cron, as HMS*: the compose `backup` service is gone, and `age` and
  `rclone` live on the host, so the remote's credentials sit in no container.
  Alternative: the service kept as the scheduler, with an image carrying both.
- *v1.1.0 published from this branch, before its merge*, and deployed on the
  production stack on this laptop, since the ticket wants a release deployed
  before the build-on-server path goes and merging removes it. The server
  deploy stays a Deploy day item of `GO_LIVE.md`; there is no server yet.
  Alternatives: publish after the merge; wait for the server.

Mine, each from a measurement: `DAC_READ_SEARCH` for Postgres where HMS adds
`DAC_OVERRIDE` (reading its data directory is all it needs); no capability for
Caddy, which runs as root here, where HMS's runs as a user of its own and
keeps `NET_BIND_SERVICE`; Keycloak pinned to Caddy too
(`KC_PROXY_TRUSTED_ADDRESSES`), as it believed `X-Forwarded-For` from anyone;
`build:` kept in the compose file, so a laptop builds it; `logs.sh` loses
`LOGS_COMPOSE_ARGS`, as `prod.sh logs` replaces `logs-prod.sh`; `/backups/`
stays ignored, since an upgraded server still has the old plain dumps.

**Built**

- `scripts/prod.sh`: any compose command on `docker-compose.prod.yml` with
  `.env.prod` (`BMS_ENV_FILE`). `.env.production.example` is
  `.env.prod.example`; `start-prod.sh`, `stop-prod.sh` and `logs-prod.sh` are
  gone, and `ci.yml`, `.gitignore`, the README, `GO_LIVE.md`, `RESTORE.md`,
  `GO-LIVE-PART-1.md` and the pre-push hook follow (finding #12).
  `install-hooks.*` is `enable-git-hooks.*`.
- `release-mac.sh` and `release-windows.ps1`, HMS's with BMS's names: a dirty
  tree, a version with no `## vX.Y.Z` section and a published tag refused;
  amd64 and arm64 built with version and revision labels, both pushed only
  once both are built. The backend and frontend run
  `${BMS_IMAGE_REPOSITORY}:${BMS_VERSION}-backend` and `-frontend`.
- `env.sh` (only `BMS_*`), `backup.sh` and `backup-age.sh`: both databases
  dumped as SQL inside the postgres container, as its own user and database,
  so the script never holds the database password; gzip, `age`, `.partial`
  then renamed, `rclone`, pruned locally. Plain to a remote is refused before
  anything is written; a failed copy prunes nothing and exits 1.
- `restore-drill.sh`: the newest application dump and Keycloak's of the same
  stamp into production's Postgres image, on no network; each loaded in one
  transaction; users, buildings, apartments, tenants, invoices, expenses and
  the realm's people (not service accounts) counted; Flyway's newest applied
  version compared with the newest `V<n>__` in the image's jar.
- Proxy pin: a fixed subnet `172.29.38.0/24` whose dynamic `ip_range` is the
  top half, Caddy at `172.29.38.5`; Tomcat's `native` strategy with
  `internal-proxies` `172.29.38.5/32` (was `framework`, which trusts every
  peer), Keycloak's `KC_PROXY_TRUSTED_ADDRESSES`; `check-proxy-pins.sh` in
  CI's Docker job, on the resolved file.
- `cap_drop: [ALL]` and `no-new-privileges` on all seven services through one
  `x-hardened` anchor; Postgres adds `CHOWN, DAC_READ_SEARCH, FOWNER, SETUID,
  SETGID`, nginx `CHOWN, SETUID, SETGID`, the rest nothing.
- Docs: `GO_LIVE.md` (Releases and the BM-38 items proven, Deploy day with
  `age`, `rclone` and cron, Every release by `BMS_VERSION`), `RESTORE.md`
  (rewritten, the first drill logged), `RELEASE_NOTES.md` `## v1.1.0`,
  `DIAGRAMS.md` 1, `CONVENTIONS.md`, the README, `PLAN.md` E1.6,
  `BACKEND_ARCHITECTURE.md`'s limitations.

**Measured** (capabilities, each seen failing without, on fresh volumes and
on existing ones)

| Service | Added back | What failed without it |
|---|---|---|
| postgres | `CHOWN` | `chown /var/lib/postgresql/18/docker` on a fresh volume |
| | `FOWNER` | `chmod /run/postgresql`, a directory `postgres` owns |
| | `SETUID`, `SETGID` | `failed switching to 'postgres'`, each alone |
| | `DAC_READ_SEARCH` | `find: /var/lib/postgresql/18/docker: Permission denied` on restart |
| frontend | `CHOWN` | `chown("/var/cache/nginx/client_temp")` |
| | `SETUID`, `SETGID` | `setuid(101)`, `setgid(101)` in the workers, each alone |
| caddy, backend, keycloak, keycloak-sync, logs | none | HTTPS, the redirect, `/auth` and `/api`, Dozzle's "Connected to Docker" |

**Verified**

- The upgrade, as the release notes tell it: `main`'s stack started with its
  own `start-prod.sh` (built on the "server", a worktree), an owner signed up
  by the administrator in a Playwright Chromium walk, with a building, an
  apartment, a tenant, an expense and a sent invoice; then the worktree moved
  to the release, `.env.production` to `.env.prod` with the new settings, the
  local images deleted, and `greatness/bms:v1.1.0` pulled from Docker Hub.
  The walk then found every record, downloaded the invoice signed
  (`/ByteRange`), wrote an expense, saw Secure cookies, and the administrator
  saw the owner; Flyway stayed at V11.
- The release: `release-mac.sh v1.1.0` pushed both images for amd64 and arm64,
  labelled `v1.1.0` and `a3db2b6`; then refused it as already published, as
  it refused a dirty tree, `v9.9.9` with no section, and HMS's published
  `v1.0.0`.
- Backups on the upgraded stack: encrypted, sent to the folder remote,
  `backup-age.sh` green; the drill logged in `RESTORE.md` (2 users, 1
  building, 1 apartment, 1 tenant, 1 invoice, 3 expenses, 2 accounts, V11).
  Earlier: a plain backup flagged by `backup-age.sh`, plain to a remote
  refused, a failed dump leaving no file, a failed copy exiting 1 and keeping
  everything, an old file pruned and another kept, another run's `.partial`
  kept.
- The drill bites: an empty backup, a missing Keycloak half, a broken dump,
  only a `.partial`, and history at V10 against an image at V11, each fail.
- `RESTORE.md`'s real restore, run as written over data changed after the
  backup: two deleted expenses back, and the owner signed in with the
  password from before it. A wrong path and a truncated dump stopped it with
  both databases' OIDs unchanged and the key kept.
- The pin, by behaviour: a container on the network forging
  `X-Forwarded-For` was limited at the sixth sign up (all seven passed
  before). Through Caddy, a container got a bucket of its own while the
  host's was full; with the pin moved to `.6`, it shared Caddy's and was
  refused at once. `check-proxy-pins.sh` fails on a moved backend pin, a
  wrong Keycloak list, and Caddy inside the `ip_range`.
- `shellcheck scripts/*.sh`; the production file resolved through `prod.sh`
  on the example. Suites: backend 195, frontend unit 144, end to end 35; the
  production build has no budget warning; `lint:styles`, `lint:layers`.

**Bugs found**

- *Any container could name the client.* `framework` believes
  `X-Forwarded-For` from every peer, so the registration limit counted
  whatever a container on the network claimed; Tomcat's default
  `internal-proxies` would have trusted all of `172.16.0.0/12` too.
- *The pinned address was taken.* Caddy starts last, and Docker had handed
  `.5` to an earlier container ("Address already in use"): hence `ip_range`.
- *The upgrade's `up --remove-orphans` fails*: the network moves to its
  subnet, and the old `backup` container still holds it. The notes now say
  `down --remove-orphans` first.
- *The first restore procedure dropped both databases on a wrong path*, and
  loaded empty files without complaint. It is now a subshell that stops at
  the first failure and checks each file is a whole dump
  (`-- PostgreSQL database dump complete`) before anything is stopped.
- *The review's fix for the key broke that*: `( ... ) && rm key` makes bash
  ignore `set -e` inside the subshell, and a wrong path dropped both
  databases again, caught by re-running the block. The key is removed as its
  last command now, and `RESTORE.md` says why.

**Review**: three reviewers, for bugs, conventions and simplicity. Taken: the
restore block's key removed only on success and its dumps in a `mktemp`
directory; `backup.sh`'s trap removes only its own `.partial` files and the
container names the application's database; the drill says why it stops on
only a `.partial` and catches a failed count; `load()` beside `plain()` and
`sql()`; `check-proxy-pins.sh` simpler; stale registry and alerting notes in
`BACKEND_ARCHITECTURE.md` and `GO-LIVE-PART-1.md`; `check-proxy-pins.sh` in
the CI rule. Left: one variable for Caddy's address instead of three literals
(HMS writes them out, and the subnet would still need the check); `env.sh`
keeping an inline comment in a value (none in the example).

**Known limitations**

- v1.1.0 was built from `a3db2b6`, this branch before its merge, not from
  `main`; the next release is cut from `main` as `GO_LIVE.md` says.
- No server yet: the release was deployed on the laptop, and the server
  deploy, the cron lines and the drill on the server are Deploy day items.
- The walk ran in Playwright's Chromium, as the Chrome extension was not
  connected; `release-windows.ps1` was not run, as this machine has no
  `pwsh`.
- The release script needs Docker's containerd image store for a
  multi-platform build without `--push`, as HMS's does; Docker Desktop has it.
- The drill compares Flyway's newest version, not its checksums.
- Nothing alerts on `backup-age.sh` until its cron line names an alert (E5.5).

### BM-39 Diagrams and public routes kept honest by tests - DONE

`REFACTORING.md` phase 7, with finding #14: the Java versions of HMS's
`test_diagrams.py` and `test_public_routes.py`. `DIAGRAMS.md` and the public
routes were kept by hand; two tests now fail when either drifts.

**Built**

- `DiagramsTest` (Testcontainers): the `erDiagram` blocks' tables equal
  Postgres's tables after Flyway, `flyway_schema_history` left out (#14); their
  `PARENT ||--o{ CHILD : column` relations equal the foreign keys read from
  `information_schema`, `|o` matching a nullable column; and the rows of a new
  package table in section 2 (#14: "the backend section's index") equal the
  folders under `com.bms`.
- `config/PublicRoutesTest`: every route of `RequestMappingHandlerMapping`,
  springdoc's and `/error` included, is called without a session, with a
  forgery token so that only the session can refuse it, and a UUID for any
  path variable. Anything but a 401 fails unless the route is in `PUBLIC`:
  `POST /auth/register`, `/v3/api-docs`, `/v3/api-docs/swagger-config` and
  `/swagger-ui.html`, the four the first run with an empty list found.
  `SecurityConfig.publicPaths()` names the list.
- CONVENTIONS: the diagram rule names `DiagramsTest`; a new Identity rule,
  a route that answers without a session is declared public twice.

**Decisions** (put to the user first)

- *The package table lists every package but a feature's `dto`*: 19 rows,
  `common.exception`, `common.i18n` and `common.paging` among them.
  Alternatives: the 16 top-level packages only, which a new subpackage would
  pass unnoticed; every package, 29 rows mostly repeating their parent.
- *Both directions are checked*: a table, key or package the diagram names
  but the code lacks fails, and so does a `PUBLIC` entry that is no route.
  Alternative: only the ticket's direction, leaving stale entries silent.
- *Nullability is checked*: the diagram's `|o` is a claim, so it is tested.
  Alternative: parent, child and column only.

**Verified**

- Both tests pass on main's schema and routes; the ER diagram needed no
  change, BM-33 having redrawn it against the eleven migrations.
- Bite-checks: a `GHOST` table drawn fails the tables test; `APARTMENT |o--o{
  EXPENSE` drawn `||` fails the relations test; an empty `com/bms/cache`
  folder fails the package test; `api.path("/buildings/**")` added to
  `publicPaths()` fails `PublicRoutesTest` with every `/buildings` route
  listed (GETs answered 500, writes 400); a `GET /gone` in `PUBLIC` fails the
  second test. Each restored after.
- Counts: backend 200, frontend unit 144, end to end 35. No screen changed, so
  there was nothing to walk.

**What bit**

- The package row pattern was `[a-z.]+`, which no digit matches: `common.i18n`
  went missing from the index the test read, until the pattern allowed digits.

**Review**: three reviewers, for bugs, conventions and simplicity. Taken: the
stale "nothing checks that yet" in `DIAGRAMS.md`; a package's name built with
the platform's separator, as `\` would break it on Windows; the blocks and
matches read with `Matcher.results()`; Flyway's table left out in the query; a
`Relation` record, so a failure prints its fields. Left: `pg_constraint` for
the keys (shorter, but the ticket names `information_schema` and it would read
a key's first column only); two keys on one column collapsing in a set, and a
path variable with braces in its regex, neither of which exists.

**Known limitations**

- Only the ER diagram and the package table are tested; the flows, states and
  the client's structure are still kept by hand.
- Filters are not handler methods: signing in, the callback and signing out
  are permitted in `SecurityConfig` but not called here, and actuator has its
  own mapping.

### BM-40 The Flutter phone app - DONE

`REFACTORING.md` phase 8, `PLAN.md` E1.8: `flutter_mobile_app/` in HMS's
layout with no state library, its first slice (E6.1: an owner signs in on a
phone and sees their buildings), and the rest of the app as epic E6's
stories. The long form is `MOBILE_APP_ARCHITECTURE.md`, the diagrams part 4
of `DIAGRAMS.md`.

**Built**

- The realm: a public client `bms-mobile` (code flow, PKCE S256, one redirect
  `app.bms.mobile:/oauth2redirect`, direct grants off), an audience mapper
  adding `bms-backend` to its access tokens, `offline_access` as an optional
  scope, and `offlineSessionIdleTimeout` 30 days. Seeded users list
  `default-roles-bms` (`users-demo.json`, `users-prod.json`).
- The backend: `spring.security.oauth2.resourceserver.jwt.audiences`, so a
  bearer token must name `bms-backend`. `mobile-token.desktop.spec.ts` drives
  the phone's PKCE flow on Keycloak's page and calls `/me` with its token
  (200), refreshes it (200), and calls `/me` with a token Keycloak gave
  `bms-password-check` (401 `not_signed_in`).
- The app: `KeycloakAuthenticator` (`flutter_appauth` for the browser and the
  code exchange; the refresh and `/logout` as plain posts), `ApiClient` (the
  bearer, one single-flight refresh on a 401), `Auth` as a `ChangeNotifier`,
  the session in secure storage, a sign-in page and a buildings page (`/me`,
  then `/buildings?limit=200`; an administrator is sent to the web, an
  assistant without `BUILDING_READ` gets the web's "nothing to show").
- Words: `tool/generate_dictionaries.mjs` writes `dictionaries.g.dart` from
  `frontend/src/app/i18n/*.ts` (512 keys); four `mobile.*` keys added there
  first. `fr.ts` and `de.ts` now `import type`, so Node can import them.
- `tokens.dart`, Classic's light tokens, with `tokens_test.dart` reading
  `_tokens.scss`.
- CI: a `mobile` job (the dictionaries regenerated and diffed, `dart format`,
  `flutter analyze`, `flutter test`) on `FLUTTER_VERSION` 3.47.9, HMS's
  action pins; Dependabot's `pub` ecosystem.
- `integration_test/app_test.dart` runs the same widget tests on an emulator
  (`flutter test integration_test -d <device>`); 13 of 13 pass there.
- Docs: `MOBILE_APP_ARCHITECTURE.md`; `DIAGRAMS.md` part 4 (structure, the
  phone's sign-in), the phone in the deployment diagram, the Mobile job in
  the CI one; CONVENTIONS' Mobile section and three Identity rules; `PLAN.md`
  E6.

**Decisions** (put to the user first)

- *Sign-in through Keycloak's page with PKCE (`flutter_appauth`)*.
  Alternatives: a password form in the app posting a direct grant, which puts
  the password in the app and needs direct grants on a public client; a
  WebView, which RFC 8252 rules out.
- *A client and the audience check now*. Alternative: the client alone,
  leaving any realm client's token accepted by the API.
- *Sign-in and the buildings as the first slice*. Alternative: sign-in only,
  or the apartments too.
- *Owners and assistants*; an administrator sees a line pointing to the web.
  Alternative: owners only.
- *An offline token, 30 days unused*. Alternative: the SSO session's hour,
  signing in again daily.

**Verified**

- Counts: backend 200, frontend unit 144, end to end 37 (the two new tests on
  a fresh realm, which also proves the seeded `default-roles-bms`), phone 38
  (`flutter test`), `flutter analyze` clean. Production build without a
  budget warning; `lint:styles` and `lint:layers` pass.
- On an Android emulator (Pixel 4, API 37) against the development stack
  through `adb reverse`: Keycloak's themed page in a Custom Tab, the owner's
  Lindenhof, a cold restart still signed in, German switched in place, and
  sign-out ending the offline session at Keycloak (the owner's `bms-mobile`
  offline sessions in the admin API went from 3 to 2). Walked again after the
  review's fixes.
- A release APK built with `https` origins asks for `INTERNET`.
- Bite-checks: without `audiences`, the foreign token's `/me` was 200 and the
  spec failed; without the single-flight guard, two refused requests spent
  the refresh token twice; a token read from the last definition in
  `_tokens.scss` (a theme's) failed the tokens test; a word changed in
  `en.ts` made the dictionary diff exit 1; without the check that the session
  is still the one sent, a refresh landing after sign-out wrote the session
  back and its test failed. Each restored after.

**What bit**

- A URI scheme allows no `_`: `app.bms.bms_mobile:/oauth2redirect` failed the
  realm sync with "A redirect URI is not a valid URI". The scheme is
  `app.bms.mobile`; the application id stays `app.bms.bms_mobile`.
- A client description over 255 characters, its column's size, failed the
  realm sync with a 500.
- "Offline tokens not allowed for the user or client": seeded users lacked
  `default-roles-bms`, which an account created through the API holds. The
  sync adds users but never changes one, so the running development realm got
  the role through the admin API.
- AppAuth's "No stored state - unable to handle response": Flutter's template
  sets `android:taskAffinity=""`, so the redirect opened in a task of its
  own. Removing it was not enough on the same install, as a task keeps the
  affinity it was created with; an uninstall was.
- The emulator's Chrome drew no web content (the DOM loaded, devtools could
  not capture a frame); started with `-gpu swiftshader_indirect`, it did.
- curl normalised the redirect to `app.bms.mobile://`, so the spec matches
  the `location` by its scheme only.

**Review**: three reviewers, for bugs, simplicity and conventions. Taken: a
refresh landing after sign-out is dropped; only Keycloak's 400 or 401 to a
refresh ends the session, a proxy's 429 does not; a success that is no JSON
is no answer rather than an uncaught `FormatException` leaving the page on
Loading; `ApiException` and the no-answer wrapper in `api_exception.dart`,
ending the import cycle between the client and the authenticator; one
`ErrorText`; `checkOrigins` returning early in debug; a test that restated
`apiBase` deleted; the CI diagram's fifth job and `pub`; the architecture
doc's file listing cut to a paragraph. The release manifest's missing
`INTERNET` was disproved: AppAuth's manifest adds it, so the app's own line
is kept for itself, as HMS's. Left: the generated dictionaries holding every
web key (HMS's choice, and parity is the point); the sealed view classes of
the buildings page; `Services.start`.

**Known limitations**

- iOS is scaffolded, not run; nothing is in a store (E6.8).
- No emulator end to end test (E6.6); the sign-in is walked by hand.
- More than 200 buildings are not paged (E6.9).
- Branch protection must name the new Mobile check for it to gate.

### BM-42 The end to end specs read the stack's address from the base URL - DONE

The specs wrote the development stack's addresses into their code, so against
the production stack nearly every test timed out in `signIn`. One suite now
runs on both, set by environment variables alone.

**Built**

- `e2e/support.ts` holds the stack's other addresses and their development
  defaults, the one place `grep -rn "4200\|8081\|8025" frontend/e2e` finds:
  `KEYCLOAK_URL` (`E2E_KEYCLOAK_URL`, `http://localhost:8081/`), Mailpit's API
  (`E2E_MAILPIT_URL`, `http://localhost:8025/api/v1`) and
  `KEYCLOAK_CLIENT_SECRET` (`E2E_KEYCLOAK_CLIENT_SECRET`,
  `bms-backend-secret`). The app's own address stays Playwright's `baseURL`
  (`E2E_BASE_URL`), read by `appOrigin()` from `test.info()`.
- `inApp(url)`: on the app's origin and off Keycloak's `/realms/`. `signIn`
  and the registration spec wait on it; the landing spec expects `'/'`,
  resolved against `baseURL`; the origins spec compares with `appOrigin()`
  and `KEYCLOAK_URL`; the mobile token spec builds its OIDC endpoints and
  secret from the settings.
- `playwright.config.ts`: `E2E_IGNORE_HTTPS_ERRORS=true` accepts Caddy's local
  certificate. Off by default.
- CONVENTIONS: a new Tooling rule, a spec names no address.

**Decisions** (put to the user first)

- *The client secret is a setting*, `E2E_KEYCLOAK_CLIENT_SECRET`: the mobile
  token spec (BM-40, after the ticket was written) sends the realm's secret,
  which production refuses to start with. Alternative: skip that test when no
  secret is given, leaving it unproven on production.
- *The production steps are written here*, not in `GO_LIVE.md`: the overlay is
  not committed, and the run is a verification, not a step of going live.
- *HTTPS errors are ignored through a setting* rather than a config edit, so
  the run needs only environment variables, as the ticket asks.

**Verified**

- `scripts/e2e.sh` on the development stack: 37 of 37, no new variable set.
- The same 37 of 37 on the production stack, run on this machine as below.
- Bite-check of `inApp`: with `/realms/` no longer excluded, a throwaway spec
  signing in with a wrong password passed, `signIn` returning on Keycloak's
  form at `https://localhost/auth/realms/bms/login-actions/...`; with it, the
  spec failed in `signIn`. Restored after.
- Backend 200, frontend unit 144. No screen changed, so nothing to walk.

**Running the suite on the production stack** (on a laptop; nothing here is
committed). Use the overlay `prod-test.yml`:

```yaml
services:
  mailpit:
    image: axllent/mailpit:<the pin in docker-compose.yml>
    ports: ["127.0.0.1:8025:8025"]
  keycloak:
    environment: &mail
      BMS_SMTP_HOST: mailpit
      BMS_SMTP_PORT: "1025"
      BMS_SMTP_AUTH: "false"
      BMS_SMTP_STARTTLS: "false"
  keycloak-sync:
    environment:
      <<: *mail
      KEYCLOAK_USERS_FILE: docker/keycloak/users-demo.json
    volumes:
      - ./docker/keycloak/users-demo.json:/app/docker/keycloak/users-demo.json:ro
  backend:
    environment:
      BMS_REGISTRATION_MAX_PER_HOUR: "1000"
```

1. Write a `prod-test.env` from `.env.prod.example` with `BMS_DOMAIN=localhost`,
   a local `BMS_IMAGE_REPOSITORY` and `BMS_VERSION`, random secrets, and
   placeholder SMTP user and password. Put a keystore of its own at
   `secrets/signing.p12` (`keytool -genkeypair ... -storetype PKCS12`).
2. Stop the development stack, as both publish 8081 and 8025, then
   `docker compose -p bm42 -f docker-compose.prod.yml -f prod-test.yml --env-file prod-test.env up -d --build --wait`.
3. In `frontend/`:
   `E2E_BASE_URL=https://localhost E2E_KEYCLOAK_URL=https://localhost/auth/ E2E_KEYCLOAK_CLIENT_SECRET=<the env's secret> E2E_IGNORE_HTTPS_ERRORS=true npx playwright test`.
   Mailpit keeps its default address.
4. `docker compose -p bm42 ... down -v`, and remove the keystore.

**What bit**

- The overlay needs two things besides the addresses, as the ticket found:
  production allows 5 sign ups an hour per address and the suite registers
  more; and its demo users and Mailpit are not in production's files.
- `inApp`'s exclusion does not change a sign in that succeeds: the click
  already waits through Keycloak's redirects, and `signIn` returned on the
  app's URL with or without it. It matters for a sign in that stays on
  Keycloak, which it now fails at once instead of later.

**Review**: inline, for a change to five specs and the config. Nothing found
to fix.

**Known limitations**

- `E2E_KEYCLOAK_URL` must end with a slash, as the OIDC endpoints are
  appended to it.
- The production run is by hand; a committed overlay or script is out of
  scope (a ticket of its own if wanted).

### BM-67 The phone signs in against the compose stacks in one command - DONE

Testing the phone against a compose stack failed in ways that looked like "no
internet": `10.0.2.2` broke the sign-in, and the `adb reverse` that works was
lost on every emulator restart. One script now does the setup, and refuses the
address that cannot work.

**Decisions** (put to the user)

- A real phone: **plugged in by USB, through `adb reverse`**, as the emulator.
  Turned down: a compose override giving Keycloak and the backend's issuer the
  host's network name (the web on `localhost` and the realm's redirect URIs
  would need it too), and a backend that accepts two issuers (a change to the
  security config for a development convenience).
- **Bash and PowerShell**, `scripts/phone.sh` and `phone.ps1`, as the start and
  stop scripts.
- **No device: refuse** and print the emulator command, naming the first AVD,
  rather than boot one.
- **The stack is checked, never started**: the message names the command for
  each stack.

**Built**

- `scripts/phone.sh [flutter run args]`: finds `adb` (`PATH`, `ANDROID_HOME`,
  the SDK's usual folder); refuses `API_ORIGIN`, `KEYCLOAK_ISSUER` and
  `10.0.2.2`, saying why; checks the frontend's `/health`, the backend's
  `/actuator/health` and that Keycloak's discovery names the issuer
  `http://localhost:8081/realms/bms`, else names the running compose project
  and how to start one; picks the one device, or `ANDROID_SERIAL`; applies
  both reverses; `flutter run -d <serial>`. `phone.ps1` is the same.
- Docs: the app's `README.md`, `MOBILE_APP_ARCHITECTURE.md` §4 and §7 (the
  emulator settings: Google APIs image, `-gpu swiftshader_indirect`, uninstall
  a pre-BM-40 build), a Mobile rule in CONVENTIONS, `PLAN.md`'s E6.6.

**Verified** (Pixel 4 AVD, Android API 37, cold booted with
`-no-snapshot-load -gpu swiftshader_indirect`)

- Development stack, fresh emulator with no reverse: `scripts/phone.sh`
  installed and launched the app; the sign-in as `owner` on Keycloak's page
  at `localhost:8081` landed on the buildings page (Lindenhof, 2 apartments).
- Emulator killed and booted again (`adb reverse --list` empty), the `bms-e2e`
  stack in place of the development one: the script alone restored both
  reverses, and the sign-in landed on the buildings page, empty, as that stack
  seeds none.
- Refusals: a `KEYCLOAK_ISSUER` on `10.0.2.2`, no stack up, no device (it
  named `Pixel_4`).
- `shellcheck scripts/phone.sh`. `phone.ps1` parsed with no error and its
  refusal ran in the `mcr.microsoft.com/powershell` image; its adb and stack
  steps were not walked, as there is no Windows machine here.
- The end to end suite passed in the pre-push hook. The backend and frontend
  unit suites were not run: the change is two scripts and documentation, no
  code they cover; CI runs them.

**What bit**

- `adb shell input text -- owner` typed the `--` too: the password read
  `-------`. Revealing it with Keycloak's eye button before submitting showed
  it; typed again in one piece, it was right.

**Known limitations**

- A phone on Wi-Fi alone cannot sign in against a compose stack.
- The app's stack ports are fixed at 4200 and 8081, as the debug build's
  defaults; a stack on other `FRONTEND_PORT` or `KEYCLOAK_PORT` is not served.

### BM-68 The phone tested end to end on an emulator against the stack - DONE

`PLAN.md` E6.6. `flutter test` ran the app on fakes only, and the sign-in was
walked by hand, so a change to the API, the realm or the app that broke the
phone went unseen until someone walked it. `node tool/e2e.mjs` now runs the
app on an emulator against the whole `bms-e2e` stack, signed in.

**Decisions** (put to the user)

- **The token pairs from a PKCE flow in Node's `fetch`**: Keycloak's page
  read, its form posted with the page's cookies, the code read off the
  redirect. Turned down: Playwright imported from `frontend/node_modules`,
  which ties the phone's tool to the web's install; driving the phone's
  Chrome with `adb` uiautomator, or Patrol, left out as the ticket allowed.
  Keycloak's page in the phone's browser stays a walk by hand, and the
  realm client stays proved by `mobile-token.desktop.spec.ts`.
- **The emulator set up by BM-67's command**: `scripts/phone.sh --setup`
  (`phone.ps1`) runs every check and both reverses, prints the serial as its
  last line and stops before `flutter run`. Turned down: the runner doing
  `adb reverse` itself, a second copy of BM-67.
- **"Expired" as an access token the API refuses**: the pair's access token
  with its signature broken gets the same 401 `not_signed_in` as an expired
  one, so the app's real refresh runs. Turned down: a short access token
  lifespan in the realm, which changes every stack and makes the test wait.
- **The owner gets one building**, created through the API with their token,
  so `/buildings` is proved with data and not only empty.

**Built**

- `flutter_mobile_app/tool/e2e.mjs`: refuses another `bms-` stack, as
  `scripts/e2e.sh`; `docker compose -p bms-e2e up -d --build --wait`;
  `phone.sh --setup`; pairs for `owner`, `assistant` and `admin`; a building
  named for the run; `flutter test integration_test -d <serial>` with the
  pairs in a temporary `--dart-define-from-file`; `down -v` in `finally`,
  unless `E2E_KEEP_STACK=1`. Ctrl-C reaches flutter, not the script, so the
  teardown runs and the exit is 130.
- `integration_test/stack_test.dart`: writes a pair to the store `main`
  uses and launches the app as `main` does. The owner starts on a refused
  access token and sees the building (the refresh at Keycloak), a new pair
  is stored, a cold restart is still signed in, sign-out shows the sign-in
  and Keycloak then refuses the refresh token (400). The assistant without
  an owner sees "nothing to show", the administrator the line to the web.
  Without the pairs the three tests skip, so `flutter test integration_test`
  alone still runs the widget tests on fakes.
- `scripts/phone.sh` and `phone.ps1`: `--setup`.
- Docs: the app's `README.md`, `MOBILE_APP_ARCHITECTURE.md` §1 and §7, a
  Mobile rule in CONVENTIONS, `PLAN.md` E6.6, `RELEASE_NOTES.md`.

**Verified** (Pixel 4 AVD, Android API 37, `-gpu swiftshader_indirect`, the
development stack stopped)

- `node tool/e2e.mjs` from a clean stack: 16 of 16 (13 on fakes, 3 against
  the stack), about a minute, the stack removed after, exit 0. Again with
  `E2E_KEEP_STACK=1` twice in a row: both green, the second on the first's
  data.
- Bite-checks: with the client's retry on the fresh pair dropped
  (`api_client.dart`), the owner test failed with no building on screen;
  with sign-out not telling Keycloak, it failed on the refresh answering 200
  instead of 400. Restored after each.
- Without the pairs, `flutter test integration_test/stack_test.dart` skipped
  all three.
- Ctrl-C sent to the run's process group mid-test: the stack came down and
  the exit was 130.
- `flutter analyze`, `dart format`, `flutter test` (38), `shellcheck
  scripts/phone.sh`. `phone.ps1` was not run, as there is no Windows machine
  here. The backend and frontend unit suites were not run: the change is a
  test, two scripts and documentation, nothing they cover; CI runs them. The
  Playwright suite passed in the pre-push hook, 37 of 37.

**What bit**

- A bite-check that made `_authorized` skip the refresh outright failed to
  compile (`sent` was no longer promoted), so it proved nothing; the break
  that bit drops only the retry.
- `flutter test` exits 0 when interrupted, so a Ctrl-C passed as green until
  the SIGINT handler set the exit code.
- A kept stack re-run found two buildings of the same name, and
  `findsOneWidget` failed: the building is now named for the run.

**Review**: three reviewers, for bugs, simplicity and conventions. Taken:
the defines in a file (the six tokens are 6,178 characters, near cmd.exe's
8,191 limit, and a failed command printed them), the building named per run,
the teardown on Ctrl-C, the `status` plumbing dropped for a plain
`try`/`finally`, and the PKCE flow's comment naming its twin in Playwright.
Left: null checks on Keycloak's page and token answer (the 302 check names
a failed sign-in already), a loop over the roles, a shared builder with
`main` (it has none), and `--setup` printing the serial alone (under
`powershell -File`, `Write-Host` reaches stdout too, so the last line is the
contract on both).

**Known limitations**

- CI has no emulator: the run is before a pull request, by hand, as the
  web's walk.
- Keycloak's page in the phone's browser is still walked by hand.
- Android only; the ports are 4200 and 8081, as BM-67's.

### BM-49 Contact details on the landing page as settings - DONE

`PLAN.md` E2.2. `CONTACTS` in `features/home/home-content.ts` held
placeholders in code, so changing them needed a release. They are now three
settings of the frontend container, `BMS_CONTACT_EMAIL`, `BMS_CONTACT_PHONE`
and `BMS_CONTACT_ADDRESS`, with dummy defaults until the operator sets theirs.

**Decisions** (put to the user)

- **Dummy values, editable by environment variable**, in place of the
  ticket's "real details": the operator's details were not known yet.
- **nginx writes `/contacts.json` when it starts**, from the
  `nginx.conf.template` it already fills with `BACKEND_ORIGIN`; a change is a
  restart of the frontend, no new image. Turned down: a public backend route
  (`GET /api/contacts`, one more entry in `PublicRoutesTest` for static
  text), and build arguments made esbuild defines like `API_VERSION`, which
  would need a release per change, as production builds nothing.
- **An unset variable is a dummy value**, not a hidden line, so the page
  always lists three entries. Turned down: an empty value dropping its line.

**Design**

- `location = /contacts.json` answers `{"email","phone","address"}` with
  `return 200`, `application/json`, `no-cache`. The JSON is written in a
  double-quoted nginx string, so an apostrophe (`rue de l'Église`) is safe;
  a double quote, a backslash or a dollar sign in a value is not, said in
  the template and both env
  examples.
- The page reads it with `rxResource` (not under `API`: it is no backend
  route), and `contactsOf` turns it into the rows: `mailto:` the email, `tel:`
  the phone keeping only `+` and digits, the address as text. While it loads
  the section lists nothing; a failed read says so (`home.contact.error`, in
  the three dictionaries).

**What bit**

- **The defaults could not live in the Dockerfile.** A compose key with no
  value (`BMS_CONTACT_EMAIL:`) resolves to `null` and reaches the container
  as an empty string, hiding the image's `ENV`: proved with a throwaway
  image, `got=[]`. So each compose file holds `${BMS_CONTACT_*:-dummy}`.
- Under `ng serve` there is no nginx, so the section says it could not load
  the details; the compose stacks serve them.
- **The phone's dictionaries went stale.** `home.contact.error` was added to
  `en.ts` without running `node tool/generate_dictionaries.mjs`, and CI's
  Mobile job failed on the diff of `dictionaries.g.dart`. Regenerated; a new
  web key is a new phone key too.

**Verified**

- nginx on the pinned image, the template mounted: the defaults, and an
  override with `l'Église` and an umlaut, parsed as JSON.
- `docker compose config`: the defaults unset, an override passed through;
  `scripts/prod.sh config` on `.env.prod.example` as CI runs it.
- `home-page.spec.ts`: loading, failed and ready. Bite-checked: the `tel:`
  link without stripping and the failed branch removed each fail their test.
- Mobile: dictionaries regenerated, `flutter analyze` clean, `flutter test`
  38 passed.
- `npm test` 146 passed, `lint:styles`, `lint:layers`, the production build
  with no budget warning; `mvn test` 200 passed; `scripts/e2e.sh` 37 passed,
  `landing.desktop.spec.ts` reading the compose default and `csp` passing
  with the new request.
- Walk: the development stack started with French overrides, the landing
  page in French in headless Chromium (Playwright; the Chrome extension was
  not connected): the three details, `mailto:hello@ops.test`,
  `tel:+33123456789`. The one failed request was `/api/v1/me`, a visitor's
  expected 401.

### BM-55 A trusted timestamp on the invoice signature - DONE

`PLAN.md` E4.5. An issued invoice's signature (BM-26) was PAdES baseline B:
only as good as its certificate's validity on the day it was checked. It is
now dated by an outside timestamp authority (B-T) and carries what a
validator needs to check it after the certificate and the responders are
gone (B-LT).

**Decisions** (put to the user)

- **DigiCert's authority** (`http://timestamp.digicert.com`), the default of
  `BMS_SIGNING_TSA_URL` in `docker-compose.prod.yml`: free, and on Adobe's
  trust list, so readers trust the timestamp. Turned down: a qualified eIDAS
  authority (paid, an account), and FreeTSA (on no trust list).
- **An authority or responder that cannot be reached signs without**: the
  invoice downloads at B, or B-T, and the log says
  `Signing without a timestamp` or `Signing without long term validation
  data`. Turned down: refusing the download with a new error code.
- **Still signed at every download**, as BM-26 decided: one call to the
  authority and one to OCSP per certificate, per download. Turned down:
  signing once and storing the PDF, a schema change.
- **No authority on the development stack** (blank, the stack and the end to
  end suite need no internet); tests use a stand-in.
- **A CA certificate whose issuer is left out ends the chain** (asked after
  the first real run, below): no OCSP answer for it, and it is not stored.
  A signer or timestamp responder without its issuer is a broken chain, and
  the document gets no validation data. Turned down: fetching the missing
  issuer from the certificate's `caIssuers` address.

**Design**

- `TimestampAuthority` sends an RFC 3161 request over the SHA-256 of the
  signature value through `Http`, the package's one POST (the JDK
  `HttpClient`, 10 s timeouts, also `OcspClient`'s), and checks the
  answer against its request (`TimeStampResponse.validate`). `PdfSigner`
  adds the token as the unsigned `signatureTimeStampToken` attribute.
- `ValidationData` reads the signature back from the signed file, collects
  its certificates and its token's, asks `OcspClient` (the responder named
  in each certificate) for each one whose issuer is among them, requires the
  answer `good` for that certificate, and appends a `/DSS` with `/Certs` and
  `/OCSPs` as a second incremental update. OCSP only, no CRL: DigiCert's
  certificates name a responder. No `/VRI`, optional in PAdES.
- `PdfSigner` is now built by `SigningConfig` from `SigningProperties`
  (`tsa-url`), with the authority an `Optional`. A new rule in
  `CONVENTIONS.md`: a download never fails on an outside service.
- BouncyCastle 1.86 to 1.87, which fixed two CVEs in the timestamp code this
  parses (an MD5 imprint accepted, a signing time disagreeing with the
  token's).
- The signature's placeholder stays 18 944 bytes: with DigiCert's token and
  a two-certificate chain the signature took 8 076.

**What bit**

- **DigiCert sends its root cross-signed.** Its token carries the responder,
  `TimeStamping RSA4096 SHA256 2025 CA1` and `Trusted Root G4` issued by
  `Assured ID Root CA`, which it leaves out. Requiring an issuer for every
  certificate left every real document at B-T. Hence the chain rule above.
- **The cross-signed copy made pyHanko refuse the root's OCSP answers.** It
  finds an answer's signer by key hash, found the stored copy (same name and
  key as the self-signed root, another issuer) before the trust anchor, and
  judged it an unauthorized delegate (pyHanko's `validate_ocsp.py`,
  `_precheck_ocsp_responder_auth`). Leaving the copy out of `/Certs`, while
  still using it to address the OCSP request, fixed it.
- **The catalog was written twice in the DSS update**, and pyHanko refused
  the file ("Object number 5 appears in more than one subsection"). PDFBox 3
  tracks the change to the catalog itself; passing it to
  `saveIncremental(output, Set.of(catalog))` as well wrote it again. Plain
  `saveIncremental(output)`; a test reads the last update and fails on an
  object written twice.
- **A self-signed root looked issued by its cross-signed twin** (same name,
  same key), so it was sent to OCSP. A self-issued certificate is never
  looked up.
- The development certificate (BM-26) has no `keyCertSign`, so pyHanko
  cannot verify it as its own anchor ("the signature of the end-entity
  certificate could not be verified"). The real-authority runs therefore
  signed with a certificate the stand-in root issued, as a production
  certificate is issued by a CA.

**Verified**

- `PdfSignerTimestampTest` against `support/StandInAuthority` (a root, a
  timestamp authority it issued and an OCSP responder on a local port): the
  token is the authority's and stamps the signature value; the store holds
  every certificate and a good answer for each issued one; a cross-signed
  root ends the chain and is not stored; each object is written once; an
  unreachable authority leaves no timestamp, an unreachable responder or a
  signer without its issuer no store, and the signature verifies each time;
  without an authority, neither. `InvoiceTimestampIntegrationTest` downloads
  a sent invoice through the API with the stand-in set and reads the
  timestamp and the store back through `support/Pdfs`.
- Bite-checked: the token over other bytes, the token's certificates not
  collected, the fallback made to throw, the CA clause removed, the
  cross-signed copy stored, `SigningConfig` ignoring the setting, and the
  catalog named again each fail their test.
- **Against DigiCert, in pyHanko 0.38.2** (CLI 0.6.0), a blank page signed
  with a certificate the stand-in root issued, the stand-in stopped before
  validating so no responder answered:
  1. B-T: `pyhanko sign validate --pretty-print --trust root.pem
     --force-revinfo` reads the token, "backed by a time stamping
     authority", the DigiCert responder chaining to `Trusted Root G4`, "The
     TSA certificate is trusted"; the modifications "relate to signature
     maintenance".
  2. B-LT: `ades_with_time_validation` (ETSI EN 319 102-1 section 5.5) with
     the stand-in root and DigiCert's G4 as anchors, `REQUIRE_REVINFO`,
     `LOCAL_ONLY` fetching and the document's DSS as the only local
     knowledge: `AdESPassed.OK`, trusted, best signature time the token's.
     The control, the same with no DSS, is
     `CERTIFICATE_CHAIN_GENERAL_FAILURE`, no revocation information.
- The e2e stack with `BMS_SIGNING_TSA_URL=http://timestamp.digicert.com`:
  `invoice-signature.desktop.spec.ts` passed, and the invoice it kept
  carries DigiCert's trusted token and good answers for its responder and
  CA1 (the development signer is self-signed, so none for it).
- `scripts/prod.sh config` on `.env.prod.example`: DigiCert by default, an
  override passed through; `docker compose config`: blank by default.
- Reviewed for bugs, simplicity and conventions: no bug found; fixed the
  duplicated HTTP code, the authority built twice, test duplication, and
  stale text in `BACKEND_ARCHITECTURE.md` and three diagrams of
  `DIAGRAMS.md` (the package table, the class diagram, the download
  sequence). Left as known limitations: OCSP answers are stored unchecked
  (their signature and freshness are the validator's to judge), and the
  outside calls have no deadline over all of them.
- `mvn test` 211 passed; `npm test` 146 passed and the production build with
  no budget warning (no frontend change); `scripts/e2e.sh` 37 passed on the
  default stack, without an authority. No screen changed, so no walk of
  themes and languages.

**Known limitations**: no B-LTA. Once DigiCert's timestamping certificate
expires (2037), the timestamp itself needs a document timestamp over the
store to stay provable: a ticket of its own. No CRL: a certificate that
names only a CRL distribution point leaves the document at B-T. Each
download makes a few outside calls, up to 10 s each when they hang, one
after the other. OCSP answers are stored as received: the validator checks
their signature and freshness.

### BM-56 Spanish - DONE

**Built**: Spanish everywhere the other languages are, addressed with
"usted" like the French "vous" and the German "Sie": every screen of the web
and the phone, the sign in page, the invoice PDF and its generated lines, and
announcements. The language switcher is a native select listing each
language by its own name.

**Decisions** (taken with the user)

- *Spanish only.* Of the Latin-script languages offered, the user chose
  Spanish. A language in another script would need fonts beyond Mona Sans's
  Latin set, in the PDF and in the theme, and Arabic right-to-left layout.
- *A select, not a fourth button.* BM-29 found three buttons already
  crowding the rail's footer. The select names each language in itself
  (`core/i18n.ts::LANGUAGE_NAMES`, the one set of words outside the
  dictionaries, as a reader looks for their own language's name), and it
  scales to any number. The phone already had a menu (`languageNames`).
- *Announcements gain a Spanish message* (`V12`, `message_es`), rather than
  Spanish readers always reading the English one. A blank one still falls
  back to English. `announcementText` now types its map as
  `Record<Language, ...>`, so a fifth language fails the build there.
- *Formal address*, as French and German.
- The invoice's date stays `dd/MM/yyyy`; `es-ES` gives the web's dates and
  amounts (`1234,50`, Spanish groups only from five digits).

**Verified**

- Backend: `LanguageIntegrationTest` creates an invoice with
  `Accept-Language: es-ES,es;q=0.9`, reads Spanish lines and a Spanish PDF
  with its accents back; Italian still gets an English refusal. The
  signature line and the `ui_locales=es` hand-over to Keycloak are tested.
  Bite-checked: with Spanish out of `LocaleConfig.SUPPORTED`, the invoice
  and sign in tests fail.
- `MessageBundleParityTest` now requires `messages_es`; the TypeScript build
  types `es.ts` against the English keys; a unit test holds that only
  `common.total` reads the same as English, and every placeholder is kept.
- End to end: the app switches to Spanish and back, a Spanish browser lands
  on a Spanish landing page and a Spanish Keycloak page with our own
  "Cree una cuenta", an announcement shows its Spanish text, and an invoice
  refusal is worded in Spanish.
- Walked on the throwaway stack with a scripted Chromium (the browser
  extension was not connected): a Spanish browser's landing page, sign in
  page, and the signed in app at 1440 and 390 wide, Classic, Magic and Ocean,
  light and dark; the select on the dark rail and the light footer; all four
  languages switched through the select; no request left our own origins.
- The realm sync PUTs every realm setting, so an existing realm gains `es`
  in `supportedLocales` on the next start.
- `mvn test` 214 passed; `npm test` 148 passed and the production build with
  no budget warning; `flutter analyze` clean and `flutter test` 39 passed;
  `scripts/e2e.sh` 39 passed.

**Known limitations**: Keycloak's own Spanish sign in page says "tú"
("Acceder a tu cuenta"), its bundles' choice; overriding it means copying
its Spanish keys into our theme. The development invoice signer's PDF was
checked by its words, not opened in a reader.

### BM-60 Phone: a building's apartments, with their tenant and rent - DONE

`PLAN.md` E6.2. A building on the phone opens its apartments, read only:
label, rooms, kitchens and toilets, rent in the building's currency, status
and the active tenant, under the reader's `APARTMENT_READ` and `TENANT_READ`.

**Decisions** (put to the user)

- **`GET /tenants?buildingId=`**, as `GET /apartments` takes it: one request,
  scoped by `BuildingService.require(buildingId, TENANT_READ)`, so a foreign
  or ungranted building is 404 `building_not_found`. Turned down: every
  tenant of every building read and matched on the phone (past tenants of
  all buildings, capped at 200), and one request per apartment.
  `apartmentId` wins when both are sent.
- **`intl` for amounts**, `NumberFormat.simpleCurrency` in the web's locale
  for the language (`en_GB`, `fr_FR`, `de_DE`, `es_ES`). Measured against
  the web's `Intl.NumberFormat` for the six currencies in four languages: the
  same digits, separators and symbols but for CLDR spacing (`CHF1,234.50`
  for the web's `CHF 1,234.50` in English, `CFA` for `F CFA`, and Spanish's
  four-digit grouping). Turned down: `850.00 EUR` by hand, the same in every
  language.
- **A card shows rooms, kitchens, toilets and status** beside the label,
  rent and tenant, all in words the web's dictionaries had: no key added.
  Turned down: the rooms alone, and the full breakdown.
- Taken without asking: without `APARTMENT_READ`, the web's "nothing to
  show yet"; with it but without `TENANT_READ`, the apartments and no
  tenant request. Empty is the web's title alone, as its body asks to add
  units, which the phone cannot.

**Built**

- Backend: `TenantController` takes `buildingId`;
  `TenantService.listForBuilding`, `TenantRepository.findByApartmentBuildingId`.
- `lib/core/reading.dart`: `Reading<T>`, the loading, failed with a retry,
  message and ready states with pull to refresh, which `BuildingsPage` had
  inline; a page's read answers `Message` or `Ready`. `BuildingsPage` is now
  stateless on it.
- `lib/core/apartments.dart` (`Apartment`, `Tenant`, `readApartments`,
  `readActiveTenants`), `lib/core/money.dart`, `label()` in `i18n.dart`,
  `Me.readsApartments` and `readsTenants`.
- `lib/features/apartments_page.dart`, pushed from the building's card.
- `app.dart`: the `MaterialApp` is keyed on `signedIn`.
- `tool/e2e.mjs` gives the run's building an apartment `1A` and its tenant;
  `stack_test.dart`'s owner opens it.
- Docs: `MOBILE_APP_ARCHITECTURE.md` §2, §5, §7; the phone's diagram in
  `DIAGRAMS.md`; a Mobile rule in CONVENTIONS; `PLAN.md`; `RELEASE_NOTES.md`.

**Verified**

- `mvn test` 217, `npm test` 148, `flutter test` 50 (11 new in
  `apartments_test.dart`: every state, both grants, the currency, a language
  switch, back, a session ended on the page), `flutter analyze`, `dart
  format`, the dictionaries regenerated unchanged, `scripts/e2e.sh` 39 of 39.
- `node tool/e2e.mjs` on a Pixel 4 AVD (Android API 37): 16 of 16, the owner
  opening the building and seeing `1A`, `€850.00`, `Occupied` (created
  vacant, made occupied by its tenant) and `Zoë Meier`.
- Walked by hand on the emulator with `scripts/phone.sh` on the `bms-e2e`
  stack: signed in on Keycloak's page, opened a building, switched to French
  on the pushed page (`Pièces 3 · Cuisines 1 · Toilettes 1`, `850,00 €`,
  `Occupé`).
- Bite-checks: with the controller ignoring `buildingId`, both new backend
  tests failed; with the active filter dropped, the listing test showed the
  past tenant. The session test failed before the key on `MaterialApp`.

**What bit**

- A session ended on a pushed page (Keycloak refusing the refresh) left the
  page over the sign-in: `home` changed under it, the pushed route stayed.
  Keyed on the session, the navigator starts over.
- A pushed page was assumed not to follow a language switch, and given a
  listener; the test passed without it. The navigator calls
  `changedExternalState` on its routes when the app rebuilds, so the
  listener went.
- The stack test tapped sign-out while the pop from the apartments was still
  animating: the buildings stay mounted under a pushed route, so waiting for
  the button proved nothing. It waits out the pop now.
- The first emulator run hung after the install: the AVD's quick-boot
  snapshot held a Chrome custom tab from an earlier walk over the app's
  task. A cold boot (`-no-snapshot`) ran it.

**Review**: one reviewer for bugs, simplicity and conventions found nothing
at high confidence; it noted the one page of 200 tenants, past ones
included, which the comment states.

**Known limitations**: a building with more than 200 tenants ever recorded
may lose an active one past the page; paging is E6.9's.

### BM-66 Phone: every list read page by page, past 200 - DONE

`PLAN.md` E6.9, widened from the buildings to every phone list (BM-73 folded
in). The phone read each list as one page of 200: a building past the 200th,
an apartment past a building's 200th, and a current tenant sorted past 200
tenants ever recorded went missing without a word.

**Decisions** (put to the user)

- **Every page up front**, as the web's `core/paging.ts::readAll`: pages of
  200 until the total, stopping at an empty page. The screens keep their
  states, and a failure on any page fails the read. Turned down: reading as
  the list scrolls, which needs a "loading more" and a "failed further down"
  state, and still reads the tenants whole to find the current ones.
- **No `active` filter on `GET /tenants`**: the phone reads every page and
  keeps the active ones. Turned down: `?active=true`, lighter on the
  network but a backend and contract change for a few pages at most.

**Built**

- `flutter_mobile_app/lib/core/paging.dart`: `readAll(client, path,
  fromJson)` and `maxLimit`. `readBuildings`, `readApartments` and
  `readActiveTenants` call it.
- Tests: `pageOf` in `test/fakes.dart` answers a request's own page; five new
  widget tests (the 201st building and apartment shown after a scroll, the
  active tenant on the second page shown on its apartment, a 500 on the
  second page of buildings and of tenants shown as a failed read).
- Docs: `PLAN.md` E6.9, `MOBILE_APP_ARCHITECTURE.md` §5, the phone's
  structure in `DIAGRAMS.md`, CONVENTIONS (`MAX_LIMIT` now kept three
  times), `RELEASE_NOTES.md`.

**Verified**

- `mvn test` 217, `npm test` 148, `flutter test` 55, `flutter analyze`,
  `dart format`, `scripts/e2e.sh` 39 of 39.
- `node tool/e2e.mjs` on a Pixel 4 AVD: 18 of 18.
- Walked by hand on the emulator against the `bms-e2e` stack, seeded as the
  demo owner with 201 more buildings, 201 apartments in the last and 202
  tenants, the current one sorting last; the API's first page held none of
  the three (checked). Signed in on Keycloak's page; `Walk 201` (the 202nd
  building, 201 apartments) at the end of the list; in it `A201` at the end,
  `Occupied`, with `Zoë Zimmer`.
- Bite-check: with `readAll` returning after the first page, the five new
  tests failed; restored, all passed.

**What bit**

- The emulator cold-booted with its default GPU mode left Keycloak's page in
  Chrome blank: logcat said `GrContext creation failed`, Chrome's GPU
  context never started. `-gpu swiftshader_indirect` painted it.

**Review**: one reviewer for bugs, simplicity and conventions found nothing
at high confidence; it noted `maxLimit` as a third copy of the page size,
now named in CONVENTIONS.
