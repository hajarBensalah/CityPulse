# Shared Table Contract — Hotspots v1

**Status:** Draft for review  
**Date:** 2026-12-02  
**Supersedes:** hotspots-v0 (2026-12-01)  
**Authors:** Zac (data platform), [teammate] (backend)  
**Purpose:** Define the PostGIS tables that Spark jobs write and the Spring Boot
backend reads for Use Case 1 (accident hotspot mapping).

---

## Changelog v0 → v1

| # | Change | Why |
|---|--------|-----|
| 1 | `window` renamed to **`time_window`** in `cell_gistar` and `cluster` | `WINDOW` is a reserved word in PostgreSQL; every query would need quotes |
| 2 | H3 `cell_id` is now **lowercase** hex: `lower(hex(...))` | h3-java `h3ToString` and h3-pg emit lowercase; string comparisons must match |
| 3 | New schema **`staging`** + SQL function **`ops.publish()`** | Spark's JDBC writer commits per partition, so "DELETE + INSERT in one transaction" cannot be done from `df.write.jdbc`. Spark writes to staging; one SQL transaction swaps data into `hotspots.*` |
| 4 | New table **`ops.published_run`** | Backend needs to know which run is live for each table |
| 5 | New table **`ops.pipeline_rejection`** | Rejection counts by reason, not only a total |
| 6 | `ops.pipeline_run`: added `grid_version`, `h3_resolution`, `error_message`; counts nullable while `RUNNING` | Facts are traceable to the grid through `run_id` without repeating the version on every fact row |
| 7 | `ops.source_snapshot`: added `source_uri`, `format`; `UNIQUE (source, checksum)` | The CSV and SODA-JSON downloads of the same data have different checksums |
| 8 | `month_completeness.baseline_median` is now `NUMERIC(10,1)` | Median of an even number of values can be fractional |
| 9 | Explicit rule for **zero-count cells** (sparse facts) | Gi* needs zeros; the contract now says who fills them in |
| 10 | CHECK constraints on every table | Bad rows fail at write time, not in the API |
| 11 | Index list fixed | Improvements accepted; separate `cell_month_fact(cell_id)` index dropped (PK covers it) |
| 12 | DB roles **`citypulse_writer`** and **`citypulse_reader`** | Spark can write; backend can only read |
| 13 | "Open Questions" split into **Decisions** (resolved) and **Open Questions** (still open) | |

---

## Conventions

