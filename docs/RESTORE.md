# Backups and restore

A backup never restored is not a backup. The drill below is run before the
first owner signs up, after any change to the backup or to the schema's shape,
and once a quarter, and every run is a dated line in the [log](#log).

## What is backed up

`scripts/backup.sh` (BM-38), from the server's cron at night and by hand
before every release, writes two files to `BMS_BACKUP_DIR` with the same UTC
stamp:

| File | What | How |
|---|---|---|
| `bms-db-<stamp>.sql.gz.age` | the application's database: owners, buildings, tenants, invoices, expenses, metrics | `pg_dump --no-owner --no-privileges` in the postgres container, gzip, `age` |
| `bms-keycloak-<stamp>.sql.gz.age` | Keycloak's database: the realm, the accounts and their passwords | the same |

Both have to be restored together, from the same moment: the application keys
every record on the Keycloak user's id, so one without the other leaves
accounts that cannot find their buildings. Invoice PDFs are not stored: they
are rendered and signed at every download (BM-26), so the databases are all
there is.

Each file is encrypted to `BMS_BACKUP_AGE_RECIPIENT` with `age`, copied to
`BMS_BACKUP_REMOTE` with `rclone`, and deleted locally after
`BMS_BACKUP_KEEP_DAYS` (14). Each is written as `.partial` and renamed only
when whole, so a half written file never looks complete. A failed copy is
said, exits 1 and prunes nothing, since the local copies may then be the only
ones. The remote keeps them as long as its own lifecycle rule says (30 days,
say).

**A plain backup never leaves the server.** With a remote and no recipient,
`backup.sh` exits 1 before writing anything; with neither it writes plain
files and says so on every run. The scripts read only the `BMS_*` settings of
`.env.prod` (`scripts/env.sh`), so `rclone` never sees a database or SMTP
password.

**The private key** (`age-keygen`'s output) is kept off the server and off the
remote, in a password manager, say: whoever holds both a backup and the key
holds every tenant's name and every account's password hash. It is fetched
only for a drill or a restore, and deleted after.

`scripts/backup-age.sh`, from cron after the backup, fails when the newest of
either file is older than `BMS_BACKUP_MAX_AGE_HOURS` (26) or not encrypted,
so a backup that silently stopped is noticed the next morning. The two cron
lines are in `GO_LIVE.md`, Deploy day.

Backups are nightly: up to a day of changes is lost with the server.

## The drill

```bash
BMS_DRILL_AGE_IDENTITY=~/backup-key.txt scripts/restore-drill.sh
```

`scripts/restore-drill.sh` restores the newest backup into a throwaway
Postgres, never over production, and checks it:

1. **Production's own Postgres image**, read from `docker-compose.prod.yml`,
   on no network: nothing is published or reachable.
2. **Both files load whole or not at all**: each into its database with
   `ON_ERROR_STOP` in a single transaction, the Keycloak file the one of the
   same stamp as the application's.
3. **They hold what they should**: users, buildings, apartments, tenants,
   invoices, expenses and the people in the `bms` realm are counted. No user,
   no building or no account is a dump of the wrong database, and fails,
   unless `BMS_DRILL_ALLOW_EMPTY=1` says there is no owner yet.
4. **The schema is the running image's**: Flyway's newest applied migration
   is the newest one `BMS_IMAGE_REPOSITORY:BMS_VERSION-backend` carries, so
   the backend would start on it without migrating.

The container is removed however the drill ends. It prints a line for the
log below.

## A real restore

When a database is lost or wrong. Everything since the backup is lost with
it. Fetch the private key, pick the stamp of the newest pair, and run the
whole block from the checkout. It is a subshell that stops at the first
failure, and it decrypts both files and checks each is a whole dump before
anything is stopped or dropped: a wrong path or key once left both databases
dropped and loaded with nothing (BM-38).

```bash
(
  set -euo pipefail
  STAMP=<stamp>  DIR=~/bms-backups  KEY=~/backup-key.txt  APP_DB=bms  # your POSTGRES_DB
  T="$(mktemp -d)"                   # yours alone; removed however the block ends
  trap 'rm -rf "$T"' EXIT
  for part in db keycloak; do
    age -d -i "$KEY" "$DIR/bms-$part-$STAMP.sql.gz.age" | gunzip > "$T/$part.sql"
    grep -q -- '-- PostgreSQL database dump complete' "$T/$part.sql"
  done
  restore() {
    scripts/prod.sh exec -T postgres sh -c \
      'dropdb -U "$POSTGRES_USER" --force "$1" && createdb -U "$POSTGRES_USER" "$1" &&
       psql -q -v ON_ERROR_STOP=1 --single-transaction -U "$POSTGRES_USER" -d "$1"' sh "$1" < "$2"
  }
  scripts/prod.sh stop backend keycloak
  restore "$APP_DB" "$T/db.sql"
  restore keycloak "$T/keycloak.sql"
  scripts/prod.sh up -d --wait
  rm "$KEY"
)
```

The key is deleted only once the restore succeeded; the decrypted dumps
always. Run the block as it stands: followed by `&&` or `||`, a subshell no
longer stops at a failure, since bash ignores `set -e` in a command whose
status is tested (BM-38). A plain backup (no `BMS_BACKUP_AGE_RECIPIENT`) is read with `cat` in
place of `age -d -i "$KEY"`, and its name has no `.age`.

If it stops after a database was dropped, fix the cause and run it again: it
starts from the backup files every time. The backend runs Flyway on start, so
a dump from an older release is migrated forward; never restore a dump newer
than the running image.

## Log

| Date | Backup restored | What it held | By |
|---|---|---|---|
| 2026-10-01 | both dumps of the production stack on a laptop (`BMS_DOMAIN=localhost`), taken after the application's users were made; a real restore over it, with BM-16's `pg_restore` commands | the users deleted after the backup were back, and the administrator signed in with the password chosen before it | Claude (BM-16) |
| 2026-12-08 | bms-db-20261208T155841Z.sql.gz.age, bms-keycloak-20261208T155841Z.sql.gz.age, of the production stack on a laptop moved from `main`'s build-on-server stack to the published v1.1.0, sent to a folder remote; the first `restore-drill.sh`, then a real restore with the block above over data changed after the backup | 2 users, 1 building, 1 apartment, 1 tenant, 1 invoice, 3 expenses, 2 accounts; at V11, as `greatness/bms:v1.1.0-backend`. After the real restore the two expenses deleted after the backup were back, and the owner signed in with the password from before it | Claude (BM-38) |

None has been run on a server yet.
