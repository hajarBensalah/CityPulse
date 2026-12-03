# Week 2 — Ingestion, Cleaning, and Lineage

## Overview

This week we built the **data pipeline's first two stages**: reliable
ingestion of raw datasets into the lake, and a cleaning job that produces
a validated, Parquet-formatted crash dataset with full lineage recorded in
`ops.*`. Nothing is aggregated into hotspot tables yet — that's weeks 4–5.

---

## What each file does

### 1. Source contract

**File:** `contracts/sources/nyc-collisions-h9gi.md`

**Purpose:** Documents every column in the NYC collisions dataset, the
raw → normalized name mapping, data types, the collision_id format (text,
not numeric), the NYC bounding box for coordinate validation, and all 11
profiling findings from Week 1 written as ingestion/cleaning rules.

This is the reference for anyone asking "what does the raw data look like
and what do we do about its problems?"

---

### 2. Ingestion CLI

**File:** `data-platform/ingestion/src/citypulse_ingestion/ingest.py`

**Purpose:** Downloads datasets and registers them in `ops.source_snapshot`.
Two subcommands:

| Command | What it does |
|---------|-------------|
| `make ingest-collisions` | Download collisions CSV (`make ingest-collisions-soda` for the paginated fallback) |
| `make ingest-nta` | Download NTA boundary GeoJSON |

Both run `python -m citypulse_ingestion.ingest …` inside the `ingestion`
container (`docker compose run --rm ingestion citypulse_ingestion.ingest <args>`),
writing to the shared lake at `/lake/raw/...`.

Key behaviors:
- **Atomic writes:** Downloads to a temp file, then renames. A failed
  download leaves no file at the final path.
- **SHA-256 checksum** of the raw file, stored in both `manifest.json`
  and `ops.source_snapshot`.
- **Dedup:** If `(source, checksum)` already exists in the DB, reports
  "unchanged" and exits 0 — no duplicate snapshots.
- **DB config** from env vars (`PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER`, `PGPASSWORD`).
  In Docker, Compose sets `PGHOST=postgis` and `PGPORT=5432`; the rest comes from `.env`.

---

### 3. Pipeline run context manager

**File:** `data-platform/spark/src/citypulse_spark/common/run.py`

**Purpose:** Wraps every Spark job execution with operational metadata:

```python
with pipeline_run(job="collisions", snapshot_id=sid, method_version="v1") as run:
    # ... do work ...
    run.rows_read = total
    run.rows_valid = kept
    run.reject("DUPLICATE_ID", n_dupes)
```

On entry: inserts `ops.pipeline_run` with `status='RUNNING'`, git SHA,
Spark/Sedona versions, grid version. (Inside the Docker image there is no git,
so the SHA is recorded as `unknown`.)

On normal exit: writes `rows_read/valid/rejected` and
`ops.pipeline_rejection` rows (one per reason).

On exception: sets `status='FAILED'` with the error message and traceback.

**Important:** `SUCCESS` is never set here — only `ops.publish()` does that.

---

### 4. Collision cleaning job

**File:** `data-platform/spark/src/citypulse_spark/jobs/clean_collisions.py`

**Purpose:** Reads raw CSV from the lake, applies every rule from the source
contract, and writes validated Parquet. This is the bronze → silver step.

| Step | What it does |
|------|-------------|
| Column normalization | `snake_case`, vehicle code name mapping |
| Datetime parsing | `crash_date + crash_time` → TIMESTAMP (America/New_York), derive `month` and `year` |
| Injury total derivation | Subcategories (ped + cyclist + motorist) are source of truth; fixes 227/6 mismatches and 18/31 nulls |
| Location status | `LOCATED` or `UNLOCATED` (null, 0,0, outside bbox). Unlocated rows are **kept**, not rejected |
| Borough normalization | `upper(trim())`, null → `'UNKNOWN'` |
| Street normalization | `upper(trim(collapse_spaces))` |
| Rejections | `MISSING_ID`, `DUPLICATE_ID` (keep first), `INVALID_DATE`, `NEGATIVE_COUNT` (codes must match the `ops.pipeline_rejection` CHECK) |

**Output:** `lake/clean/collisions/snapshot=<uuid>/` partitioned by `year`,
overwrite mode (idempotent). Runs in the `spark` container; `RAW_PATH` is a
container path under `/lake`.

```bash
make clean SNAPSHOT_ID=<uuid> RAW_PATH=/lake/raw/collisions/2026-12-01
```

