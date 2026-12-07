# Week 3 — Reference Geography (NTA + H3 grid)

## Overview

This week we filled the `ref` schema. The `reference_geo` job loads the
NYC Neighborhood Tabulation Areas (NTA 2020) into `ref.nta`. It also builds
the H3 resolution-9 grid over the NYC bounding box into `ref.h3_cell`, with
each cell tagged by the NTA and borough that contain its centroid. Both
tables follow the load protocol: staging, then **one** `ops.publish` call.
Spark never writes or deletes `ref.*` directly.

No Flyway migration changed (V1–V8 untouched).

---

## What each file does

### 1. Reference geo job

**File:** `data-platform/spark/src/citypulse_spark/jobs/reference_geo.py`

**Purpose:** NTA GeoJSON snapshot → `staging.nta` + `staging.h3_cell` →
`ops.publish(run_id, ARRAY['ref.nta','ref.h3_cell'])`.

| Step | Function | What it does |
|------|----------|--------------|
| Locate input | `resolve_snapshot()` | Reads `source/format/checksum` from `ops.source_snapshot`, then finds `raw/nta/*/manifest.json` with the same sha256 and re-hashes the file. Fails before opening a run if anything mismatches. |
| NTAs | `build_nta()` | Maps `nta2020 → nta_code`, `ntaname → nta_name`, `upper(trim(boroname)) → borough`. Geometry: `ST_MakeValid` → polygons only → `ST_Multi` → SRID 4326. |
| Grid | `build_grid()` | `ST_H3CellIDs(bbox, 9, fullCover=true)`. `cell_id = lower(hex(id))`, geom = `ST_H3ToGeom`, Polygon 4326. |
| Assign | `assign_nta()` | Sedona **broadcast** spatial join, `ST_Intersects(nta.geom, ST_Centroid(cell))`. A centroid on a shared border matches both NTAs; the lowest `nta_code` wins and the tie count is logged. No match → `nta_code` and `borough` both NULL. |
| Load | `run_job()` | `pipeline_run(job='reference_geo', grid_version, h3_resolution=9, publish=(...))`. Writes staging through `write_staging()`, with geometry sent as hex EWKB (Postgres casts it thanks to `stringtype=unspecified`). |

**Rejections** (`run.reject`, codes allowed by the `pipeline_rejection` CHECK):

| Problem | Code |
|---------|------|
| null/blank `nta2020` | `MISSING_ID` |
| repeated `nta_code` (keeps the first by name) | `DUPLICATE_ID` |
| borough not one of the 5, or no usable polygon after `ST_MakeValid` | `UNPARSEABLE_ROW` ⚠ |

⚠ The CHECK list has no borough or geometry code, so `UNPARSEABLE_ROW` is the
closest existing fit. If an exact code is wanted, that needs a **V9**
migration extending `pipeline_rejection_reason`, e.g. with
`INVALID_BOROUGH` and `INVALID_GEOMETRY`. It was proposed, not written.

**Grid bbox:** the contract bbox (lat 40.49–40.92, lon −74.27 to −73.68),
imported from `clean_collisions`, padded by 0.01° like V8's seed. The full
cover of that box contains every cell touching the contract bbox edges
**and** every cell V8 seeded. That matters because `ops.publish` upserts and
never deletes: a smaller grid would leave V8 cells with a stale
`grid_version` and a NULL NTA.

**`grid_version` = `h3-4.1.1/nyc-bbox-v1`.** This is the h3-java version
bundled in `sedona-spark-shaded-4.0_2.13-1.9.1.jar`
(`META-INF/maven/com.uber/h3/pom.properties`). It replaces V8's
`h3-4.1.0/...` label on every row. Note: `pipeline_run()`'s default
`grid_version` is still `h3-4.1.0/nyc-bbox-v1`. The week 4 `collisions`
aggregation must pass `reference_geo.GRID_VERSION` explicitly (Rule 9: grid
lineage).

---

### 2. `pipeline_run(publish=...)` (additive)

**File:** `data-platform/spark/src/citypulse_spark/common/run.py`

New optional argument `publish: tuple[str, ...] = ()`. When set,
`SELECT ops.publish(run_id, publish)` runs in the **same transaction** as the
row-count update and rejection inserts. A failed publish then takes the
existing FAILED path, instead of leaving the run stuck at `RUNNING` after the
context manager has exited. Existing callers pass nothing and behave exactly
as before.

---

### 3. Tests

**File:** `data-platform/spark/tests/test_reference_geo.py`

