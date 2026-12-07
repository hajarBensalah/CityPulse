# Shared Table Contract — Hotspots v1.2

**Status:** Draft for review  
**Version:** v1.3 (2026-12-04); v1.2 was 2026-12-03; v1.1 earlier the same day; v1 was 2026-12-02  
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

## Changelog v1 → v1.1

| # | Change | Why |
|---|--------|-----|
| D1 | **`grid_version` has one source:** `GRID_VERSION` in the `reference_geo` job (`h3-4.1.1/nyc-bbox-v1`). Every Spark job passes it to `pipeline_run` (required argument, no default); `ops.pipeline_run.grid_version` = grid in force at run time, recorded for every job | The old default `h3-4.1.0/...` disagreed with the grid actually built (h3-java 4.1.1 bundled in Sedona 1.9.1) |
| D2 | **`V9__publish_revoke_and_cluster_variable.sql`:** `REVOKE EXECUTE ON ops.publish FROM PUBLIC` (re-grant to `citypulse_writer`); `cluster.variable` added; `ops.publish` copies it | The duplicate-V8 fix dropped the REVOKE (functions are executable by PUBLIC by default); clusters must be filterable by outcome |
| D2 | **Grid ownership:** the `reference_geo` job builds and publishes the whole grid; no migration seeds `ref.h3_cell` | The Flyway seed (removed V8) duplicated the job and hard-coded an old `grid_version` |
| D3 | **`cluster_id` format** fixed (see `hotspots.cluster`) | Stable IDs across identical re-runs |
| D4 | **p-value correction:** Benjamini–Hochberg, α = 0.05, family = `(time_window, variable)`, owned by the backend | Resolves v1 Open Question 4 |
| D4 | **No severity weights in v1.** Rankings use raw Gi* outputs | Weights were never defined; Spark still applies none (Rule 3) |
| W4b | **Runs without publish end `SUCCESS`** (set by `pipeline_run`); publishing runs unchanged. Stuck runs closed `FAILED` by `infra/postgres/oneoff/2026-12-03_fail_stuck_runs.sql` | `clean` runs stayed `RUNNING` forever |
| W4 | **Derivation rules of the `collisions` job** written down: `month_completeness` for months before 2023, `street_month_fact` location type, `location_key` bytes, excluded rows (see each table) | Week 4 implementation; nothing was left implicit |

## Changelog v1.1 → v1.2

No schema change (still V1–V9). Choice, reason, alternative rejected.

| # | Change | Why | Rejected |
|---|--------|-----|----------|
| G1 | **Gi\* universe (Proposal P1 applied).** Per window: cells of `ref.h3_cell` with a `nta_code` **or** ≥ 1 crash in the window. Rule 8 now: `cell_gistar` is dense over the universe of each window, not the whole grid. Cells outside it have **no row** | 17,652 of 25,066 grid cells are water/outside NYC: zero-valued tests that can never be hotspots, inflate the BH family and dilute x̄ | Whole grid (old Rule 8) |
| G2 | **Window definitions** (were nowhere): `2023`…`2026` = calendar months Jan–Dec of that year; `last36m` = the 36 months ending at the latest `COMPLETE` month of `hotspots.month_completeness` (inclusive) | The backend must label maps with the same dates; a partly loaded current month must never enter a window | Ending at `max(month)` of `cell_month_fact` (would include a partial month) |
| G3 | **Gi\* method `gistar-v1`:** binary weights, H3 k-ring k = 1 **including the cell itself**, restricted to the window's universe; Ord & Getis (1995) z; `p_value` = raw **two-sided** normal p, `erfc(|z|/√2)` | Team decision; k = 1 is the smallest symmetric neighbourhood on H3 | README's k = 2 (~350 m): over-smooths at res 9 |
| G4 | **Degenerate cases:** a cell whose only universe neighbour is itself keeps `W = 1` (z = standardized value). A family with zero variance (all values equal) gets `z = 0`, `p = 1` for every cell | Gi\* is undefined (0/0); "no evidence" is the safe value and satisfies `NOT NULL`/`CHECK` | NULL (violates `NOT NULL`); dropping rows (breaks density) |
| G5 | **Clusters built by the `gistar` job** (no separate `cluster` job): hotspot = `z > 0` AND BH-significant (α = 0.05, family `(time_window, variable)`, exactly Decision 12); cluster = connected component of hotspot cells under H3 k = 1 adjacency. BH is used **only** to pick cluster cells; `cell_gistar.p_value` stays raw | Clusters must agree with the cells the backend calls hotspots; one publish of both tables keeps them consistent | DBSCAN on points (README): a second method whose output would not match Gi\* hotspots |
| G6 | **One publish:** `cell_gistar` + `cluster` together; every window carries all 4 variables. A window with no cluster at all **fails the run** | Publish replaces clusters by `time_window`; an empty window would keep the previous run's clusters | Publishing anyway (stale clusters) |
| G7 | **Lineage:** `gistar` reads only published facts; `cell_month_fact` and `month_completeness` must come from one `collisions` run, whose `snapshot_id` the gistar run records. The input `run_id` is printed in the job log | Contract `snapshot_id` note for derived jobs; no column holds an input run id (V10 proposal in WEEK5-GUIDE) | Adding a column (needs a migration) |