- **Writes go through staging and are published atomically.** Spark never
  writes to `hotspots.*` or `ref.*` directly. It writes to `staging.*`, then
  calls `ops.publish()`, which validates and swaps the data into the target
  tables in one transaction. Readers keep seeing the previous rows (MVCC)
  until that transaction commits. See [Load protocol](#load-protocol).
- **Spark never applies business weights.** The jobs produce raw counts and
  raw statistical outputs. Severity scoring, ranking, trend labels and
  p-value correction are the backend's responsibility.
- **Windows are named strings** in a column called `time_window`. Valid
  values: `last36m`, `2023`, `2024`, `2025`, `2026`. The backend knows the date
  range each name covers. Adding a window (e.g. `2027`) is a contract change
  and a migration (the CHECK list is closed).
- **H3 cell IDs are stored as lowercase `TEXT`.** Sedona's
  `ST_H3CellIDs(geom, 9, false)` returns `Array<Long>`. Spark converts with
  `lower(hex(cell))`. Example: `617733123873701887` → `892a100d67bffff`.
  Always 15 characters at resolution 9. This is the format h3-java
  (`h3ToString`) and h3-pg (`h3index::text`) produce, so the backend can use
  it directly.
- **Timestamps are `TIMESTAMPTZ`** (UTC). Month columns are `DATE`, always
  the first of the month, enforced by `CHECK (month = date_trunc('month', month)::date)`.
- **`run_id`** on every fact table links to `ops.pipeline_run` for lineage.
  The grid version and H3 resolution of a fact row are read from its run.
- **Enumerations use CHECK constraints**, not lookup tables (see Decisions).
- **Counts are never negative.** Every `n_*` column has `CHECK (n_* >= 0)`.

---

## Roles

| Role | Used by | Privileges |
|------|---------|------------|
| `citypulse_writer` | Spark jobs, ingestion script | `INSERT, UPDATE, DELETE, TRUNCATE, SELECT` on `staging.*`; `INSERT, UPDATE, SELECT` on `ops.source_snapshot`, `ops.pipeline_run`, `ops.pipeline_rejection`; `EXECUTE` on `ops.publish`; `SELECT` on `ref.*`, `hotspots.*`. **No direct write** on `ref.*`, `hotspots.*`, `ops.published_run` |
| `citypulse_reader` | Spring Boot backend | `SELECT` on `ref.*`, `ops.*`, `hotspots.*`. Nothing else |
| owner (`citypulse_owner`) | Flyway only | Owns all objects. `ops.publish` is `SECURITY DEFINER` owned by this role, so the writer can publish without direct write grants on targets |

Both login roles are `NOLOGIN` group roles in migrations; the actual login
users and passwords are created per environment (docker-compose / secrets),
never in a migration.

---

## Schema: `ref` (reference / geographic)

### `ref.nta`

Neighborhood Tabulation Areas — NYC DCP boundaries.

| Column     | Type                           | Notes                           |
| ---------- | ------------------------------ | ------------------------------- |
| `nta_code` | `TEXT PRIMARY KEY`             | e.g. `BK0101`                   |
| `nta_name` | `TEXT NOT NULL`                | e.g. `Williamsburg`             |
| `borough`  | `TEXT NOT NULL`                | See borough list below          |
| `geom`     | `GEOMETRY(MultiPolygon, 4326) NOT NULL` | NTA boundary polygon   |

**Constraints:** `CHECK (borough IN ('MANHATTAN','BROOKLYN','QUEENS','BRONX','STATEN ISLAND'))`  
**Indexes:** GiST on `geom`  
**Writer:** Spark (`reference_geo` job, via staging)  
**Reader:** Backend (spatial joins, map tiles)

### `ref.h3_cell`

Pre-computed H3 resolution-9 grid covering the NYC bounding box, joined to NTAs.

| Column         | Type                          | Notes                                |
| -------------- | ----------------------------- | ------------------------------------ |
| `cell_id`      | `TEXT PRIMARY KEY`            | Lowercase H3 hex, e.g. `892a100d67bffff` |
| `resolution`   | `SMALLINT NOT NULL`           | Always `9` in v1                     |
| `geom`         | `GEOMETRY(Polygon, 4326) NOT NULL` | H3 cell boundary                |
| `nta_code`     | `TEXT`                        | FK → `ref.nta`. Null if the cell is outside every NTA (water, etc.) |
| `borough`      | `TEXT`                        | Denormalized from NTA for fast filtering; null when `nta_code` is null |
| `grid_version` | `TEXT NOT NULL`               | H3 library + grid build label, e.g. `h3-4.1.0/nyc-bbox-v1` |

**Constraints:**
- `CHECK (cell_id ~ '^[0-9a-f]{15}$')`
- `CHECK (resolution = 9)`
- `CHECK ((nta_code IS NULL) = (borough IS NULL))`

**Indexes:** GiST on `geom`; B-tree on `nta_code`  
**Writer:** Flyway `V8` seeds the bare grid (`nta_code`/`borough` null) from
the padded NYC bbox; Spark (`reference_geo` job, via staging) later fills
`nta_code`/`borough` through `ops.publish`'s upsert.  
**Reader:** Backend (lookups, map rendering, spatial aggregation)

**Coverage rule:** the grid covers the whole NYC bounding box, not just land,
so every crash point inside the bbox maps to a cell that exists here. A crash
whose cell is still missing from the grid is counted as unlocated, never
inserted with a dangling `cell_id`.

---

## Schema: `ops` (operational metadata)

### `ops.source_snapshot`

Tracks each downloaded dataset file.

| Column         | Type                   | Notes                              |
| -------------- | ---------------------- | ---------------------------------- |
| `snapshot_id`  | `UUID PRIMARY KEY`     | `DEFAULT gen_random_uuid()` or generated by the ingestion script |
| `source`       | `TEXT NOT NULL`        | Dataset identifier, e.g. `nyc-collisions-h9gi` |
| `source_uri`   | `TEXT NOT NULL`        | Where the file came from (download URL or SODA query) |
| `format`       | `TEXT NOT NULL`        | `csv`, `soda-json`, `geojson`, `shapefile` |
| `checksum`     | `TEXT NOT NULL`        | SHA-256 hex digest of the raw file (lowercase, 64 chars) |
| `retrieved_at` | `TIMESTAMPTZ NOT NULL` | When the file was downloaded       |
| `data_as_of`   | `DATE`                 | Last data date in the file, if known |
| `row_count`    | `INTEGER NOT NULL`     | Rows in the raw file               |

**Constraints:**
- `UNIQUE (source, checksum)` — re-downloading an identical file reuses the existing snapshot
- `CHECK (format IN ('csv','soda-json','geojson','shapefile'))`
- `CHECK (checksum ~ '^[0-9a-f]{64}$')`
- `CHECK (row_count >= 0)`

**Writer:** ingestion script / Spark (`citypulse_writer`, direct insert)  
**Reader:** Backend (data freshness display), Spark (idempotency check)

### `ops.pipeline_run`

One row per Spark job execution.

| Column           | Type                   | Notes                              |
| ---------------- | ---------------------- | ---------------------------------- |
| `run_id`         | `UUID PRIMARY KEY`     | Generated at job start             |
| `job`            | `TEXT NOT NULL`        | `reference_geo`, `collisions`, `gistar`, `cluster` |
| `git_sha`        | `TEXT NOT NULL`        | Commit hash of the job code        |
| `spark_version`  | `TEXT NOT NULL`        | e.g. `4.0.5`                       |
| `sedona_version` | `TEXT NOT NULL`        | e.g. `1.9.1`                       |
| `method_version` | `TEXT NOT NULL`        | Versioned label for the transformation logic, e.g. `collisions-v1` |
| `grid_version`   | `TEXT NOT NULL`        | Same value as `ref.h3_cell.grid_version` the run used |
| `h3_resolution`  | `SMALLINT NOT NULL`    | `9` in v1                          |
| `snapshot_id`    | `UUID NOT NULL`        | FK → `ops.source_snapshot`. Derived jobs (`gistar`, `cluster`) use the snapshot of the `collisions` run they read |
| `rows_read`      | `INTEGER`              | Null while `RUNNING`               |
| `rows_valid`     | `INTEGER`              | Rows kept (includes unlocated crashes, which are valid and counted in `unlocated_month`) |
| `rows_rejected`  | `INTEGER`              | Rows dropped entirely; broken down in `ops.pipeline_rejection` |
| `status`         | `TEXT NOT NULL`        | `RUNNING`, `SUCCESS`, `FAILED`     |
| `error_message`  | `TEXT`                 | Set when `FAILED`                  |
| `started_at`     | `TIMESTAMPTZ NOT NULL` |                                    |
| `finished_at`    | `TIMESTAMPTZ`          | Null while `RUNNING`               |

**Constraints:**
- `CHECK (status IN ('RUNNING','SUCCESS','FAILED'))`
- `CHECK (h3_resolution = 9)`
- `CHECK ((status = 'RUNNING') = (finished_at IS NULL))`
- `CHECK (finished_at IS NULL OR finished_at >= started_at)`
- `CHECK (status <> 'SUCCESS' OR (rows_read IS NOT NULL AND rows_valid IS NOT NULL AND rows_rejected IS NOT NULL))`
- `CHECK (rows_read IS NULL OR rows_valid IS NULL OR rows_rejected IS NULL OR rows_valid + rows_rejected = rows_read)`
- `CHECK (rows_read >= 0 AND rows_valid >= 0 AND rows_rejected >= 0)`

**Writer:** Spark inserts the row as `RUNNING` and may set it to `FAILED`.
**Only `ops.publish()` sets `SUCCESS`**, in the same transaction as the publish.  
**Reader:** Backend (pipeline health dashboard)

### `ops.pipeline_rejection`

Rejected rows per run, broken down by reason.

| Column    | Type              | Notes                                  |
| --------- | ----------------- | -------------------------------------- |
| `run_id`  | `UUID NOT NULL`   | FK → `ops.pipeline_run` (`ON DELETE CASCADE`) |
| `reason`  | `TEXT NOT NULL`   | See list below                         |
| `n_rows`  | `INTEGER NOT NULL`| `CHECK (n_rows > 0)` — omit reasons with zero rows |

**PK:** `(run_id, reason)`  
**Constraint:** `CHECK (reason IN ('MISSING_ID','DUPLICATE_ID','INVALID_DATE','NEGATIVE_COUNT','INCONSISTENT_INJURY_TOTAL','UNPARSEABLE_ROW'))`  
**Rule:** `SUM(n_rows)` for a run must equal `pipeline_run.rows_rejected`;
`ops.publish()` checks this.  
**Writer:** Spark (direct insert, before calling publish)  
**Reader:** Backend (data quality panel)

> Null, `(0,0)` and out-of-bbox coordinates are **not** rejections. Those
> crashes are valid; they are counted in `hotspots.unlocated_month`.
> Whether `INCONSISTENT_INJURY_TOTAL` (227 rows in the profile) rejects the
> row or keeps it is a `collisions` job decision recorded by its
> `method_version`.

### `ops.published_run`

Which run is live for each published table.

| Column         | Type                   | Notes                              |
| -------------- | ---------------------- | ---------------------------------- |
| `table_name`   | `TEXT PRIMARY KEY`     | Qualified name, e.g. `hotspots.cell_month_fact` |
| `run_id`       | `UUID NOT NULL`        | FK → `ops.pipeline_run`            |
| `published_at` | `TIMESTAMPTZ NOT NULL` | Commit time of the publish         |

**Constraint:** `CHECK (table_name IN ('ref.nta','ref.h3_cell','hotspots.cell_month_fact','hotspots.unlocated_month','hotspots.month_completeness','hotspots.cell_gistar','hotspots.cluster','hotspots.street_month_fact'))`  
**Writer:** `ops.publish()` only  
**Reader:** Backend (show "data as of", cache keys, invalidate on change)

---

## Schema: `hotspots` (use case 1 fact tables)

All FKs: `cell_id` → `ref.h3_cell`, `run_id` → `ops.pipeline_run`.
All `month` columns: `CHECK (month = date_trunc('month', month)::date)`.

### `hotspots.cell_month_fact`

Core fact table: crash counts per H3 cell per month.

| Column           | Type               | Notes                             |
| ---------------- | ------------------ | --------------------------------- |
| `cell_id`        | `TEXT NOT NULL`    | FK → `ref.h3_cell`                |
| `month`          | `DATE NOT NULL`    | First of month, e.g. `2026-01-01` |
| `n_fatal`        | `INTEGER NOT NULL` | Crashes where `persons_killed > 0` |
| `n_injury`       | `INTEGER NOT NULL` | Crashes where `persons_injured > 0` and no fatalities |
| `n_no_injury`    | `INTEGER NOT NULL` | Crashes with no injuries or deaths |
| `n_cyclist_hurt` | `INTEGER NOT NULL` | Crashes where `cyclist_injured > 0 OR cyclist_killed > 0` |
| `run_id`         | `UUID NOT NULL`    | FK → `ops.pipeline_run`           |

**PK:** `(cell_id, month)`  
**Constraints:** every `n_* >= 0`; `CHECK (n_fatal + n_injury + n_no_injury > 0)` (sparse, see below)  
**Indexes:** PK (covers cell history); B-tree on `month`  
**Writer:** Spark (`collisions` job)  
**Reader:** Backend (hotspot scoring, trend analysis, map display)

**Sparse rule (zero-count cells):** a `(cell_id, month)` row exists only if
the cell had at least one crash that month. Missing rows mean zero. Anyone
who needs a dense grid (the `gistar` job, any backend trend chart) must
cross-join `ref.h3_cell` × months and `COALESCE` to 0. `n_cyclist_hurt` is a
subset of the other three, not a fourth category.

### `hotspots.unlocated_month`

Crashes that could not be placed on the H3 grid (null, `(0,0)`, out-of-bbox,
or cell missing from the grid).

| Column        | Type               | Notes                                 |
| ------------- | ------------------ | ------------------------------------- |
| `borough`     | `TEXT NOT NULL`    | Borough from the record, or `UNKNOWN` if null |
| `month`       | `DATE NOT NULL`    | First of month                        |
| `n_unlocated` | `INTEGER NOT NULL` | Crashes missing valid coordinates     |
| `n_total`     | `INTEGER NOT NULL` | Total crashes for that borough+month (located + unlocated) |
| `run_id`      | `UUID NOT NULL`    | FK → `ops.pipeline_run`               |

**PK:** `(borough, month)`  
**Constraints:** `n_unlocated >= 0`; `n_unlocated <= n_total`; `CHECK (borough IN ('MANHATTAN','BROOKLYN','QUEENS','BRONX','STATEN ISLAND','UNKNOWN'))`  
**Writer:** Spark (`collisions` job)  
**Reader:** Backend (data quality indicators)

### `hotspots.month_completeness`

Flags months that appear to have incomplete data, based on comparison to baseline.

| Column            | Type                    | Notes                               |
| ----------------- | ----------------------- | ----------------------------------- |
| `month`           | `DATE PRIMARY KEY`      | First of month                      |
| `n_crashes`       | `INTEGER NOT NULL`      | Total crashes that month (located + unlocated) |
| `baseline_median` | `NUMERIC(10,1) NOT NULL`| Median of the same calendar month in 2023–2025 |
| `status`          | `TEXT NOT NULL`         | `COMPLETE` or `INCOMPLETE_MONTH`    |
| `run_id`          | `UUID NOT NULL`         | FK → `ops.pipeline_run`             |

**Rule:** `status = 'INCOMPLETE_MONTH'` when `n_crashes < baseline_median * 0.5`.  
**Constraints:** `n_crashes >= 0`; `baseline_median >= 0`; `CHECK (status IN ('COMPLETE','INCOMPLETE_MONTH'))`  
**Writer:** Spark (`collisions` job)  
**Reader:** Backend (exclude incomplete months from trend calculations)

### `hotspots.cell_gistar`

Getis-Ord Gi* z-scores for hotspot detection.

| Column        | Type                        | Notes                                     |
| ------------- | --------------------------- | ----------------------------------------- |
| `cell_id`     | `TEXT NOT NULL`             | FK → `ref.h3_cell`                        |
| `time_window` | `TEXT NOT NULL`             | Named window                              |
| `variable`    | `TEXT NOT NULL`             | `n_fatal`, `n_injury`, `n_no_injury`, `n_cyclist_hurt` |
| `z_score`     | `DOUBLE PRECISION NOT NULL` | Gi* z-score                               |
| `p_value`     | `DOUBLE PRECISION NOT NULL` | Raw, uncorrected p-value                  |
| `run_id`      | `UUID NOT NULL`             | FK → `ops.pipeline_run`                   |

**PK:** `(cell_id, time_window, variable)`  
**Constraints:** `CHECK (p_value BETWEEN 0 AND 1)`; `time_window IN (...)`; `CHECK (variable IN ('n_fatal','n_injury','n_no_injury','n_cyclist_hurt'))`  
**Indexes:** B-tree on `(time_window, variable)`  
**Writer:** Spark (future `gistar` job; densifies zeros per the sparse rule)  
**Reader:** Backend (hotspot classification, map coloring)

**Note:** this table is **dense**: one row per grid cell × window × variable
(cells with zero crashes included), because the backend's correction needs
the full number of tests. p-values are raw; correction is a backend rule.

### `hotspots.cluster`

Contiguous clusters of significant hotspot cells.

| Column        | Type                                    | Notes                          |
| ------------- | --------------------------------------- | ------------------------------ |
| `cluster_id`  | `TEXT NOT NULL`                         | Format still open (see Open Questions) |
| `time_window` | `TEXT NOT NULL`                         | Named window                   |
| `geom`        | `GEOMETRY(MultiPolygon, 4326) NOT NULL` | Union of cell geometries in the cluster |
| `n_cells`     | `INTEGER NOT NULL`                      | Number of H3 cells in the cluster |
| `run_id`      | `UUID NOT NULL`                         | FK → `ops.pipeline_run`        |

**PK:** `(cluster_id, time_window)`  
**Constraints:** `CHECK (n_cells > 0)`; `time_window IN (...)`  
**Indexes:** GiST on `geom`  
**Writer:** Spark (future `cluster` job)  
**Reader:** Backend (cluster display, ranking)

### `hotspots.street_month_fact`

Crash counts aggregated by street-level location and month.

| Column              | Type               | Notes                                |
| ------------------- | ------------------ | ------------------------------------ |
| `location_key`      | `TEXT NOT NULL`    | SHA-256 truncated to 16 lowercase hex chars of `(location_type, borough, upper(on_street_name), upper(cross_street_name))` |
| `month`             | `DATE NOT NULL`    | First of month                       |
| `location_type`     | `TEXT NOT NULL`    | `INTERSECTION` or `MIDBLOCK`         |
| `borough`           | `TEXT NOT NULL`    | Borough name                         |
| `on_street_name`    | `TEXT`             | Normalized street name               |
| `cross_street_name` | `TEXT`             | Normalized cross street (intersections only) |
| `n_fatal`           | `INTEGER NOT NULL` |                                      |
| `n_injury`          | `INTEGER NOT NULL` |                                      |
| `n_no_injury`       | `INTEGER NOT NULL` |                                      |
| `n_cyclist_hurt`    | `INTEGER NOT NULL` |                                      |
| `run_id`            | `UUID NOT NULL`    | FK → `ops.pipeline_run`              |

**PK:** `(location_key, month)`  
**Constraints:** every `n_* >= 0`; `CHECK (location_key ~ '^[0-9a-f]{16}$')`; `CHECK (location_type IN ('INTERSECTION','MIDBLOCK'))`; `CHECK (location_type = 'MIDBLOCK' OR cross_street_name IS NOT NULL)`; borough in the five-borough list + `UNKNOWN`  
**Indexes:** B-tree on `(borough, month)`  
**Writer:** Spark (`collisions` job)  
**Reader:** Backend (street-level analysis, search)

---

## Schema: `staging` (Spark landing area)

One table per published table: `staging.nta`, `staging.h3_cell`,
`staging.cell_month_fact`, `staging.unlocated_month`,
`staging.month_completeness`, `staging.cell_gistar`, `staging.cluster`,
`staging.street_month_fact`.

- **Same columns and types** as the target, including `run_id`.
- **`UNLOGGED`**, no PK, no FKs, no CHECKs. Validation happens in
  `ops.publish()`, where a failure rolls everything back with a clear error.
- Spark writes with `mode("append")`, tagging every row with its `run_id`.
  Rows of other runs are ignored. `ops.publish()` deletes the staging rows of
  the run it publishes; Spark may `DELETE ... WHERE run_id = ?` its own rows
  after a failure.
- Not readable by `citypulse_reader`. The backend never looks at staging.

---

## Load protocol

```
1. INSERT ops.source_snapshot          (or reuse by UNIQUE(source, checksum))
2. INSERT ops.pipeline_run status='RUNNING'
3. df.write.jdbc → staging.<table>     (one or more tables, tagged with run_id)
4. UPDATE ops.pipeline_run SET rows_read, rows_valid, rows_rejected
   INSERT ops.pipeline_rejection rows
5. SELECT ops.publish(run_id, ARRAY['hotspots.cell_month_fact', ...])
   on error: UPDATE ops.pipeline_run SET status='FAILED', finished_at=now(),
             error_message=...
```

### `ops.publish(p_run_id UUID, p_tables TEXT[]) RETURNS VOID`

Runs as one transaction (`SECURITY DEFINER`, `EXECUTE` granted only to
`citypulse_writer`). It takes **all tables a run produces in one call**, so a
job that writes four tables publishes them together and the run becomes
`SUCCESS` exactly once.

1. Lock: `pg_advisory_xact_lock(hashtext(table))` for each table, so two
   publishes on the same table serialize.
2. Check the run exists and has `status = 'RUNNING'`.
3. Check `rows_read/valid/rejected` are set and
   `SUM(pipeline_rejection.n_rows) = rows_rejected`.
4. For each table: check staging has `> 0` rows for this run, then replace
   the target **key range** present in staging:

   | Target | Replace strategy |
   |--------|------------------|
   | `cell_month_fact`, `street_month_fact`, `unlocated_month`, `month_completeness` | `DELETE` target rows whose `month` is in the staging months of this run, then `INSERT` |
   | `cell_gistar`, `cluster` | `DELETE` target rows whose `time_window` is in the staging windows of this run, then `INSERT` |
   | `ref.nta`, `ref.h3_cell` | `INSERT ... ON CONFLICT (pk) DO UPDATE` (upsert; never delete, because facts reference these rows) |

   The target's PK, FK and CHECK constraints validate every row on insert.
5. `DELETE FROM staging.<table> WHERE run_id = p_run_id`.
6. Upsert `ops.published_run(table_name, run_id, now())`.
7. `UPDATE ops.pipeline_run SET status='SUCCESS', finished_at=now()`.

Any failure raises and rolls back the whole call: the target tables,
`published_run` and the run status are unchanged, and readers never see a
partial publish. Spark then marks the run `FAILED`.

---

## Rules

1. **Idempotent loads.** Re-running a job with the same input produces the
   same target rows: publish replaces the full key range the run produced.
   Only `run_id` and `published_at` differ.

2. **Only validated output is visible.** Data from a `RUNNING` or `FAILED`
   run never reaches `ref.*` or `hotspots.*`. Failed runs stay in
   `ops.pipeline_run` for diagnosis.

3. **No business weights in Spark.** The fact tables contain raw counts only
   (`n_fatal`, `n_injury`, `n_no_injury`, `n_cyclist_hurt`) and raw Gi*
   outputs. Weighted severity, rankings, trend labels and p-value correction
   are computed by the backend.

4. **Named windows.** `time_window` in `cell_gistar` and `cluster` uses string
   identifiers, not date ranges.

5. **H3 format.** Cell IDs are lowercase hex strings, 15 characters at
   resolution 9 (e.g. `892a100d67bffff`), produced by
   `lower(hex(ST_H3CellIDs(geom, 9, false)[0]))` in PySpark. Java:
   `Long.parseUnsignedLong(id, 16)` or `h3.stringToH3(id)`; PostgreSQL:
   `id::h3index`.

6. **Coordinate system.** All `geom` columns use SRID 4326 (WGS 84).

7. **Month representation.** All `month` columns store the first of the
   month (`2026-01-01`, not `2026-01`), enforced by CHECK.

8. **Sparse vs dense.** `cell_month_fact` and `street_month_fact` are sparse
   (no zero rows). `cell_gistar` is dense over `ref.h3_cell`.

9. **Grid lineage.** A fact row's grid is `pipeline_run.grid_version` of its
   `run_id`. A new `grid_version` requires re-running every downstream job.

---

## Migration plan (backend, Flyway)

| File | Content |
|------|---------|
| `V1__schemas_roles.sql` | Extensions `postgis`, `h3`, `h3_postgis`, `pgcrypto`; schemas `ref`, `ops`, `staging`, `hotspots`; roles `citypulse_writer`, `citypulse_reader` |
| `V2__ref.sql` | `ref.nta`, `ref.h3_cell` |
| `V3__ops.sql` | `source_snapshot`, `pipeline_run`, `pipeline_rejection`, `published_run` |
| `V4__hotspots.sql` | All six fact tables with PKs, FKs, CHECKs |
| `V5__staging.sql` | Unlogged mirror tables |
| `V6__indexes.sql` | GiST on every `geom`; B-tree on `cell_month_fact(month)`, `cell_gistar(time_window, variable)`, `street_month_fact(borough, month)`, `h3_cell(nta_code)` |
| `V7__publish_fn.sql` | `ops.publish()` |
| `V8__grants.sql` | Grants per the Roles table, plus `ALTER DEFAULT PRIVILEGES` so future tables follow them |

---

## Decisions (resolved from v0 open questions)

1. **Migration ownership.** Backend writes the Flyway migrations from this
   contract; Zac reviews the SQL before it merges. Flyway owns DDL; Spring uses
   `ddl-auto=validate`. Spark never runs DDL.
2. **Indexing.** Indexes listed per table and in `V6` are created now.
   No separate `cell_month_fact(cell_id)` index: the PK `(cell_id, month)`
   already serves single-cell lookups. Revisit after the API's query patterns
   are known.
3. **Enum tables vs CHECK constraints.** CHECK constraints for all v1
   enumerations (`status`, `location_type`, `time_window`, `variable`,
   `format`, `reason`, `borough`). Changing a list is a migration.
4. **Transaction pattern.** Spark → staging → `ops.publish()` in one SQL
   transaction. Default `READ COMMITTED` is enough; readers see the old rows
   until commit.
5. **Grid version on facts.** Stored once on `ops.pipeline_run`
   (`grid_version`, `h3_resolution`), reached through `run_id`.
6. **Failed runs.** Kept for diagnosis, never published. `SUCCESS` is set only
   by `ops.publish()`.
7. **Rejections.** Structured in `ops.pipeline_rejection` with a closed reason
   list. Unlocated crashes are valid rows, not rejections.

---

## Open Questions for Backend Teammate

1. **`cluster_id` format.** UUID, deterministic hash of
   (`time_window` + sorted constituent cell IDs), or sequential per window?
   A deterministic hash keeps IDs stable across identical re-runs, which
   helps caching and links; Zac's preference.

2. **`location_key` recompute.** Does the backend ever need to compute
   `location_key` itself (e.g. search by street name → key), or will it always
   look up by the value Spark wrote? If it recomputes, we must pin the exact
   normalization and byte encoding (UTF-8, `|` separator, `''` for null).

3. **Partitioning.** At ~2.3M crashes the fact tables stay small (well under
   1M rows each after aggregation). Proposal: no partitioning in v1; revisit
   if a table passes ~50M rows.

4. **p-value correction.** Backend applies multiple-comparison correction on
   raw `cell_gistar.p_value`. Which method (Bonferroni or Benjamini–Hochberg
   FDR) and which α (0.05?) — and is the test family per
   `(time_window, variable)`?

5. **Connection pool isolation.** Do any HikariCP / Spring settings change the
   default isolation or hold long read transactions (e.g.
   `spring.jpa.open-in-view`)? A very long reader transaction does not block
   publish, but it delays cleanup of the deleted rows (table bloat).
   Suggested: `open-in-view=false`, read-only transactions on repositories.
