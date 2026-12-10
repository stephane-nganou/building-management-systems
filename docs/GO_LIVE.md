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

- [x] `scripts/prod.sh up -d --wait` from fresh volumes: every service
      healthy (BM-16, BM-38).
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
- [x] Only Caddy names the client: its address is pinned (`172.29.38.5`),
      and the backend and Keycloak believe `X-Forwarded-For` from it alone. A
      container on the network forging the header is counted as itself, and
      `scripts/check-proxy-pins.sh` (CI) fails when the three disagree (BM-38).
- [x] Every container drops every capability (`cap_drop: [ALL]`,
      `no-new-privileges`) and adds back only those seen to fail without:
      Postgres five, nginx three, the rest none (BM-38).

## Releases - proven

- [x] `scripts/release-mac.sh` refuses a dirty tree, a version with no
      section in `RELEASE_NOTES.md` and a version already published (BM-38).
- [x] A release built for amd64 and arm64, pushed to Docker Hub, and deployed
      on the production stack by pulling it, as in [Every
      release](#every-release) (BM-38).

## Backups - proven

- [x] `scripts/backup.sh` dumps both databases, encrypts them with `age`,
      copies them to an `rclone` remote and prunes the local copies; a remote
      with no recipient is refused before anything is written, a failed dump
      leaves no file, and a failed copy prunes nothing and exits 1 (BM-38).
- [x] `scripts/backup-age.sh` fails on a backup that is too old or plain
      (BM-38).
- [x] `scripts/restore-drill.sh` restores the newest backup into a throwaway
      Postgres and checks it; its first run is in `RESTORE.md`'s log (BM-38).
- [x] A real restore with the block in `RESTORE.md`: data changed after the
      backup was undone in both databases, the owner signing in with the
      password from before it (BM-16, again BM-38). The block stops before
      anything is dropped on a wrong path, a wrong key or a truncated dump.

## Deploy day - on the server

- [ ] A Linux server with Docker and the Compose plugin; ports 80 and 443
      open and nothing else but SSH.
- [ ] DNS: the domain's `A` (and `AAAA`) record points at the server before
      the first start, so Let's Encrypt can issue.
- [ ] An SMTP relay (Brevo's free plan will do); a test mail sent from it
      first, and the domain's SPF and DKIM records checked, or the mails land
      in spam.
- [ ] `.env.prod` from `.env.prod.example`, every value filled in; each
      password and the client secret from `openssl rand -base64 32`, and
      `BMS_VERSION` the newest release in `RELEASE_NOTES.md`. The
      `BMS_CONTACT_*` values are the operator's own: the landing page shows
      them to every visitor.
- [ ] The invoice signing keystore in `secrets/signing.p12` (see
      [Signing invoices](#signing-invoices)).
- [ ] Started, and signed in as the administrator:

  ```bash
  git clone https://github.com/stephane-nganou/building-management-systems.git
  cd building-management-systems
  cp .env.prod.example .env.prod   # fill it in
  scripts/prod.sh pull && scripts/prod.sh up -d --wait
  ```

  The server pulls the released images and builds nothing (`docker login`
  first if the Docker Hub repository is private). `up --wait` returns once
  every service is healthy, and fails if one is not. Then open
  `https://<BMS_DOMAIN>` and sign in as `BMS_ADMIN_USERNAME` with
  `BMS_ADMIN_PASSWORD`. Keycloak asks for a new password straight away; the
  one in `.env.prod` works only once. From the **Accounts** screen, sign
  owners up. A new realm has no other user: the demo accounts of the
  development stack (`docker/keycloak/users-demo.json`) never reach
  production.
- [ ] Backups (`RESTORE.md`): `apt install age rclone`; a key made with
      `age-keygen` on another machine, its public key as
      `BMS_BACKUP_AGE_RECIPIENT` and its private key kept off the server and
      the remote; the off-site target chosen, an `rclone config` remote made
      for it with a lifecycle rule, and named in `BMS_BACKUP_REMOTE`.
- [ ] Both cron lines installed (`crontab -e`), `backup-age.sh` with an
      alert on failure:

  ```bash
  17 2 * * * /home/bms/building-management-systems/scripts/backup.sh >> /home/bms/backup.log 2>&1
  47 2 * * * /home/bms/building-management-systems/scripts/backup-age.sh || <alert>
  ```

- [ ] The first night's files seen on the remote.
- [ ] `scripts/restore-drill.sh` run once on the server, with the private key
      fetched for it and deleted after, and its line added to `RESTORE.md`'s
      log.
- [ ] Monitoring: an uptime check on `https://<BMS_DOMAIN>`. There is no
      alerting in the stack itself (`BACKEND_ARCHITECTURE.md`, Known
      limitations).

## Every release

The server runs released images and builds nothing (BM-38). A release is cut
from `main`:

- [ ] A `## vX.Y.Z - date` section in `RELEASE_NOTES.md`, from `## Unreleased`,
      merged; then, on a clean checkout of `main`,
      `scripts/release-mac.sh vX.Y.Z` (or `release-windows.ps1`). It refuses
      a dirty tree, a version with no section and one already published, and
      pushes both images only once both are built.
- [ ] On the server: `scripts/backup.sh` first; `git pull`, for the compose
      file, the Caddyfile and the realm the release was cut with;
      `BMS_VERSION=vX.Y.Z` in `.env.prod`; then
      `scripts/prod.sh pull && scripts/prod.sh up -d --wait`. Flyway migrates
      the database when the backend starts, and `keycloak-sync` applies any
      change to `docker/keycloak/realm-bms.json`; users are never replaced.
- [ ] A sign in and an invoice PDF; `scripts/prod.sh logs backend` clean.

Going back is the previous `BMS_VERSION` and another `up`, with the checkout
at its commit, and only while no migration ran (Flyway is forward only).

## Signing invoices

Every issued invoice is signed as it is downloaded (BM-26), with the key in
`secrets/signing.p12`: a PKCS12 keystore holding one private key and its
certificate chain. Its password is `BMS_SIGNING_KEYSTORE_PASSWORD`, unquoted in
`.env.prod` (the `grep` below would keep the quotes). The backend refuses
to start without either.

For PDF readers to show the signature as trusted, buy a document signing
certificate from a certificate authority on Adobe's Approved Trust List and
export it with its chain as `.p12`. Until then, a certificate of your own works,
and readers show the signature as valid but its signer as unknown:

```bash
BMS_SIGNING_KEYSTORE_PASSWORD=$(grep '^BMS_SIGNING_KEYSTORE_PASSWORD=' .env.prod | cut -d= -f2-)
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

Each signature is dated by a timestamp authority, DigiCert's
(`http://timestamp.digicert.com`) unless `BMS_SIGNING_TSA_URL` names another,
and carries the certificates and OCSP answers to check it once the
certificate has expired (PAdES B-T and B-LT, BM-55). The backend asks both
at every download, over the internet. When either cannot be reached, the
invoice is still signed, without them, and the backend log says
`Signing without a timestamp` or `Signing without long term validation data`.

## On the server

**Keycloak's admin console** is not on the internet. Open an SSH tunnel and
browse to it locally:

```bash
ssh -L 8081:localhost:8081 <user>@<server>
# then http://localhost:8081/auth/admin, as KEYCLOAK_ADMIN / KEYCLOAK_ADMIN_PASSWORD
```

**Logs** (BM-28). Every service logs to Docker, rotated at 10 MB, five files
each, read through `scripts/prod.sh`:

```bash
scripts/prod.sh logs -f --tail 100           # follow every service, live
scripts/prod.sh logs -f backend              # follow one
scripts/prod.sh logs --no-color --timestamps > logs/$(date +%Y%m%d-%H%M%S).log
scripts/prod.sh --profile logs up -d logs    # the web viewer
scripts/prod.sh --profile logs rm --stop --force logs   # and off again
ssh -L 9999:localhost:9999 <user>@<server>   # then http://localhost:9999
```

`COMPOSE_PROFILES=logs` in `.env.prod` starts the viewer with the stack
instead. It lists only this stack's containers, and its container actions and
shell are left off, as they are by default. It holds the Docker socket, though,
which is as good as root on the server, so keep it on localhost and behind the
tunnel.

**Stopping**: `scripts/prod.sh --profile logs down`. Data, certificates and
backups are kept. `scripts/prod.sh down -v` would delete the database and the
certificates; do not run it on a live server.