## Changelog v1.2 → v1.3

Adds one table; existing tables and `V1–V9` are unchanged. Choice, reason, alternative rejected.

| # | Change | Why | Rejected |
|---|--------|-----|----------|
| C1 | **New table `hotspots.crash_point`** (migration **`V10__crash_point.sql`**): one row per **LOCATED** crash that maps to a cell in `ref.h3_cell`, with its point geometry, date/time, severity label, victim breakdown, streets, first contributing factor and first vehicle type. Written by the `collisions` job | The map must show *where* crashes happened inside a clicked cell and a readable per-crash popup; the aggregate facts (`cell_month_fact`) cannot answer that | Serving individual points from a derived GeoJSON blob (not queryable by date/severity) |
| C2 | **Published in the SAME `ops.publish()` as the four facts**, located crashes only. `ops.publish` gains a `crash_point` branch that replaces **whole months** (by `date_trunc('month', crash_date)`), exactly like `cell_month_fact` | One run, one atomic swap: a cell's points and its monthly counts can never disagree. The invariant `count(crash_point) per (cell, month) = n_fatal + n_injury + n_no_injury` holds by construction and is tested | A separate `crash_point` job (second run_id, could drift from the facts) |
| C3 | **Unlocated crashes have no point** (same rule as `cell_month_fact`: a crash whose cell is missing from the grid is unlocated, never a dangling point). The API documents this limit | A point needs a real coordinate inside an existing cell | Emitting `(0,0)` / NULL-geom rows |
| C4 | **`severity` is a single label** `fatal` / `injury` / `no_injury` (mutually exclusive, same rule as the `n_fatal`/`n_injury`/`n_no_injury` classes); `n_cyclist_hurt` is **not** a severity — the cyclist/ped/moto injured counts live in their own columns for the popup | The map colours points by one severity; keeping the class rule identical to `cell_month_fact` is what makes C2's invariant exact | A fourth `cyclist` severity (would double-count) |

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
  values: `last36m`, `2023`, `2024`, `2025`, `2026`. Date ranges (v1.2):
  a year = its 12 calendar months; `last36m` = the 36 months ending at the
  latest `COMPLETE` month of `hotspots.month_completeness`, inclusive. Adding a window (e.g. `2027`) is a contract change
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
| `grid_version` | `TEXT NOT NULL`               | H3 library + grid build label; currently `h3-4.1.1/nyc-bbox-v1` (`GRID_VERSION` in `reference_geo`, the single source) |

**Constraints:**
- `CHECK (cell_id ~ '^[0-9a-f]{15}$')`
- `CHECK (resolution = 9)`
- `CHECK ((nta_code IS NULL) = (borough IS NULL))`

**Indexes:** GiST on `geom`; B-tree on `nta_code`  
**Writer:** Spark only (`reference_geo` job, via staging): builds the grid over
the padded NYC bbox, assigns `nta_code`/`borough`, publishes through
`ops.publish`'s upsert. No migration seeds this table (since v1.1).  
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
| `grid_version`   | `TEXT NOT NULL`        | Grid in force at run time, recorded for **every** job (also jobs that write no grid table). Always `reference_geo.GRID_VERSION`, the same value as `ref.h3_cell.grid_version` |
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
For a run that publishes, **only `ops.publish()` sets `SUCCESS`**, in the same
transaction as the publish. A run that publishes nothing (e.g. `clean`, which
writes only the lake) is set to `SUCCESS` by `pipeline_run` itself, in the
same transaction as its counts (v1.1). No run is left `RUNNING` after it exits.  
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

**Constraint:** `CHECK (table_name IN ('ref.nta','ref.h3_cell','hotspots.cell_month_fact','hotspots.unlocated_month','hotspots.month_completeness','hotspots.cell_gistar','hotspots.cluster','hotspots.street_month_fact','hotspots.crash_point'))` (`crash_point` added in v1.3, V10)  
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

