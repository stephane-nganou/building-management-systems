# Go-live checklist

The production stack (BM-16), ticked where it was proven, then what is done on
the server itself. **Proven** items were run on the production stack on a
laptop (`BMS_DOMAIN=localhost`: Caddy's own certificate authority, everything
else as on a server) and are recorded in `IMPLEMENTATION_STATUS.md` under the
ticket named. **Deploy day** items need the server and are ticked there, with
the date, before the first owner signs up. The pilot plan around this
checklist is `GO-LIVE-PART-1.md` (BM-17); backups and the restore are
`RESTORE.md`.

`docker-compose.prod.yml` runs the whole application on one Linux server behind
[Caddy](https://caddyserver.com), which obtains and renews an HTTPS certificate
from Let's Encrypt. Everything is served from one domain:

| Path | Goes to |
|---|---|
| `/api/*` | the backend |
| `/auth/*` | Keycloak: the sign in page and the token endpoints |
| `/auth/admin*`, `/auth/realms/master*` | refused with 404 |
| anything else | the frontend |

## The stack - proven

- [x] `scripts/start-prod.sh` from fresh volumes: every service healthy
      (BM-16).
- [x] Only Caddy listens on the network: 80 and 443 (and 443/udp). Postgres, the backend
      and the frontend publish nothing; Keycloak's admin console listens on
      `127.0.0.1:8081` alone (BM-16).
- [x] HTTPS end to end; plain HTTP is redirected to HTTPS. The token issuer is
      `https://<BMS_DOMAIN>/auth/realms/bms` (BM-16).
- [x] `/auth/admin`, the admin API and the master realm answer 404, through
      `//`, `%61`, `./`, case and `%2f` variants too (BM-16, BM-18).
- [x] The session and forgery token cookies come back `Secure` (BM-16).
- [x] No demo account: the demo owner is refused; the seeded administrator
      must choose a new password on the themed page and lands on Accounts
      (BM-16).
- [x] Headers: HSTS, `X-Content-Type-Options`, `Referrer-Policy` on every
      response and `X-Frame-Options: DENY` on the app's pages (Caddy, BM-18),
      and a strict Content-Security-Policy on the app (nginx, BM-24).
- [x] Secrets have no default: every use of one in the production compose file
      is guarded with `:?`, and the backend refuses the committed client
      secret and a self-signed signing certificate (BM-24, BM-26).
- [x] It will not start without an SMTP relay (`BMS_SMTP_*`), which sends the
      address confirmation and password resets (BM-21).

## Backups - proven

- [x] The `backup` service dumps both databases on start and at 02:00 UTC
      (BM-16).
- [x] A real restore: a backup taken, the application's users deleted, both
      dumps restored with the commands in `RESTORE.md`, and the administrator
      signed in again with the password chosen before the backup (BM-16).

## Deploy day - on the server

- [ ] A Linux server with Docker and the Compose plugin; ports 80 and 443
      open and nothing else but SSH.
- [ ] DNS: the domain's `A` (and `AAAA`) record points at the server before
      the first start, so Let's Encrypt can issue.
- [ ] An SMTP relay (Brevo's free plan will do); a test mail sent from it
      first, and the domain's SPF and DKIM records checked, or the mails land
      in spam.
- [ ] `.env.production` from `.env.production.example`, every value filled
      in; each password and the client secret from `openssl rand -base64 32`.
- [ ] The invoice signing keystore in `secrets/signing.p12` (see
      [Signing invoices](#signing-invoices)).
- [ ] Started, and signed in as the administrator:

  ```bash
  git clone https://github.com/stephane-nganou/building-management-systems.git
  cd building-management-systems
  cp .env.production.example .env.production   # fill it in
  scripts/start-prod.sh
  ```

  The first start builds the images and takes a few minutes.
  `scripts/start-prod.sh` returns once every service is healthy, and fails if
  one is not. Then open
  `https://<BMS_DOMAIN>` and sign in as `BMS_ADMIN_USERNAME` with
  `BMS_ADMIN_PASSWORD`. Keycloak asks for a new password straight away; the
  one in `.env.production` works only once. From the **Accounts** screen, sign
  owners up. A new realm has no other user: the demo accounts of the
  development stack (`docker/keycloak/users-demo.json`) never reach
  production.
- [ ] The backups copied off the server every night (`RESTORE.md`), and the
      first night's files seen there.
- [ ] A restore rehearsed once on the server, and its line added to
      `RESTORE.md`'s log.
- [ ] Monitoring: an uptime check on `https://<BMS_DOMAIN>`. There is no
      alerting in the stack itself (`BACKEND_ARCHITECTURE.md`, Known
      limitations).

## Every release

There are no released images yet: the server builds them from a checkout
(phase 6 of `REFACTORING.md` adds releases). So a release is:

- [ ] A backup taken first (`RESTORE.md`).
- [ ] On the server: `git pull`, then `scripts/start-prod.sh`. Flyway migrates
      the database when the backend starts, and `keycloak-sync` applies any
      change to `docker/keycloak/realm-bms.json`; users are never replaced.
- [ ] A sign in and an invoice PDF; `scripts/logs-prod.sh backend` clean.

Going back is a `git checkout` of the previous commit and another start, and
only while no migration ran (Flyway is forward only).

## Signing invoices

Every issued invoice is signed as it is downloaded (BM-26), with the key in
`secrets/signing.p12`: a PKCS12 keystore holding one private key and its
certificate chain. Its password is `BMS_SIGNING_KEYSTORE_PASSWORD`, unquoted in
`.env.production` (the `grep` below would keep the quotes). The backend refuses
to start without either.

For PDF readers to show the signature as trusted, buy a document signing
certificate from a certificate authority on Adobe's Approved Trust List and
export it with its chain as `.p12`. Until then, a certificate of your own works,
and readers show the signature as valid but its signer as unknown:

```bash
BMS_SIGNING_KEYSTORE_PASSWORD=$(grep '^BMS_SIGNING_KEYSTORE_PASSWORD=' .env.production | cut -d= -f2-)
mkdir -p secrets && chmod 700 secrets
openssl req -x509 -newkey rsa:3072 -sha256 -days 3650 -nodes \
  -subj "/CN=Hausbuch" -addext "keyUsage=critical,digitalSignature,nonRepudiation" \
  -keyout secrets/key.pem -out secrets/cert.pem
openssl pkcs12 -export -inkey secrets/key.pem -in secrets/cert.pem \
  -out secrets/signing.p12 -passout pass:"$BMS_SIGNING_KEYSTORE_PASSWORD"
rm secrets/key.pem secrets/cert.pem
# The backend reads it as an unprivileged user; the directory keeps others out.
chmod 644 secrets/signing.p12
```

Replacing the file and restarting the backend changes the key. Invoices are
signed again at every download, so nothing already issued needs redoing.

## On the server

**Keycloak's admin console** is not on the internet. Open an SSH tunnel and
browse to it locally:

```bash
ssh -L 8081:localhost:8081 <user>@<server>
# then http://localhost:8081/auth/admin, as KEYCLOAK_ADMIN / KEYCLOAK_ADMIN_PASSWORD
```

**Logs** (BM-28). Every service logs to Docker, rotated at 10 MB, five files
each:

```bash
scripts/logs-prod.sh               # follow every service, live
scripts/logs-prod.sh backend       # follow one
scripts/logs-prod.sh --save        # write them to logs/<date-time>.log
scripts/logs-prod.sh --viewer      # the web viewer; --viewer-off stops it
ssh -L 9999:localhost:9999 <user>@<server>   # then http://localhost:9999
```

`COMPOSE_PROFILES=logs` in `.env.production` starts the viewer with the stack
instead. It lists only this stack's containers, and its container actions and
shell are left off, as they are by default. It holds the Docker socket, though,
which is as good as root on the server, so keep it on localhost and behind the
tunnel.

**Stopping**: `scripts/stop-prod.sh`. Data, certificates and backups are kept.
`docker compose -f docker-compose.prod.yml down -v` would delete the database
and the certificates; do not run it on a live server.
