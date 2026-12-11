# CityPulse

CityPulse is an urban road-safety platform built on New York City open data. It downloads
public datasets, cleans and aggregates them with PySpark and Apache Sedona, stores the results
in PostgreSQL/PostGIS, and serves them through a Spring Boot REST API to a web map.

The implemented use case is **accident hotspots**: where in NYC do motor-vehicle collisions
concentrate, how severe are they, and which areas are *statistically significant* hotspots
rather than places that are simply busy.

Two more use cases are designed but not built yet: **cyclist risk** (crash rates relative to
Citi Bike exposure) and **311 complaints** (recurring infrastructure complaints). The full
design document, in French, is in [`docs/design.md`](docs/design.md).

## Contents

1. [What the project does](#1-what-the-project-does)
2. [Architecture](#2-architecture)
3. [Repository layout](#3-repository-layout)
4. [Database](#4-database)
5. [Getting started](#5-getting-started)
6. [Running the data pipeline](#6-running-the-data-pipeline)
7. [Backend (Spring Boot API)](#7-backend-spring-boot-api)
8. [Frontend (map)](#8-frontend-map)
9. [Docker command reference](#9-docker-command-reference)
10. [Tests and quality checks](#10-tests-and-quality-checks)
11. [Troubleshooting](#11-troubleshooting)
12. [Known limitations](#12-known-limitations)

---

## 1. What the project does

Every crash in the NYC *Motor Vehicle Collisions – Crashes* dataset (`h9gi-nx95`) is placed on
a grid of hexagonal **H3 cells** at resolution 9 (about 0.1 km², a few city blocks each). For each
cell CityPulse computes:

- **Monthly counts** of fatal, injury and no-injury crashes, and crashes that hurt a cyclist.
- A **Getis-Ord Gi\*** z-score and p-value per cell, for several time windows. Gi\* compares
  a cell and its neighbours with the city average, so a hotspot is a place with *more crashes
  than chance would explain*, not just the largest total.
- **Clusters**: groups of neighbouring significant hotspot cells, drawn as one outline.
- **Data quality**: how many crashes could not be located, and which months look incomplete.

Every number shown carries its provenance: which pipeline run produced it, from which source
snapshot, with which method and grid version, and how fresh the data is.

### Key terms

| Term | Meaning |
| --- | --- |
| **H3 cell** | A hexagon of Uber's H3 grid. All cells at resolution 9 have the same size, so areas compare fairly. A cell id is 15 lowercase hex characters, for example `892a100d2c3ffff`. |
| **NTA** | Neighborhood Tabulation Area, the official NYC neighborhood boundaries. Each H3 cell is assigned to the NTA that contains its centre. |
| **Time window** | The period a Gi\* score covers: `last36m` (36 months up to the latest complete month), or a calendar year `2023`, `2024`, `2025`, `2026`. |
| **Variable** | What is counted: `n_fatal`, `n_injury`, `n_no_injury` or `n_cyclist_hurt`. |
| **Benjamini–Hochberg (BH)** | A correction for testing thousands of cells at once. It decides which raw p-values count as significant (α = 0.05). |
| **Pipeline run** | One execution of a Spark job. Every published row carries the `run_id` of the run that produced it. |

---

## 2. Architecture

### 2.1 Overview

```mermaid
flowchart LR
  SRC["NYC Open Data<br/>collisions h9gi-nx95<br/>NTA boundaries"]
  subgraph DOCKER["Docker Compose"]
    ING["ingestion<br/>(Python)"]
    LAKE[("Data lake<br/>data-platform/lake<br/>raw/ and clean/")]
    SPARK["spark<br/>(PySpark + Sedona + H3)"]
    PG[("postgis<br/>PostgreSQL 17 + PostGIS + h3")]
    KAFKA{{"kafka<br/>(running, not used yet)"}}
  end
  API["Spring Boot API<br/>:8083"]
  UI["Web map<br/>Vite + MapLibre<br/>:5173"]

  SRC --> ING
  ING -->|"download + checksum"| LAKE
  ING -->|"ops.source_snapshot"| PG
  LAKE --> SPARK
  SPARK -->|"clean Parquet"| LAKE
  SPARK -->|"staging.* + ops.publish()"| PG
  PG -->|"read only"| API
  API -->|"REST / GeoJSON"| UI
```

The data flows in one direction: **source → ingestion → lake → Spark → PostGIS → API → map**.

### 2.2 Components

| Component | Technology | Responsibility | Does **not** do |
| --- | --- | --- | --- |
| Ingestion | Python 3.11 | Downloads a dataset, writes it to `lake/raw/`, computes a SHA-256 checksum and registers it in `ops.source_snapshot` | No cleaning, no business rules |
| Spark jobs | PySpark 4.0, Apache Sedona 1.9, H3 | Validate and clean rows, place each crash in an H3 cell, aggregate counts, compute Gi\* and clusters, publish to PostGIS | No weights, no rankings, no business decisions |
| Database | PostgreSQL 17, PostGIS, h3-pg | Stores reference geography, facts, statistics and pipeline metadata; validates and publishes data atomically | No heavy computation |
| Backend | Java 21, Spring Boot 4.1 | Business rules (BH correction, significance, ranking, summaries), REST API, freshness | Never writes to the database, never reads raw data |
| Frontend | TypeScript, Vite, MapLibre GL | Map, ranking, cell details, provenance bar (UI in French) | No calculations |
| Kafka | Apache Kafka 4.4 (KRaft) | Reserved for replay and incremental loads | Not used by any current job |

### 2.3 Design rules

- **Spark writes, the backend reads.** Spark is the only writer (through the `citypulse_writer`
  role). The backend connects with the read-only `citypulse_reader` role.
- **Raw numbers in the database, decisions in Java.** Spark stores raw counts and raw
  (uncorrected) p-values. Significance, BH correction and ranking are done by the backend,
  so changing α does not require re-running Spark.
- **Atomic publication.** Spark never writes to the final tables directly. It writes to
  `staging.*`, then calls `ops.publish()`, which validates and swaps the data in one
  transaction. Readers keep seeing the previous data until the commit.
- **Only published data is visible.** Every backend query on `hotspots.*` joins
  `ops.published_run`, so rows from a failed or unfinished run never reach the API.
- **Hexagonal backend, one module per use case.** Each module has `domain` (models and ports),
  `application` (use cases) and `adapter` (web controllers, PostGIS queries). Architecture tests
  (ArchUnit) enforce the boundaries.

### 2.4 Pipeline stages

| Stage | Job | Input | Output |
| --- | --- | --- | --- |
| 1. Ingest NTA | `ingest nta` | NYC Open Data GeoJSON | `lake/raw/nta/<date>/`, `ops.source_snapshot` |
| 2. Reference geography | `reference_geo` | NTA snapshot | `ref.nta`, `ref.h3_cell` |
| 3. Ingest collisions | `ingest collisions` | NYC Open Data CSV (or SODA API) | `lake/raw/collisions/<date>/`, `ops.source_snapshot` |
| 4. Clean | `clean_collisions` | Raw CSV | `lake/clean/collisions/snapshot=<id>/` (Parquet, partitioned by year), rejection counts |
| 5. Facts | `collisions` | Clean Parquet + `ref.h3_cell` | `hotspots.cell_month_fact`, `unlocated_month`, `month_completeness`, `street_month_fact`, `crash_point` |
| 6. Statistics | `gistar` | Published `cell_month_fact` | `hotspots.cell_gistar`, `hotspots.cluster` |

---

## 3. Repository layout

```
CityPulse/
├── docker-compose.yml          # postgis, kafka, migrate, ingestion, spark (+ -dev variants)
├── .env.example                # template for .env (credentials, ports)
├── infra/postgres/
│   ├── Dockerfile              # PostGIS 17 image + h3-pg extension
│   ├── login_roles.sql         # creates the login users (used by `make db-roles`)
│   └── dev-seed/               # optional realistic Gi* seed for frontend development
├── data-platform/
│   ├── Makefile                # every pipeline command (runs in containers)
│   ├── ingestion/              # Python package citypulse_ingestion
│   ├── spark/                  # Python package citypulse_spark (jobs/, common/)
│   ├── notebooks/              # Jupyter profiling notebooks
│   └── lake/                   # shared data lake (git-ignored, created at runtime)
├── backend/                    # Maven multi-module Spring Boot project
│   ├── shared-kernel/          # value types: CellId, Borough, Month, TimeWindow, Variable…
│   ├── platform/               # pipeline monitoring: runs, freshness
│   ├── usecase-hotspots/       # hotspots API + geo sub-package (NTAs, cells)
│   └── app/                    # Spring Boot entry point, Flyway migrations, integration tests
├── frontend/                   # Vite + TypeScript + MapLibre web map
├── contracts/
│   ├── sources/                # contract for the collisions source dataset
│   └── db/                     # database contracts (hotspots-v0, hotspots-v1)
└── docs/design.md              # full design document (French)
```

---

## 4. Database

The database is PostgreSQL 17 with the **PostGIS** (geometry), **h3 / h3_postgis** (H3 grid)
and **pgcrypto** (UUIDs) extensions. The schema is created by Flyway migrations in
`backend/app/src/main/resources/db/migration/` (`V1` to `V10`). All geometries use
**SRID 4326** (WGS 84 longitude/latitude).

### 4.1 Schemas

| Schema | Purpose | Written by | Read by |
| --- | --- | --- | --- |
| `ref` | Reference geography shared by every use case: neighborhoods and the H3 grid | Spark, via `ops.publish()` | writer, reader |
| `ops` | Operational metadata: source snapshots, pipeline runs, rejections, which run is live | Spark (directly), `ops.publish()` | writer, reader |
| `staging` | Landing area where Spark writes before publishing. `UNLOGGED`, no keys or constraints | Spark | writer only |
| `hotspots` | Facts and statistics of the accident-hotspots use case | Spark, via `ops.publish()` | writer, reader |

Future use cases get their own schema (`cyclist_risk`, `complaints`). A use-case module never
reads another use case's schema.

### 4.2 Roles

| Role | Type | Used by | Rights |
| --- | --- | --- | --- |
| `citypulse` (`POSTGRES_USER`) | superuser | Flyway migrations | Everything (DDL) |
| `citypulse_writer` | group role (NOLOGIN) | Ingestion and Spark, through the login user `PGUSER` (default `spark_writer`) | Read/write `staging`; insert/update `ops.source_snapshot`, `ops.pipeline_run`, `ops.pipeline_rejection`; read `ref`, `hotspots`; execute `ops.publish()` |
| `citypulse_reader` | group role (NOLOGIN) | Backend, through the login user `DB_USERNAME` (default `api_reader`) | `SELECT` on `ref`, `ops`, `hotspots`; no access to `staging`; cannot call `ops.publish()` |

Migrations create only the group roles. Login users and their passwords live outside the
migrations and are created by `make db-roles` from the values in `.env`.

### 4.3 Entity-relationship diagram

```mermaid
erDiagram
  source_snapshot ||--o{ pipeline_run : "feeds"
  pipeline_run ||--o{ pipeline_rejection : "has"
  pipeline_run ||--o{ published_run : "is live for"
  nta ||--o{ h3_cell : "contains"
  h3_cell ||--o{ cell_month_fact : ""
  h3_cell ||--o{ cell_gistar : ""
  h3_cell ||--o{ crash_point : ""
  pipeline_run ||--o{ cell_month_fact : "produced"
  pipeline_run ||--o{ cell_gistar : "produced"
  pipeline_run ||--o{ cluster : "produced"
  pipeline_run ||--o{ crash_point : "produced"
  pipeline_run ||--o{ unlocated_month : "produced"
  pipeline_run ||--o{ month_completeness : "produced"
  pipeline_run ||--o{ street_month_fact : "produced"
```

Every fact and statistic row has a `run_id` that points to `ops.pipeline_run`, which points to
the `ops.source_snapshot` it was computed from. This chain is how the API can say exactly where
each number comes from.

### 4.4 `ref` tables

#### `ref.nta` — NYC neighborhoods

| Column | Type | Description |
| --- | --- | --- |
| `nta_code` | TEXT, **PK** | Official NTA code |
| `nta_name` | TEXT | Neighborhood name |
| `borough` | TEXT | `MANHATTAN`, `BROOKLYN`, `QUEENS`, `BRONX` or `STATEN ISLAND` |
| `geom` | MultiPolygon, 4326 | Neighborhood boundary (GiST index) |

#### `ref.h3_cell` — the H3 resolution-9 grid over NYC

| Column | Type | Description |
| --- | --- | --- |
| `cell_id` | TEXT, **PK** | H3 index, 15 lowercase hex characters (`^[0-9a-f]{15}$`) |
| `resolution` | SMALLINT | Always `9` |
| `geom` | Polygon, 4326 | Hexagon outline (GiST index) |
| `nta_code` | TEXT, FK → `ref.nta` | NTA containing the cell centre; `NULL` for water or outside any NTA |
| `borough` | TEXT | Borough of that NTA; `NULL` exactly when `nta_code` is `NULL` |
| `grid_version` | TEXT | Version of the grid build, for traceability |

Reference tables are **upserted** on publish, never deleted, because fact tables reference them.

### 4.5 `ops` tables

#### `ops.source_snapshot` — one row per downloaded dataset file

| Column | Type | Description |
| --- | --- | --- |
| `snapshot_id` | UUID, **PK** | Generated identifier, passed to the Spark jobs |
| `source` | TEXT | Source name, e.g. `nyc-collisions-h9gi-nx95` |
| `source_uri` | TEXT | URL the file was downloaded from |
| `format` | TEXT | `csv`, `soda-json`, `geojson` or `shapefile` |
| `checksum` | TEXT | SHA-256 of the file (64 hex characters) |
| `retrieved_at` | TIMESTAMPTZ | Download time |
| `data_as_of` | DATE | Last date covered by the data, when known |
| `row_count` | INTEGER | Number of rows (≥ 0) |

`UNIQUE (source, checksum)`: downloading the same file twice reuses the existing snapshot.

#### `ops.pipeline_run` — one row per Spark job execution

| Column | Type | Description |
| --- | --- | --- |
| `run_id` | UUID, **PK** | Run identifier, stored on every row the run publishes |
| `job` | TEXT | Job name (`clean_collisions`, `reference_geo`, `collisions`, `gistar`…) |
| `git_sha`, `spark_version`, `sedona_version` | TEXT | Code and engine versions, for reproducibility |
| `method_version` | TEXT | Version of the calculation method, e.g. `gistar-v1` |
| `grid_version`, `h3_resolution` | TEXT, SMALLINT | Grid used (resolution always `9`) |
| `snapshot_id` | UUID, FK → `source_snapshot` | Input data |
| `rows_read`, `rows_valid`, `rows_rejected` | INTEGER | Row counts; `rows_valid + rows_rejected = rows_read` |
| `status` | TEXT | `RUNNING`, `SUCCESS` or `FAILED` |
| `error_message` | TEXT | Failure reason |
| `started_at`, `finished_at` | TIMESTAMPTZ | `finished_at` is `NULL` exactly while `RUNNING` |

Only `ops.publish()` sets `status = 'SUCCESS'`.

#### `ops.pipeline_rejection` — rejected rows per run, by reason

| Column | Type | Description |
| --- | --- | --- |
| `run_id` | UUID, FK → `pipeline_run` | Run (cascade delete) |
| `reason` | TEXT | `MISSING_ID`, `DUPLICATE_ID`, `INVALID_DATE`, `NEGATIVE_COUNT`, `INCONSISTENT_INJURY_TOTAL`, `UNPARSEABLE_ROW` |
| `n_rows` | INTEGER | Number of rows rejected for this reason (> 0) |

PK `(run_id, reason)`. The sum of `n_rows` must equal `pipeline_run.rows_rejected`, otherwise
`ops.publish()` refuses the run.

#### `ops.published_run` — which run is live for each table

| Column | Type | Description |
| --- | --- | --- |
| `table_name` | TEXT, **PK** | One of the publishable tables (`ref.nta`, `ref.h3_cell`, `hotspots.*`) |
| `run_id` | UUID, FK → `pipeline_run` | Run currently served for that table |
| `published_at` | TIMESTAMPTZ | Publication time |

Nobody can write this table directly; only `ops.publish()` updates it.

### 4.6 `hotspots` tables

All `month` columns hold the first day of a month (enforced by a CHECK). All counts are ≥ 0.

#### `hotspots.cell_month_fact` — crash counts per cell and month

| Column | Type | Description |
| --- | --- | --- |
| `cell_id` | TEXT, FK → `ref.h3_cell` | Cell |
| `month` | DATE | Month |
| `n_fatal` | INTEGER | Crashes with at least one death |
| `n_injury` | INTEGER | Crashes with injuries and no death |
| `n_no_injury` | INTEGER | Crashes with no victim |
| `n_cyclist_hurt` | INTEGER | Crashes where a cyclist was injured or killed (overlaps the three classes above) |
| `run_id` | UUID | Producing run |

PK `(cell_id, month)`. **Sparse**: a row exists only if the cell had at least one crash that month.
The three severity classes are exclusive, so their sum is the total crash count.

#### `hotspots.crash_point` — individual located crashes

| Column | Type | Description |
| --- | --- | --- |
| `collision_id` | TEXT, **PK** | Crash id from the source |
| `cell_id` | TEXT, FK → `ref.h3_cell` | Cell containing the crash |
| `crash_date`, `crash_time` | DATE, TIME | When it happened |
| `geom` | Point, 4326 | Location (GiST index) |
| `severity` | TEXT | `fatal`, `injury` or `no_injury` |
| `n_killed`, `n_injured` | INTEGER | Victims |
| `n_ped_injured`, `n_cyc_injured`, `n_moto_injured` | INTEGER | Injured pedestrians, cyclists, motorcyclists |
| `on_street`, `cross_street` | TEXT | Street names |
| `factor_1`, `vehicle_type_1` | TEXT | First contributing factor and vehicle type |
| `run_id` | UUID | Producing run |

Published together with `cell_month_fact`, so per cell and month the number of points always
equals `n_fatal + n_injury + n_no_injury`. Feeds the cell detail panel and the crash points on the map.

#### `hotspots.unlocated_month` — crashes that could not be placed on the grid

| Column | Type | Description |
| --- | --- | --- |
| `borough` | TEXT | Borough, or `UNKNOWN` |
| `month` | DATE | Month |
| `n_unlocated` | INTEGER | Crashes without usable coordinates |
| `n_total` | INTEGER | All crashes (`n_unlocated ≤ n_total`) |
| `run_id` | UUID | Producing run |

PK `(borough, month)`. Lets the API show what share of the data is missing from the map.

#### `hotspots.month_completeness` — months with apparent data gaps

| Column | Type | Description |
| --- | --- | --- |
| `month` | DATE, **PK** | Month |
| `n_crashes` | INTEGER | Crashes recorded that month |
| `baseline_median` | NUMERIC(10,1) | Median of comparable months |
| `status` | TEXT | `COMPLETE` or `INCOMPLETE_MONTH` |
| `run_id` | UUID | Producing run |

Used to flag partly loaded months, and to anchor the `last36m` window on the latest complete month.

#### `hotspots.street_month_fact` — crash counts per street location and month

| Column | Type | Description |
| --- | --- | --- |
| `location_key` | TEXT | Hash of the location (16 hex characters) |
| `month` | DATE | Month |
| `location_type` | TEXT | `INTERSECTION` (needs a cross street) or `MIDBLOCK` |
| `borough` | TEXT | Borough, or `UNKNOWN` |
| `on_street_name`, `cross_street_name` | TEXT | Street names |
| `n_fatal`, `n_injury`, `n_no_injury`, `n_cyclist_hurt` | INTEGER | Same classes as `cell_month_fact` |
| `run_id` | UUID | Producing run |

PK `(location_key, month)`. Street-level view for dashboards (index on `borough, month`).

#### `hotspots.cell_gistar` — Getis-Ord Gi\* statistics

| Column | Type | Description |
| --- | --- | --- |
| `cell_id` | TEXT, FK → `ref.h3_cell` | Cell |
| `time_window` | TEXT | `last36m`, `2023`, `2024`, `2025`, `2026` |
| `variable` | TEXT | `n_fatal`, `n_injury`, `n_no_injury`, `n_cyclist_hurt` |
| `z_score` | DOUBLE | Gi\* z-score: positive = more crashes than expected around this cell |
| `p_value` | DOUBLE | **Raw** two-sided p-value, between 0 and 1 |
| `run_id` | UUID | Producing run |

PK `(cell_id, time_window, variable)`. **Dense**: one row for every cell of the window's universe
(cells with an NTA or at least one crash). The BH correction is applied by the backend, not stored.

#### `hotspots.cluster` — groups of neighbouring hotspot cells

| Column | Type | Description |
| --- | --- | --- |
| `cluster_id` | TEXT | Stable id derived from the window, variable and member cells |
| `time_window` | TEXT | Same values as `cell_gistar` |
| `variable` | TEXT | Same values as `cell_gistar` |
| `geom` | MultiPolygon, 4326 | Union of the member cells (GiST index) |
| `n_cells` | INTEGER | Number of cells (> 0) |
| `run_id` | UUID | Producing run |

PK `(cluster_id, time_window, variable)`. A hotspot cell is one with `z > 0` that is significant
after BH correction; a cluster is a connected group of such cells.

### 4.7 `staging` tables

`staging.nta`, `staging.h3_cell`, `staging.cell_month_fact`, `staging.crash_point`,
`staging.unlocated_month`, `staging.month_completeness`, `staging.street_month_fact`,
`staging.cell_gistar` and `staging.cluster` mirror the columns of their target table, plus
`run_id`. They are `UNLOGGED` (fast writes) and have no primary keys, foreign keys or CHECK
constraints: the constraints of the target tables validate the rows during `ops.publish()`.
Published rows are deleted from staging.

### 4.8 Indexes

| Index | Table | Used for |
| --- | --- | --- |
| GiST on `geom` | `ref.nta`, `ref.h3_cell`, `hotspots.cluster`, `hotspots.crash_point` | Spatial queries (bbox, containment) |
| B-tree `nta_code` | `ref.h3_cell` | Cells of a neighborhood |
| B-tree `month` | `hotspots.cell_month_fact` | Time-range queries |
| B-tree `(time_window, variable)` | `hotspots.cell_gistar` | Loading one Gi\* family |
| B-tree `(borough, month)` | `hotspots.street_month_fact` | Street dashboards |
| B-tree `(cell_id, crash_date DESC)` | `hotspots.crash_point` | Newest-first crash list of a cell |

### 4.9 Publication protocol: `ops.publish(run_id, tables[])`

Every Spark job follows the same steps:

```
1. INSERT ops.source_snapshot      (or reuse it, thanks to UNIQUE(source, checksum))
2. INSERT ops.pipeline_run         status = 'RUNNING'
3. write staging.<table>           one or more tables, each row tagged with run_id
4. UPDATE ops.pipeline_run         rows_read, rows_valid, rows_rejected
   INSERT ops.pipeline_rejection   counts per reason
5. SELECT ops.publish(run_id, ARRAY['hotspots.cell_month_fact', ...])
   on error: UPDATE ops.pipeline_run SET status = 'FAILED', error_message = ...
```

`ops.publish()` runs as `SECURITY DEFINER` (with the owner's rights, so the writer role needs no
direct write access to `ref` or `hotspots`) and, in **one transaction**:

1. Takes an advisory lock per table, so two publications of the same table cannot interleave.
2. Checks that the run exists, is `RUNNING`, has its row counts set, and that the rejections add
   up to `rows_rejected`.
3. Refuses any table whose staging area is empty for this run.
4. Replaces the data:
   - `ref.*`: upsert.
   - month-keyed facts (`cell_month_fact`, `crash_point`, `unlocated_month`, `month_completeness`,
     `street_month_fact`): deletes the months present in staging, then inserts them.
   - `cell_gistar`, `cluster`: deletes the time windows present in staging, then inserts them.
5. Clears the published staging rows, records the run in `ops.published_run`, and marks the run `SUCCESS`.

If any constraint fails, the whole publication is rolled back and the previous data stays live.

---

## 5. Getting started

### 5.1 Requirements

| Tool | Needed for |
| --- | --- |
| Docker + Docker Compose v2, `make` | Database, Kafka and the whole data pipeline (no Python, Spark or Java needed on the host for it) |
| Java 21 (JDK) | Backend (the Maven wrapper downloads Maven itself) |
| Node.js ≥ 20 | Frontend |

### 5.2 First-time setup

```bash
# 1. Configuration: copy the template and change every password
cp .env.example .env

# 2. Build the images and start PostGIS
cd data-platform
make build
make up

# 3. Create the schema (Flyway, runs in a container)
make migrate

# 4. Create the login users spark_writer / api_reader from .env
make db-roles
```

`.env` variables:

| Variable | Used by | Meaning |
| --- | --- | --- |
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | postgis, `make migrate` | Database and superuser created the **first** time the `pgdata` volume is initialised. Changing them later does not change an existing database. |
| `PGHOST`, `PGPORT` | host tools (psql, DBeaver) | `localhost` / `5433`. Job containers override them with `postgis` / `5432`. |
| `PGDATABASE`, `PGUSER`, `PGPASSWORD` | ingestion, Spark | Writer login (member of `citypulse_writer`) |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | backend | Reader login (member of `citypulse_reader`) |
| `SPRING_FLYWAY_USER`, `SPRING_FLYWAY_PASSWORD` | backend | Superuser used by Flyway when the backend starts |
| `SERVER_PORT` | backend | HTTP port, `8083` |

### 5.3 Ports

| Service | Host address |
| --- | --- |
| PostgreSQL / PostGIS | `localhost:5433` (inside Compose: `postgis:5432`) |
| Kafka | `localhost:9094` (inside Compose: `kafka:9092`) |
| Backend API | `http://localhost:8083` |
| Frontend dev server | `http://localhost:5173` |
| JupyterLab (`make notebook`) | `http://127.0.0.1:8888` |

---

## 6. Running the data pipeline

All commands run from `data-platform/`. Every target calls `docker compose -f ../docker-compose.yml`;
job targets add `--build`, so code changes are picked up automatically.

### 6.1 Full load, step by step

```bash
cd data-platform

# 1. Neighborhood boundaries → lake + ops.source_snapshot (prints a snapshot id)
make ingest-nta

# 2. Build ref.nta and the H3 grid ref.h3_cell
make reference-geo SNAPSHOT_ID=<nta-snapshot-id>

# 3. Collisions CSV → lake/raw/collisions/<date>/ (prints the exact `make clean` command)
make ingest-collisions            # or: make ingest-collisions-soda (paginated API fallback)

# 4. Validate and clean → lake/clean/collisions/snapshot=<id>/ (Parquet)
make clean SNAPSHOT_ID=<collisions-snapshot-id> RAW_PATH=raw/collisions/<date>

# 5. Clean data → hotspots facts (cell_month_fact, crash_point, unlocated_month,
#    month_completeness, street_month_fact), one atomic publication
make collisions SNAPSHOT_ID=<collisions-snapshot-id>

# 6. Gi* statistics and clusters for every window and variable
make gistar
```

`RAW_PATH` can be relative to the lake (`raw/collisions/2026-12-01`) or a container path
(`/lake/raw/collisions/2026-12-01`). Re-running a step is safe: snapshots are deduplicated by
checksum and publication replaces whole months or windows.

### 6.2 All `make` targets

| Target | What it does |
| --- | --- |
| **Infrastructure** | |
| `make build` | Build every image (jobs, dev, postgis) |
| `make up` | Start `postgis` and `kafka` and wait until they are healthy |
| `make down` | Stop and remove the containers (volumes and data are kept) |
| `make ps` | Status of all services |
| `make logs` | Follow the logs (Ctrl-C to quit) |
| `make migrate` | Apply the Flyway migrations |
| `make db-roles` | Create or update the login users from `.env` (idempotent) |
| **Ingestion** | |
| `make ingest-nta` | Download NTA boundaries (GeoJSON) |
| `make ingest-collisions` | Download all collisions (bulk CSV) |
| `make ingest-collisions-soda` | Same, through the paginated SODA API |
| **Spark jobs** | |
| `make reference-geo SNAPSHOT_ID=…` | NTAs + H3 grid → `ref.*` |
| `make clean SNAPSHOT_ID=… RAW_PATH=…` | Raw CSV → clean Parquet |
| `make collisions SNAPSHOT_ID=…` | Clean Parquet → `hotspots` facts |
| `make gistar` | Facts → `cell_gistar` + `cluster` |
| `make smoke` | Sedona + H3 check on 10 hard-coded points (writes nothing) |
| `make db-smoke` | JDBC round trip + `ops.publish()` (writes then removes test rows) |
| **Quality** | |
| `make test` | Spark tests (without DB/Sedona) + ingestion tests |
| `make test-sedona` | Spark tests that need the Sedona JARs |
| `make test-db` | Spark tests against the database |
| `make lint` | `ruff` on both Python packages |
| `make notebook` | JupyterLab on `http://127.0.0.1:8888` (notebooks mounted at `/notebooks`) |
| `make install` | Build the Spark and ingestion images (alias of `install-spark` + `install-ingestion`) |

### 6.3 Checking a run

```bash
docker exec -it citypulse-postgis psql -U citypulse -d citypulse
```

```sql
-- Latest runs
SELECT job, status, rows_read, rows_valid, rows_rejected, started_at, error_message
FROM ops.pipeline_run ORDER BY started_at DESC LIMIT 10;

-- Rejections of a run
SELECT reason, n_rows FROM ops.pipeline_rejection WHERE run_id = '<run-id>';

-- Which run is live for each table
SELECT table_name, run_id, published_at FROM ops.published_run ORDER BY table_name;

-- Top 10 cells by number of crashes
SELECT cell_id, SUM(n_fatal + n_injury + n_no_injury) AS crashes
FROM hotspots.cell_month_fact GROUP BY cell_id ORDER BY crashes DESC LIMIT 10;
```

### 6.4 Optional: development seed

To work on the frontend without running the whole pipeline, publish a small realistic Gi\*
dataset into the running database (idempotent, never touches real data):

```bash
infra/postgres/dev-seed/seed_gistar_dev.sh
```

See [`infra/postgres/dev-seed/README.md`](infra/postgres/dev-seed/README.md).

---

## 7. Backend (Spring Boot API)

### 7.1 Modules

Maven multi-module project in `backend/` (Spring Boot 4.1, Java 21).

| Module | Content |
| --- | --- |
| `shared-kernel` | Value types without Spring: `CellId`, `Borough`, `Month`, `TimeWindow`, `Variable`, `Provenance`, `DataNature` |
| `platform` | Pipeline monitoring: latest runs, data freshness, published runs, grid lineage |
| `usecase-hotspots` | Hotspots use case (Gi\* ranking, BH correction, clusters, cell details) and the `geo` sub-package (NTAs, cells) |
| `app` | Spring Boot application: assembles the modules, owns the Flyway migrations, caching, error handling and integration tests |

Inside each module: `domain/model` + `domain/port` ← `application` ← `adapter/in/web` +
`adapter/out/postgis`. SQL queries are plain files under `src/main/resources/sql/<module>/`,
run with Spring's `JdbcClient`.

### 7.2 Run the backend

The database must be up, migrated, and the login users created (section 5.2).

```bash
cd backend/app

# Load .env into the shell (DB_URL, DB_USERNAME, DB_PASSWORD, SPRING_FLYWAY_*, SERVER_PORT)
set -a; . ../../.env; set +a

# Build and install all modules once (and after changing shared-kernel/platform/usecase-hotspots)
./mvnw -f ../pom.xml install -DskipTests

# Start the API on http://localhost:8083
./mvnw spring-boot:run
```

On startup Flyway applies any pending migration, then the API is available at:

- Swagger UI: <http://localhost:8083/swagger-ui.html>
- OpenAPI JSON: <http://localhost:8083/api-docs>
- Health: <http://localhost:8083/actuator/health>

Build a runnable jar instead:

```bash
cd backend/app
./mvnw -f ../pom.xml package -DskipTests
java -jar target/*.jar
```

### 7.3 Endpoints

**Platform** — `/api/v1/platform`

| Endpoint | Description |
| --- | --- |
| `GET /runs?job&limit=20` | Latest pipeline runs, newest first |
| `GET /freshness` | Freshness per source, live run per table, and grid lineage (version, resolution) |

**Hotspots** — `/api/v1/hotspots`

| Endpoint | Description |
| --- | --- |
| `GET /gistar?window&variable&borough&limit` | Cells ranked by Gi\* z-score, with BH correction and a `significant` flag (`limit` ≤ 500) |
| `GET /gistar/layer?window&variable` | Whole Gi\* family for the map layer (gzip-compressed) |
| `GET /clusters?window[&variable]` | Hotspot clusters as a GeoJSON FeatureCollection |
| `GET /windows` | Date range of each time window |
| `GET /cells/{cellId}/months?from&to` | Monthly crash counts of one cell |
| `GET /cells/{cellId}/gistar?window&variable` | Gi\* statistics, significance and rank of one cell |
| `GET /cells/{cellId}/crashes?from&to&severity&limit` | Crashes inside a cell as GeoJSON points, newest first (`limit` default 500, max 2000) |
| `GET /cells/{cellId}/summary?window&variable` | Cell summary: totals, severity split, victims, top factors and streets, hour and weekday distributions, Gi\* standing |
| `GET /data-quality?borough` | Share of unlocated crashes and month completeness flags |

**Geography** — `/api/v1/geo`

| Endpoint | Description |
| --- | --- |
| `GET /ntas?borough` | Neighborhoods (without geometry) |
| `GET /ntas/{ntaCode}?simplify` | One neighborhood with its GeoJSON boundary |
| `GET /cells?bbox=minLon,minLat,maxLon,maxLat` or `?nta=…` | H3 cells as GeoJSON (max 5000 cells, bbox ≤ 0.5 square degrees) |
| `GET /cells/{cellId}` | One cell with its NTA, borough and grid version |

Errors follow RFC 9457 (`application/problem+json`): `400` for invalid parameters, `404` for an
unknown cell or NTA. A known cell with no data returns `200` with empty data, not an error.

Examples:

```bash
curl "http://localhost:8083/api/v1/platform/freshness"
curl "http://localhost:8083/api/v1/hotspots/gistar?window=last36m&variable=n_injury&limit=10"
curl "http://localhost:8083/api/v1/hotspots/clusters?window=2025&variable=n_fatal"
curl "http://localhost:8083/api/v1/geo/ntas?borough=BROOKLYN"
```

### 7.4 Configuration

Set in `backend/app/src/main/resources/application.yml`, each overridable with an environment variable:

| Property | Env variable | Default | Meaning |
| --- | --- | --- | --- |
| `citypulse.hotspots.alpha` | `HOTSPOTS_ALPHA` | `0.05` | BH significance level |
| `citypulse.hotspots.max-page-size` | `HOTSPOTS_MAX_PAGE_SIZE` | `500` | Max `limit` of `/gistar` |
| `citypulse.hotspots.crashes.default-limit` | `HOTSPOTS_CRASH_DEFAULT_LIMIT` | `500` | Default `limit` of `/crashes` |
| `citypulse.hotspots.crashes.max-limit` | `HOTSPOTS_CRASH_MAX_LIMIT` | `2000` | Max `limit` of `/crashes` |
| `citypulse.geo.max-cells` | `GEO_MAX_CELLS` | `5000` | Max cells returned by `/geo/cells` |
| `citypulse.geo.max-bbox-area-sq-deg` | `GEO_MAX_BBOX_AREA` | `0.5` | Max bbox area |
| `citypulse.freshness.stale-threshold-days` | `FRESHNESS_STALE_DAYS` | `14` | Age after which data is marked stale |

---

## 8. Frontend (map)

```bash
cd frontend
cp .env.example .env     # VITE_BACKEND_ORIGIN=http://localhost:8083
npm install
npm run dev              # http://localhost:5173, proxies /api to the backend
```

| Script | What it does |
| --- | --- |
| `npm run dev` | Dev server with hot reload and API proxy |
| `npm run build` | Type-check then production build |
| `npm run preview` | Serve the production build |
| `npm test` | Unit tests (Vitest) |
| `npm run test:e2e` | Playwright smoke test (needs the dev server and the backend; first time: `npx playwright install chromium`) |
| `npm run lint` / `npm run format` | ESLint + Prettier check / fix |

More details in [`frontend/README.md`](frontend/README.md).

---

## 9. Docker command reference

### 9.1 Services

| Service | Image | Profile | Role |
| --- | --- | --- | --- |
| `postgis` | `citypulse/postgis-h3:17-3.5` (built from `infra/postgres/Dockerfile`) | default | Database, volume `pgdata`, healthcheck `pg_isready`, port `5433` |
| `kafka` | `apache/kafka:4.4.0` | default | Kafka broker in KRaft mode, volume `kafkadata`, port `9094` |
| `migrate` | `flyway/flyway:12.4.0-alpine` | `tools` | Applies the migrations (mounted read-only) |
| `ingestion` | `citypulse/ingestion:latest` | `jobs` | Runs `python -m citypulse_ingestion…` |
| `spark` | `citypulse/spark:latest` | `jobs` | Runs `python -m citypulse_spark.jobs…` (Java 17 JRE inside only because Spark needs a JVM) |
| `ingestion-dev`, `spark-dev` | `…:dev` | `dev` | Same images + pytest, ruff and the `tests/` folder (JupyterLab in `spark-dev`) |

Services in the `tools`, `jobs` and `dev` profiles never start with `up`: they run as one-off
containers with `docker compose run --rm`, after `postgis` is healthy. Job containers run as a
non-root user (uid 1000) and share the host folder `data-platform/lake/` mounted at `/lake`.

### 9.2 Commands (from the repository root)

**Lifecycle**

```bash
docker compose build postgis                    # build the PostGIS + h3 image
docker compose --profile jobs --profile dev build   # build every image
docker compose up -d --wait postgis kafka       # start the database and Kafka
docker compose ps -a                            # status
docker compose logs -f postgis                  # follow one service's logs
docker compose stop                             # stop, keep containers
docker compose down                             # stop and remove containers, keep volumes
docker compose down -v                          # ⚠ also deletes pgdata and kafkadata (all data)
```

**Migrations and one-off jobs**

```bash
docker compose run --rm migrate                                         # Flyway migrate
docker compose run --rm migrate info                                    # migration status
docker compose run --rm ingestion citypulse_ingestion.ingest --help
docker compose run --rm ingestion citypulse_ingestion.ingest collisions --method csv
docker compose run --rm ingestion citypulse_ingestion.ingest nta
docker compose run --rm --build spark citypulse_spark.jobs.reference_geo --snapshot-id <uuid>
docker compose run --rm --build spark citypulse_spark.jobs.clean_collisions \
    --snapshot-id <uuid> --raw-path raw/collisions/<date>
docker compose run --rm --build spark citypulse_spark.jobs.collisions --snapshot-id <uuid>
docker compose run --rm --build spark citypulse_spark.jobs.gistar
docker compose run --rm --entrypoint bash spark-dev                     # shell in the dev image
```

Add `--build` to `docker compose run` so the image is rebuilt with your latest code (the `make`
targets already do it).

**Database**

```bash
docker exec citypulse-postgis pg_isready -U citypulse -d citypulse     # is it ready?
docker exec -it citypulse-postgis psql -U citypulse -d citypulse       # interactive psql
psql "postgresql://citypulse@localhost:5433/citypulse"                 # from the host

# Backup and restore
docker exec citypulse-postgis pg_dump -U citypulse -Fc citypulse > citypulse.dump
docker exec -i citypulse-postgis pg_restore -U citypulse -d citypulse --clean < citypulse.dump
```

Useful psql commands: `\dn` (schemas), `\dt hotspots.*` (tables), `\d+ hotspots.cell_gistar`
(columns and constraints), `\du` (roles), `\df ops.*` (functions).

**Kafka**

```bash
docker exec -it citypulse-kafka /opt/kafka/bin/kafka-topics.sh \
    --bootstrap-server localhost:9092 --list
docker exec -it citypulse-kafka /opt/kafka/bin/kafka-topics.sh \
    --bootstrap-server localhost:9092 --create --topic <name>
```

**Cleanup**

```bash
docker image ls 'citypulse/*'       # project images
docker volume ls                    # pgdata and kafkadata volumes
docker system prune                 # remove stopped containers and dangling images
```

---

## 10. Tests and quality checks

| Part | Command | Notes |
| --- | --- | --- |
| Backend, everything | `cd backend/app && ./mvnw -f ../pom.xml verify` | Unit, ArchUnit and integration tests. Integration tests use **Testcontainers** (Docker must be running) and build a PostGIS + h3 image on first use |
| Backend, one test | `cd backend/app && ./mvnw test -Dtest=DatabaseMigrationTest` | Run `install` first (section 7.2) |
| Spark + ingestion | `cd data-platform && make test` | Also `make test-sedona`, `make test-db` |
| Python lint | `cd data-platform && make lint` | ruff |
| Frontend | `cd frontend && npm test && npm run lint` | |

The migration tests check that all migrations apply, that CHECK constraints reject bad data
(negative counts, upper-case `cell_id`, `p_value` of 1.5, a month not on the 1st), that
`ops.publish()` is atomic, and that `citypulse_reader` cannot write to `hotspots`.

GitHub Actions (`.github/workflows/backend.yml`) runs `mvn verify` with Java 21 on every push
that touches `backend/`.

---

## 11. Troubleshooting

| Symptom | Cause / fix |
| --- | --- |
| `could not translate host name "postgis"` | The job is not on the Compose network: use `make` or `docker compose run`, not `docker run`. |
| `connection refused … localhost:5433` inside a job | Check the job environment: `docker compose run --rm --entrypoint env spark`. |
| `password authentication failed` | The user in `.env` does not exist yet: run `make db-roles`. |
| `make migrate`: `permission denied for table flyway_schema_history` | `POSTGRES_USER` in `.env` is not the superuser that initialised `pgdata`. Restore its credentials. |
| `Permission denied` on `/lake` | Host uid is not 1000: `sudo chown -R 1000:1000 data-platform/lake`. |
| `ClassNotFoundException` (Sedona, `org.postgresql.Driver`) | Rebuild: `make build`, then check `docker compose run --rm --entrypoint ls spark /app/jars`. |
| A job runs old code | Use the `make` targets, or add `--build` to `docker compose run`. |
| Spark runs out of memory | The driver uses 4 GB: give Docker more memory. |
| Backend: `Could not resolve dependencies … shared-kernel` | Install the modules first: `./mvnw -f ../pom.xml install -DskipTests`. |
| API returns empty Gi\* or clusters | Run `make gistar` (or the dev seed); check `ops.published_run`. |
| `ops.publish` error `pipeline_rejection sum … != rows_rejected` | The job's rejection counts are inconsistent; the run is marked `FAILED` and nothing is published. |

---

## 12. Known limitations

- Only the accident-hotspots use case is implemented; cyclist risk and 311 complaints are designed only.
- Kafka runs but no job uses it yet: the pipeline is batch only.
- Spark runs in `local[*]` mode inside a single container, not on a cluster.
- `ops.pipeline_run.git_sha` is `unknown` for runs inside containers (the image has no git).
- The backend and the frontend are not containerised yet; they run on the host.
