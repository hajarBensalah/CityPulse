# Week 4 — Collisions facts (clean → hotspots)

## Overview

`jobs/collisions.py` turns the week-2 clean Parquet into the four UC1 fact
tables of contract **hotspots-v1.1** and publishes them in **one**
`ops.publish` call:

| Table | Grain | Notes |
|-------|-------|-------|
| `hotspots.cell_month_fact` | `(cell_id, month)` | Sparse; `n_fatal`/`n_injury`/`n_no_injury` exclusive, `n_cyclist_hurt` a subset |
| `hotspots.unlocated_month` | `(borough, month)` | `n_unlocated`, `n_total` = located + unlocated |
| `hotspots.month_completeness` | `month` | Baseline = median of the same calendar month 2023–2025 |
| `hotspots.street_month_fact` | `(location_key, month)` | Crashes with an `on_street_name` |

Spark writes raw counts only (no weights, no ranking). The run is wrapped in
`pipeline_run(job='collisions', grid_version=GRID_VERSION, h3_resolution=9)`.
Before publishing, the job **reconciles** each month and fails the run on any
mismatch:
`Σ cell classes + n_unlocated = clean rows = Σ unlocated_month.n_total = month_completeness.n_crashes`.

## What each file does

| File | Change |
|------|--------|
| `spark/src/citypulse_spark/jobs/collisions.py` | New job (replaces the week-1 stub). `prepare` → per-crash cell + class flags; `build_facts` → the 4 tables; `reconcile`; `run_job` |
| `spark/src/citypulse_spark/common/session.py` | `read_table()` (JDBC read, writer role) sharing one `_jdbc()` config with `write_staging()` |
| `spark/src/citypulse_spark/jobs/clean_collisions.py` | `_swap_cross_off()`: undoes NYC's CROSS/OFF STREET NAME swap, fails if the pattern changes. `method_version` → `collisions-clean-v2` |
| `spark/tests/test_collisions.py` | 10 unit tests (`sedona`) + 1 DB test (`db`) |
| `spark/tests/test_clean_collisions.py` | 2 swap tests |
| `Makefile` | `make collisions SNAPSHOT_ID=<uuid>` |
| `contracts/sources/nyc-collisions-h9gi.md` | CROSS/OFF swap rule + profile |
| `contracts/db/hotspots-v1.md` | Derivation rules for `month_completeness` (pre-2023), `unlocated_month`, `street_month_fact` |

### Rules the job applies

- **Cell:** `lower(hex(ST_H3CellIDs(ST_Point(lon, lat), 9, false)[0]))` for
  `LOCATED` crashes. A cell not in `ref.h3_cell` → unlocated, counted as
  `off-grid` in the log (0 on the current grid).
- **Classes:** `n_fatal = killed > 0`; `n_injury = injured > 0 AND killed = 0`;
  `n_no_injury` = neither; `n_cyclist_hurt = cyclist_injured > 0 OR cyclist_killed > 0`.
- **Borough:** from the record, NULL → `UNKNOWN`.
- **Completeness:** every month gets a row; months before 2023 use the same
  calendar-month 2023–2025 baseline (they come out `COMPLETE`, volumes were
  higher). A calendar month with no baseline fails the run.
- **Street:** no `on_street_name` → excluded (logged). `INTERSECTION` iff
  `cross_street_name` present. `location_key` = first 16 hex of
  `sha256('<type>|<borough>|<ON>|<CROSS or "">')`.
- **Whole months:** facts are built from the whole snapshot, so every month in
  staging is complete (publish replaces whole months).
- **Preconditions** (checked before a run row is created): clean snapshot dir
  exists; `ref.h3_cell` non-empty and entirely on `GRID_VERSION`.

## How to use

```bash
cd data-platform
make up && make migrate                       # DB at V9
make clean SNAPSHOT_ID=<uuid> RAW_PATH=raw/collisions/<date>   # re-run: clean v2 (swap)
make reference-geo SNAPSHOT_ID=<nta uuid>     # grid, if not loaded
make collisions SNAPSHOT_ID=<uuid>            # ~1m40 on 2.31M rows
```

The job prints one summary line (`collisions: …`) with the figures below.

### Tests

```bash
make test          # spark unit 17 + ingestion 7
make test-sedona   # 20 (10 new collisions tests)
make test-db       # 4 (new: collisions run twice ≈ 3.5 min)
make lint
make db-smoke
```

| Suite | Before week 4 | After |
|-------|---------------|-------|
| `test` (spark + ingestion) | 15 + 7 | 17 + 7 |
| `test-sedona` | 10 | 20 |
| `test-db` | 3 | 4 |
| `lint` | clean | clean |
| `db-smoke` | pass | pass |

The DB test runs the job twice on the **real** snapshot found in the lake.
Publish replaces whole months, so a synthetic snapshot would overwrite real facts.
It checks identical counts, `SUCCESS`, `grid_version = GRID_VERSION`,
`published_run` rows for all 4 tables, and that staging is empty.

## Results (2026-12-03, snapshot `36784e3c-f307-4642-a452-44d0f1bea820`, run `941b4881-54b2-47ba-9421-b340cd7e77db`)

| Table | Rows |
|-------|------|
| `cell_month_fact` | 669,963 (6,738 distinct cells) |
| `unlocated_month` | 1,038 |
| `month_completeness` | 173 (2012-07 → 2026-11) |
| `street_month_fact` | 1,246,585 (1,151,651 INTERSECTION, 94,934 MIDBLOCK) |

- **Crashes:** 2,309,718. Located in a cell: 2,060,168. **Unlocated: 249,550
  (10.80%)**, 0 off-grid. By borough: UNKNOWN 30.2%, the five boroughs 2.4–3.4%.
- **Classes:** 3,023 fatal, 508,133 injury, 1,549,012 no-injury; 63,666 cyclist hurt.
- **Incomplete months: none.** From 2023 on, the lowest month is 86% of its
  baseline. 2026-11 (data as of 2026-11-29) is at 91%.
- **Reconciliation:** all 173 months pass.
- **Streets:** 512,182 crashes without `on_street_name` excluded; the
  1,797,536 included split 1,420,465 intersection / 377,071 midblock.

### Source finding: CROSS/OFF swap

Before the clean fix, `street_month_fact` was 100% MIDBLOCK: in NYC's export
`ON` and `CROSS STREET NAME` never co-occur, and `CROSS` holds addresses
while `OFF` holds the intersecting street. Clean v2 swaps them back and fails
if the pattern ever changes. See the source contract.

## Fix: runs without publish stayed RUNNING

`pipeline_run(publish=())` (used by `clean`) wrote counts but never a final
status, since only `ops.publish` set `SUCCESS`. Now such a run is set to
`SUCCESS` in the same transaction as its counts (`FAILED` on exception, as
before). Publishing runs are unchanged. Tests: 2 mock tests and 1 `db` test in
`test_run.py`. The DB test runs in one rolled-back transaction, so it leaves no rows.

The 5 runs already stuck (3 clean, 2 old `db-smoke-v1`) were closed as
`FAILED` with a note by the one-off `infra/postgres/oneoff/2026-12-03_fail_stuck_runs.sql`
(not a migration). It is dry-run by default, `-v apply=1` commits, and it is safe to
re-run (`UPDATE 0`). It was applied to Zac's local DB on 2026-12-03.

## What's next

- `gistar` job: all 5 windows × 4 variables, dense over the grid (see the Gi* universe
  proposal P1 in the contract).
- `cluster` job: `cluster_id` per contract v1.1; all variables of a window in one publish.
