# Migration fix: DBs that applied the removed V8

**Who needs this:** any database whose `flyway_schema_history` shows
`8 | grid seed publish grant | 939758108` (the `V8__grid_seed_publish_grant.sql`
file from Data-Dev, since removed by the backend). Zac's local DB is one.

**Why it fails:** the repo now ships the backend's files, so `make migrate`
stops at validation:

```
Migration checksum mismatch for migration version 1   (applied -662048746, file -608642672)
Migration checksum mismatch for migration version 8   (applied  939758108, file  755378220)
```

- V1: the backend added `CREATE EXTENSION IF NOT EXISTS postgis_raster` (h3_postgis needs it).
- V8: the DB ran the grid seed + publish REVOKE; the repo's V8 is `V8__grants.sql`.

`flyway repair` only rewrites the history rows. It does **not** run the new
V1/V8 SQL, so replay their effects first (both are idempotent).
The leftover seeded grid rows are harmless: `reference_geo` upserts the
same cells with `grid_version = h3-4.1.1/nyc-bbox-v1`.

## Steps (from `data-platform/`)

```bash
set -a; . ../.env; set +a
# a function, not a string variable: zsh does not word-split a command stored in a variable
psql_() { docker compose -f ../docker-compose.yml exec -T postgis psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$@"; }

# 1. Replay what the new V1 and V8 add (idempotent)
psql_ -c "CREATE EXTENSION IF NOT EXISTS postgis_raster"
psql_ < ../backend/app/src/main/resources/db/migration/V8__grants.sql

# 2. Realign checksums/descriptions of applied V1 and V8 with the files
docker compose -f ../docker-compose.yml run --rm migrate repair

# 3. Apply V9
make migrate

# 4. Check: V8 = grants 755378220, V9 present, reader cannot publish
psql_ -c "SELECT version, description, checksum FROM flyway_schema_history ORDER BY installed_rank" \
      -c "SELECT has_function_privilege('citypulse_reader','ops.publish(uuid,text[])','EXECUTE') AS reader_can_publish"
```

Expected: 9 rows, V1 `-608642672`, V8 `grants 755378220`, V9 `publish revoke
and cluster variable`; `reader_can_publish = f`.

Rehearsed on a throwaway `citypulse/postgis-h3:17-3.5` container migrated with
the Data-Dev files: steps 1–3 succeed, `flyway validate` passes, 24,320 seeded
cells kept. Applied to Zac's local DB on 2026-12-03: V9 applied, `reader_can_publish = f`.

**Alternative (throws away local data):** `make down`, remove the `pgdata`
volume, `make up migrate db-roles`, then re-run ingestion and `make reference-geo`.