**Derivation:** one row per `(borough, month)` that has at least one crash,
including rows with `n_unlocated = 0`. A located crash whose H3 cell is not in
`ref.h3_cell` counts as unlocated.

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
**Every month gets a row**, including months before 2023: each month is
compared with the 2023–2025 median of **its calendar month** (exact median,
interpolated when a year is missing, so `.5` is possible). Pre-2023 volumes
were higher, so those months come out `COMPLETE`; the flag is meaningful from
2023 on. A calendar month with no 2023–2025 data fails the run (never NULL).  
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
**Writer:** Spark (`gistar` job; densifies zeros per the sparse rule)  
**Reader:** Backend (hotspot classification, map coloring)

**Note:** this table is **dense over the window's universe** (v1.2): one row
per universe cell × window × variable, cells with zero crashes included,
because the backend's correction needs the full number of tests. The universe
of a window = cells with a `nta_code` **or** ≥ 1 crash in that window; a cell
outside it has **no row** (the API answers "no data", not an error). The BH
family size `m` of `(time_window, variable)` = row count of that family.
p-values are raw, two-sided; correction is a backend rule.

**Derivation (`gistar-v1`, v1.2):** values = window sums of
`cell_month_fact.<variable>` (0 when absent). Binary weights `w_ij = 1` when
`j` is in the H3 k = 1 ring of `i`, **`i` itself included**, and `j` is in the
universe. `z = (Σ_j w_ij x_j − x̄ W_i) / (S √((n W_i − W_i²)/(n − 1)))`, `x̄`, `S`
(population SD) over the family's `n` cells, `W_i = Σ_j w_ij`.
`p_value = erfc(|z|/√2)`. Zero variance or `W_i = n` → `z = 0`, `p = 1`.

**Coverage (v1.1):** the `gistar` job produces all **5 windows × 4 variables**
(`last36m`, `2023`, `2024`, `2025`, `2026` × `n_fatal`, `n_injury`,
`n_no_injury`, `n_cyclist_hurt`).

### `hotspots.cluster`

Contiguous clusters of significant hotspot cells.

| Column        | Type                                    | Notes                          |
| ------------- | --------------------------------------- | ------------------------------ |
| `cluster_id`  | `TEXT NOT NULL`                         | See format below               |
| `time_window` | `TEXT NOT NULL`                         | Named window                   |
| `variable`    | `TEXT NOT NULL`                         | Outcome the cluster was built on: `n_fatal`, `n_injury`, `n_no_injury`, `n_cyclist_hurt` (added in v1.1, V9) |
| `geom`        | `GEOMETRY(MultiPolygon, 4326) NOT NULL` | Union of cell geometries in the cluster |
| `n_cells`     | `INTEGER NOT NULL`                      | Number of H3 cells in the cluster |
| `run_id`      | `UUID NOT NULL`                         | FK → `ops.pipeline_run`        |

**PK:** `(cluster_id, time_window, variable)`  
**Constraints:** `CHECK (n_cells > 0)`; `time_window IN (...)`; `CHECK (variable IN ('n_fatal','n_injury','n_no_injury','n_cyclist_hurt'))`  
**Indexes:** GiST on `geom`  
**Writer:** Spark (`gistar` job, v1.2; no separate `cluster` job)  
**Reader:** Backend (cluster display, ranking)

**Derivation (`gistar-v1`, v1.2):** hotspot cell = `z_score > 0` and
Benjamini–Hochberg significant at α = 0.05 within `(time_window, variable)`
(sort the family's raw p ascending, rank `k = 1..m`; largest `k` with
`p_(k) <= (k / m) * 0.05`; every `p <= p_(k)` is significant). A cluster is a
connected component of hotspot cells of one `(time_window, variable)` under H3
k = 1 adjacency (a single isolated hotspot is a 1-cell cluster). `geom` =
`ST_Multi` of the union of the cells' H3 boundaries (normalized), `n_cells` =
its cell count. Clusters of one family never share a cell; every window has
≥ 1 cluster or the run fails.

**`cluster_id` format:** lowercase hex of
`sha256('<time_window>|<variable>|<cell_ids>')`, first 16 characters, where
`<cell_ids>` is the cluster's `cell_id`s sorted ascending and joined by `,`.
Example input: `last36m|n_fatal|892a100d67bffff,892a100d6bbffff`. Identical
re-runs produce identical IDs.

**Publish rule (v1.1):** `ops.publish` replaces clusters by `time_window`
(Load protocol), so the `cluster` job publishes **all variables of a
`time_window` together in one `ops.publish()` call**.
`staging.cluster.variable` is plain `TEXT` like every staging column;
`hotspots.cluster` validates it on publish.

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