| Test | Marker | Checks |
|------|--------|--------|
| `TestBuildNta.test_bad_rows_rejected_by_reason` | sedona | 2 × MISSING_ID, 3 × UNPARSEABLE_ROW (bad borough, null geom, Point), 1 × DUPLICATE_ID; read = valid + rejected |
| `TestBuildNta.test_borough_upper_and_multipolygon_4326` | sedona | `" manhattan "` → `MANHATTAN`; MultiPolygon, SRID 4326 |
| `TestBuildNta.test_invalid_polygon_is_made_valid` | sedona | a bow-tie becomes a valid MultiPolygon, not a rejection |
| `TestGrid.test_cell_format` | sedona | `^[0-9a-f]{15}$`, resolution 9, Polygon 4326, unique ids |
| `TestGrid.test_full_bbox_coverage` | sedona | a 61×61 lattice over the contract bbox (edges + corners) ⊆ grid |
| `TestAssignNta.test_centroid_assignment_and_null_outside` | sedona | two synthetic squares get the right NTA; Staten Island point → NULL/NULL; no cell lost |
| `TestAssignNta.test_tie_goes_to_lowest_code` | sedona | two identical polygons → lowest code |
| `test_run_twice_is_idempotent` | db | two real runs: identical `ref.nta`/`ref.h3_cell` counts, both SUCCESS, `published_run` rows for both tables, staging emptied, no row with another `grid_version` |
| `test_located_crashes_all_map_to_a_cell` | db | every week 2 LOCATED crash's res-9 cell exists in `ref.h3_cell`; prints the null-NTA share |

---

### 4. Makefile target

**File:** `data-platform/Makefile`: `make reference-geo SNAPSHOT_ID=<uuid>`.

---

### 5. NTA download URL fix

**File:** `data-platform/ingestion/src/citypulse_ingestion/ingest.py`

`make ingest-nta` failed with **HTTP 400**: the Socrata geospatial export no
longer accepts `type=GeoJSON`. The URL now uses `format=GeoJSON`. Nothing
else changed (same function, output, lake path and manifest).

---

## How to use everything

Run from `data-platform/`. Prerequisites are as in Week 2 (`.env`, `make build`, `make up`,
`make migrate`).

```bash
cd data-platform

# 1. Download the NTA boundaries (prints the snapshot_id)
make ingest-nta

# 2. Load ref.nta + ref.h3_cell (one ops.publish for both)
make reference-geo SNAPSHOT_ID=<uuid>
```

Re-running is safe: publish upserts by primary key, so counts stay the same.

### Run tests

```bash
make test          # unit tests (no DB, no Sedona)
make test-sedona   # includes the reference_geo unit tests
make test-db       # includes the reference_geo load + crash coverage (needs an NTA snapshot
                   # and week 2 clean collisions in the lake)
make lint
```

---

## Results (2026-12-03, NTA snapshot `901df2da-cadb-4629-9392-1e89c108dc0a`)

| Metric | Value |
|--------|-------|
| NTA features read / loaded / rejected | 262 / 262 / 0 (all MultiPolygon, 5 boroughs) |
| `ref.h3_cell` cells | 25,066 |
| Cells with an NTA | 7,414 (**29.6%**; the rest is water, NJ and Nassau inside the bbox) |
| Centroid ties | 0 |
| Run twice | identical counts (262 / 25,066), both runs SUCCESS |
| Week 2 LOCATED crashes (snapshot `36784e3c…`) | 2,060,168 |
| … mapped to a `ref.h3_cell` | **100%** (0 missing) |
| … in a null-NTA cell | 26,764 (1.30%) |

The 1.30% are crashes on bridges, piers and shorelines, whose cell centroid
falls in water or just outside an NTA. They stay located (they have a cell),
but they have no NTA or borough through the grid.

---

## Files modified

| File | Change | Reason |
|------|--------|--------|
| `spark/src/citypulse_spark/jobs/reference_geo.py` | stub → job | The week 3 deliverable |
| `spark/tests/test_reference_geo.py` | new | Unit, DB and coverage tests |
| `spark/src/citypulse_spark/common/run.py` | **additive**: optional `publish=()` | Publish inside the run's try block so a failed publish marks the run FAILED (load protocol step 5) |
| `data-platform/Makefile` | new `reference-geo` target | How to run |
| `ingestion/src/citypulse_ingestion/ingest.py` | URL `type=` → `format=` | Pre-existing bug: `make ingest-nta` returned HTTP 400, so there was no input snapshot |
| `docs/WEEK3-GUIDE.md` | new | This guide |

Reused without edits: `get_spark`, `lake_path`, `write_staging` (session.py);
`pipeline_run`, `PipelineRun.reject`, `_get_db_conn` (run.py); the NYC bbox
constants (clean_collisions.py).

**Graph check** (`graphify update .`, Phase 0 vs now: 494→541 nodes, 768→910 edges):
all new nodes are in `reference_geo.py` or `test_reference_geo.py`. The only
other edge differences are identical pairs re-keyed onto regenerated
`Path`/`UUID` nodes, plus `run.py`'s docstring node rebuilt after its text
changed. No existing module gained a dependency. The new edges all start at
`reference_geo` (→ `run`, `session`, `clean_collisions`). The graph does not
cover the Flyway SQL (`tree_sitter_sql` is not installed).

**Non-regression:** `make test` 15 + 7 passed, `make test-sedona` 3 → 10,
`make test-db` 1 → 3, `make lint` clean, `make db-smoke` PASSED. The old
tests are the same as the baseline.

---

## What's next (Week 4+)

| Week | Task |
|------|------|
| 4–5 | `collisions` aggregation → `cell_month_fact` etc. Pass `grid_version=reference_geo.GRID_VERSION`. |
