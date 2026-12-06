# Backups and restore

A backup never restored is not a backup. The restore below was rehearsed on the
production stack on a laptop for BM-16; there is no drill script yet (phase 6
of `REFACTORING.md`, BM-38, adds one, with encryption and an off-site copy).
Every restore run from then on is a dated line in the [log](#log).

## What is backed up

The `backup` service of `docker-compose.prod.yml` (`docker/backup/backup.sh`)
dumps two databases when it starts and every night at 02:00 UTC, into
`backups/` next to the compose file:

| File | What | How |
|---|---|---|
| `bms-<stamp>.dump` | the application's database: owners, buildings, tenants, invoices, expenses, metrics | `pg_dump --format=custom` in the `backup` container |
| `keycloak-<stamp>.dump` | Keycloak's database: the realm, the accounts and their passwords | the same |

Each is written to a `.partial` file and moved into place, so a half written
dump never looks complete. Dumps older than `BACKUP_KEEP_DAYS` (14) are
deleted. Both have to be restored together, from the same moment: the
application keys every record on the Keycloak user's id, so one without the
other leaves accounts that cannot find their buildings.

**They are on the same disk as the database.** Copy them somewhere else, for
example with a nightly `rsync` or `rclone` from another machine. They are not
encrypted; whoever holds them holds every tenant's name and every account's
password hash. Invoice PDFs are not stored: they are rendered and signed at
every download (BM-26), so the database is all there is.

Backups are nightly: up to a day of changes is lost with the server.

## The drill

None yet. Until phase 6 brings `scripts/restore-drill.sh`, rehearse
[a real restore](#a-real-restore) on a copy of the stack (a laptop with
`BMS_DOMAIN=localhost`), never over production, and log it.

## A real restore

When the database is lost or wrong. Everything since the backup is lost with
it. Stop what writes to the databases, restore both dumps from the same
moment, and start again:

```bash
C="docker compose -f docker-compose.prod.yml --env-file .env.production"
$C stop backend keycloak
$C exec -T postgres pg_restore --clean --if-exists -U bms -d bms      < backups/bms-<stamp>.dump
$C exec -T postgres pg_restore --clean --if-exists -U bms -d keycloak < backups/keycloak-<stamp>.dump
$C start keycloak backend
```

Use `-U` with your `POSTGRES_USER` if you changed it. The backend runs Flyway on
start, so a dump from an older release is migrated forward; never restore a
dump newer than the running code.

## Log

| Date | Backup restored | What it held | By |
|---|---|---|---|
| 2026-10-01 | both dumps of the production stack on a laptop (`BMS_DOMAIN=localhost`), taken after the application's users were made; a real restore over it, with the commands above | the users deleted after the backup were back, and the administrator signed in with the password chosen before it | Claude (BM-16) |

None has been run on a server yet.