**Derivation (`collisions-facts-v1`):**
- Input: every valid crash, located **or** unlocated, with a non-empty
  `on_street_name`. Crashes without one are excluded (512,182 of 2,309,718 in
  snapshot `36784e3c`) and reported in the job log; they still count in
  `cell_month_fact`/`unlocated_month`.
- `location_type = 'INTERSECTION'` when `cross_street_name` is non-null and
  non-empty, else `'MIDBLOCK'` (`cross_street_name` then NULL).
- `location_key = substr(lower_hex(sha256(utf8(
  location_type || '|' || borough || '|' || upper(on_street_name) || '|' ||
  coalesce(upper(cross_street_name), '')))), 1, 16)`. Example:
  `INTERSECTION|BROOKLYN|ATLANTIC AVENUE|FLATBUSH AVENUE`. Names are the
  clean-normalized ones (source contract: whitespace collapsed, upper-cased,
  CROSS/OFF swap undone).

### `hotspots.crash_point` (v1.3)

Individual **located** crashes, one row per crash, placed inside the H3 cell
that contains it. Powers the per-cell "where did crashes happen" map layer and
the crash popup.

| Column           | Type                      | Notes                                               |
| ---------------- | ------------------------- | --------------------------------------------------- |
| `collision_id`   | `TEXT NOT NULL`           | NYC `COLLISION_ID` (alphanumeric hex hash, source contract Identity); unique per crash (clean dedups) |
| `cell_id`        | `TEXT NOT NULL`           | FK → `ref.h3_cell`. The cell containing the point   |
| `crash_date`     | `DATE NOT NULL`           | Local (America/New_York) date of the crash          |
| `crash_time`     | `TIME`                    | Local time of day, null if the source had none      |
| `geom`           | `GEOMETRY(Point, 4326) NOT NULL` | The crash coordinate                         |
| `severity`       | `TEXT NOT NULL`           | `fatal` / `injury` / `no_injury` (mutually exclusive, same rule as the `cell_month_fact` classes) |
| `n_killed`       | `INTEGER NOT NULL`        | Persons killed                                      |
| `n_injured`      | `INTEGER NOT NULL`        | Persons injured                                     |
| `n_ped_injured`  | `INTEGER NOT NULL`        | Pedestrians injured                                 |
| `n_cyc_injured`  | `INTEGER NOT NULL`        | Cyclists injured                                    |
| `n_moto_injured` | `INTEGER NOT NULL`        | Motorists injured                                   |
| `on_street`      | `TEXT`                    | Normalized on-street name (clean rules)             |
| `cross_street`   | `TEXT`                    | Normalized cross-street name                        |
| `factor_1`       | `TEXT`                    | First contributing factor (`contributing_factor_vehicle_1`) |
| `vehicle_type_1` | `TEXT`                    | First vehicle type (`vehicle_type_code_1`)          |
| `run_id`         | `UUID NOT NULL`           | FK → `ops.pipeline_run`                             |

**PK:** `(collision_id)`
**Constraints:** `CHECK (severity IN ('fatal','injury','no_injury'))`; every `n_* >= 0`
**Indexes:** B-tree on `(cell_id, crash_date DESC)` (per-cell newest-first history); GiST on `geom`
**Writer:** Spark (`collisions` job, v1.3)
**Reader:** Backend (per-cell crash list + summary; map points)

**Derivation (`collisions-facts-v1`):** every valid crash with
`location_status = 'LOCATED'` whose H3 cell exists in `ref.h3_cell`
(unlocated and off-grid crashes have no point, exactly as for
`cell_month_fact`). `severity = 'fatal'` if `persons_killed > 0`, else
`'injury'` if `persons_injured > 0`, else `'no_injury'`. `geom =
ST_SetSRID(ST_Point(longitude, latitude), 4326)`. Streets are the
clean-normalized names. **Invariant:** for every `(cell_id, month)`,
`count(crash_point) = cell_month_fact.(n_fatal + n_injury + n_no_injury)` —
published together in one `ops.publish`, so the two can never disagree.

**Publish rule (v1.3):** `ops.publish` replaces `crash_point` by **whole
month** (`date_trunc('month', crash_date)`), the same key strategy as
`cell_month_fact`; the `collisions` job publishes it in the same call as the
four facts.

---

## Schema: `staging` (Spark landing area)