---

### 5. DB smoke test

**File:** `data-platform/spark/src/citypulse_spark/jobs/db_smoke.py`

**Purpose:** Proves the full Spark → PostgreSQL path works:
1. Creates a fake source snapshot and pipeline run
2. Writes 3 synthetic rows to `staging.cell_month_fact` via JDBC
3. Calls `ops.publish()` to atomically move them to `hotspots.cell_month_fact`
4. Verifies the rows landed and the run status is `SUCCESS`
5. Cleans up all test data

This requires a running PostGIS instance with Flyway migrations applied
and the JDBC driver jar (now included in the Docker image).

```bash
make db-smoke
```

---

### 6. Tests

| File | What it tests |
|------|--------------|
| `ingestion/tests/test_ingest.py` | Duplicate checksum → no second snapshot; partial download → no residual file; CSV row counting; max crash date extraction; GeoJSON feature counting |
| `spark/tests/test_clean_collisions.py` | Null/(0,0)/outside-bbox → UNLOCATED; subcategory-derived totals; null borough → UNKNOWN; duplicate ID → rejection; output idempotent across 2 runs |
| `spark/tests/test_run.py` | Exception → FAILED with error_message; normal exit writes counts + rejections; rejection accumulation |
| `spark/tests/test_db_smoke.py` | DB integration test (marked `@pytest.mark.db`, skipped without `PGPASSWORD`) |

```bash
make test          # runs all non-DB tests
make test-db       # runs DB tests (needs PostGIS)
```

---

### 7. Dockerfile update

**File:** `data-platform/spark/Dockerfile`

**Change:** Added the PostgreSQL JDBC driver jar (`postgresql-42.7.4.jar`)
to `/app/jars`, downloaded at build time alongside the Sedona jars. The
session factory (`common/session.py`) now includes it in `spark.jars` when
present.

---

### 8. Updated pyproject.toml files

Both `spark/pyproject.toml` and `ingestion/pyproject.toml` now include
`psycopg2-binary==2.9.10` for direct PostgreSQL access (snapshot registration,
pipeline run tracking).

---

## How to use everything

Everything runs in Docker containers (see README §14). Run the commands from
`data-platform/`. The host needs only Docker, Docker Compose and `make`.

### Prerequisites

- A root `.env` file (copy `.env.example`). Compose reads it and passes only
  `PGDATABASE`, `PGUSER` and `PGPASSWORD` to the job containers. It sets
  `PGHOST=postgis`, `PGPORT=5432` and `CITYPULSE_LAKE_ROOT=/lake` itself, so
  there is nothing to `export`. The `PGHOST=localhost` / `PGPORT=5433` values in
  `.env` are only for tools you run on the host (psql, DBeaver).
- `PGUSER` must be a login role in `citypulse_writer` (e.g. `spark_writer`,
  see README §13.2). The `citypulse_writer` group role itself is NOLOGIN.
- Images built: `make build`

### Full pipeline run (ingestion → cleaning)

```bash
cd data-platform

# 1. Build images and start PostGIS + Kafka
make build
make up

# 2. Apply Flyway migrations (fresh database only; needs the superuser
#    POSTGRES_USER/POSTGRES_PASSWORD in .env)
make migrate

# 3. Download collisions (CSV method) — runs in the ingestion container
make ingest-collisions

# 4. Clean the raw data — runs in the spark container
#    (get the snapshot_id from the ingest output; RAW_PATH is a container path)
make clean SNAPSHOT_ID=<uuid> RAW_PATH=/lake/raw/collisions/2026-12-02

# 5. Run the DB smoke test (optional; writes then deletes test rows)
make db-smoke
```

The cleaned output lands in `data-platform/lake/clean/collisions/snapshot=<uuid>/`
on the host (`/lake/clean/...` in the container).

### Run tests

```bash
make test          # unit tests only (no DB needed)
make test-sedona   # Sedona/H3 tests
make test-db       # DB integration tests (needs PostGIS + migrations + login role)
make lint          # ruff on all source
```

### Other commands

```bash
make ps            # service status
make logs          # follow PostGIS/Kafka logs
make down          # stop services (volumes are kept)
```

---

## What's next (Week 3+)

| Week | Task |
|------|------|
| 3 | `reference_geo` job: load NTA boundaries, build the H3 grid into `ref.*` |
| 4–5 | `collisions` aggregation job: clean data → `cell_month_fact`, `unlocated_month`, `month_completeness`, `street_month_fact` |