One table per published table: `staging.nta`, `staging.h3_cell`,
`staging.cell_month_fact`, `staging.unlocated_month`,
`staging.month_completeness`, `staging.cell_gistar`, `staging.cluster`,
`staging.street_month_fact`, `staging.crash_point`.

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
   | `crash_point` (v1.3) | `DELETE` target rows whose `date_trunc('month', crash_date)` is in the staging months of this run, then `INSERT` |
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
   (no zero rows). `cell_gistar` is dense over the **universe of each window**
   (cells with a `nta_code` or ≥ 1 crash in the window), not the whole grid
   (v1.2). A cell outside the universe has no row: "no data", not an error.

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
| `V9__publish_revoke_and_cluster_variable.sql` | `REVOKE EXECUTE ON ops.publish FROM PUBLIC` + re-grant to writer; `cluster.variable` + new PK; `ops.publish` re-created to copy `variable`. Refuses to run if either cluster table has rows. DBs that applied the removed `V8__grid_seed_publish_grant.sql`: see `docs/MIGRATION-FIX.md` |
| `V10__crash_point.sql` (v1.3) | `hotspots.crash_point` + `staging.crash_point` + indexes; adds `'hotspots.crash_point'` to the `published_run` CHECK; grants like other hotspots/staging tables; `ops.publish` re-created (V7/V9 untouched) to publish `crash_point` with whole-month replace |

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
6. **Failed runs.** Kept for diagnosis, never published. `SUCCESS` is set by
   `ops.publish()` for publishing runs, and by `pipeline_run` for runs with no
   table to publish (v1.1).
7. **Rejections.** Structured in `ops.pipeline_rejection` with a closed reason
   list. Unlocated crashes are valid rows, not rejections.
8. **`grid_version` authority (v1.1).** `GRID_VERSION` in `reference_geo`
   (`h3-4.1.1/nyc-bbox-v1`) is the only source; every job records it on
   `ops.pipeline_run`.
9. **Grid ownership (v1.1).** The `reference_geo` job owns `ref.h3_cell`; no
   migration seeds it.
10. **`cluster_id` format (v1.1, was Open Question 1).** Deterministic hash, see
    `hotspots.cluster`.
11. **Clusters per variable (v1.1).** `hotspots.cluster.variable`, PK
    `(cluster_id, time_window, variable)`.
12. **p-value correction (v1.1, was Open Question 4).** Benjamini–Hochberg,
    α = 0.05, test family = `(time_window, variable)`. Owned by the backend;
    `cell_gistar.p_value` stays raw.
13. **Severity weights (v1.1).** None in v1. Neither Spark nor the backend
    applies outcome weights; adding them is a contract change.
14. **Gi* coverage (v1.1).** All 5 windows × 4 variables (see `cell_gistar`).
16. **Gi\* universe and method (v1.2).** Proposal P1 applied; method
    `gistar-v1` (changelog G1–G7). Clusters come from the `gistar` job.
15. **Cluster publish (v1.1).** All variables of a `time_window` in one
    `ops.publish()` call; `staging.cluster.variable` stays unconstrained `TEXT`.

---

## Open Questions for Backend Teammate

1. *(Resolved in v1.1: Decision 10.)*

2. **`location_key` recompute.** Does the backend ever need to compute
   `location_key` itself (e.g. search by street name → key), or will it always
   look up by the value Spark wrote? If it recomputes, we must pin the exact
   normalization and byte encoding (UTF-8, `|` separator, `''` for null).

3. **Partitioning.** At ~2.3M crashes the fact tables stay small (well under
   1M rows each after aggregation). Proposal: no partitioning in v1; revisit
   if a table passes ~50M rows.

4. *(Resolved in v1.1: Decision 12.)*

5. **Connection pool isolation.** Do any HikariCP / Spring settings change the
   default isolation or hold long read transactions (e.g.
   `spring.jpa.open-in-view`)? A very long reader transaction does not block
   publish, but it delays cleanup of the deleted rows (table bloat).
   Suggested: `open-in-view=false`, read-only transactions on repositories.

---

## Proposals

### P1. Gi* universe — **applied in v1.2** (G1)

**Proposal:** the Gi* universe (the cells `hotspots.cell_gistar` is dense over,
and so the BH test family size) = cells of `ref.h3_cell` that have a
`nta_code` **or** at least one crash in the window.

**Before v1.2:** `cell_gistar` was dense over all of `ref.h3_cell` (Rule 8),
including open-water cells that can never have a crash. Those cells add
zero-valued tests and inflate the BH family.

**Applied:** Rule 8 and the `cell_gistar` note updated; the `gistar` job
builds against it. Backend: the BH family size `m` is now the row count of
the family in `cell_gistar` (unchanged code if it already counts rows).
