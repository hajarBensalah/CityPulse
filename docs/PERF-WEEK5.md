# Week 5 — Read-endpoint performance on real Week-4 data

_Measured 2026-12-04 · branch `feature/backend-week5-realdata-docs` · backend `004f16c`_

## What was measured

The Week-4 `collisions` job was run locally end-to-end and published, then every
cell-month / hotspots read endpoint (plus `platform/freshness`) was called
against the real facts. This documents the data volumes, p50/p95 latency per
endpoint, and `EXPLAIN ANALYZE` plans for the heaviest queries.

**Conclusion up front:** every endpoint is far under the 300 ms budget
(worst p95 = 31 ms, worst query `Execution Time` < 1 ms). **No slow query (>300 ms)
was found, so no index is needed and no `V10` migration is proposed.** The
existing V6 indexes already serve every query via an index scan. See
[Gi* / clusters caveat](#gi--clusters-caveat) for the one path not yet exercisable.

## How the data was loaded

Pipeline run against the local Compose Postgres (`citypulse-postgis`, PostGIS
17 / `postgresql-17-h3`), per `docs/WEEK4-GUIDE.md`:

```
make migrate                                           # schema at V9
make ingest-nta         → snapshot d5864b40…           # 262 NTAs
make reference-geo SNAPSHOT_ID=d5864b40…               # 25,066 res-9 cells, grid h3-4.1.1/nyc-bbox-v1
make ingest-collisions  → snapshot 0a73e058…           # CSV bulk export, data_as_of 2026-11-30
make clean   SNAPSHOT_ID=0a73e058…                     # collisions-clean-v2, 1,523,319 valid rows
make collisions SNAPSHOT_ID=0a73e058…                  # builds + publishes the 4 fact tables
```

> The CSV **bulk export** of `h9gi-nx95` returned 528,825 source rows; after the
> clean step 1,523,319 crash records were kept (the bulk CSV packs multiple
> records per export line). This is a smaller slice than the ~2.3 M in the
> Week-4 guide, but it is real NYC data at a realistic shape and volume for
> latency work. Re-run with `--method soda` or the full export to get the whole
> history.

### Data volumes (published)

| Table | Rows | On-disk | Notes |
|-------|-----:|--------:|-------|
| `hotspots.street_month_fact` | 742,764 | 140 MB | not read by the endpoints below |
| `hotspots.cell_month_fact`   | 482,666 | 67 MB  | 6,699 distinct cells, months 2016-04 → 2026-11 (128 months) |
| `hotspots.unlocated_month`   | 768     | 144 kB | 6 boroughs incl. UNKNOWN |
| `hotspots.month_completeness`| 128     | 64 kB  | one row per month |
| `hotspots.cell_gistar`       | 0       | —      | `gistar` job not built yet |
| `hotspots.cluster`           | 0       | —      | `cluster` job not built yet |

Busiest cell used in the benchmark: `892a100d6bbffff` — 128 months, 2,099 crashes.

## Latency

Environment: app jar run as `api_reader` against the Compose DB on the same host;
`springdoc`/Flyway disabled; warm JVM + warm page cache; 1 warm-up call then
n = 60 serial requests per endpoint (`docs/perf/bench-week5.sh`). Numbers are
wall-clock HTTP round-trip over loopback, so they include JSON serialization and
the Hikari/Tomcat path, not just SQL.

| Endpoint | p50 (ms) | p95 (ms) | rows out |
|----------|---------:|---------:|---------:|
| `GET /hotspots/cells/{id}/months` (128-month busiest cell) | 7.2 | 31.2 | 128 |
| `GET /hotspots/cells/{id}/months` (36-month window) | 6.1 | 16.9 | 36 |
| `GET /hotspots/cells/{id}/months` (empty cell) | 5.7 | 8.3 | 0 |
| `GET /hotspots/data-quality` (all boroughs) | 6.9 | 20.7 | 896 (768+128) |
| `GET /hotspots/data-quality?borough=BROOKLYN` | 5.9 | 15.3 | ~256 |
| `GET /hotspots/gistar?window=last36m&variable=n_fatal` | 3.7 | 13.5 | 0 (no data) |
| `GET /hotspots/cells/{id}/gistar` | 4.4 | 18.7 | 0 (no data) |
| `GET /hotspots/clusters?window=last36m` | 3.6 | 4.8 | 0 (no data) |
| `GET /platform/freshness` | 4.9 | 6.0 | — |

All well inside 300 ms. The p95 tail (20–31 ms) is JVM/GC jitter on the larger
JSON bodies, not the database — see the sub-millisecond `Execution Time` below.

## EXPLAIN ANALYZE (heaviest queries)

Captured with `EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)` as the DB superuser (plans
are role-independent). Full SQL lives in
`usecase-hotspots/src/main/resources/sql/hotspots/`.

### `find_cell_months.sql` — busiest cell, full range (128 rows)

```
Sort (actual time=0.819..0.824 rows=128)                      -- order by month
  -> Nested Loop  (rows=128)                                   -- + source_snapshot
     -> Nested Loop (rows=128)                                 -- + pipeline_run
        -> Nested Loop (rows=128)                              -- + published_run filter
           -> Index Scan published_run_pkey (rows=1)
           -> Bitmap Heap Scan cell_month_fact (rows=128)
              -> Bitmap Index Scan cell_month_fact_pk
                 Index Cond: cell_id = … AND month BETWEEN … AND …
Execution Time: 0.888 ms
```

The composite PK `(cell_id, month)` serves the single-cell range scan directly;
the three `ops.*` joins are PK index scans of one row each. Buffers all `shared hit`.

### `find_unlocated_months.sql` (all boroughs, 768 rows)

```
Sort (rows=768)  Sort Key: u.month, u.borough
  -> Hash Join  Hash Cond: u.run_id = pub.run_id
     -> Seq Scan unlocated_month (rows=768)       -- 7 pages, correct for a tiny table
     -> Hash -> Index Scan published_run_pkey (rows=1)
Execution Time: 0.513 ms
```

### `find_month_completeness.sql` (128 rows)

```
Sort (rows=128)  Sort Key: mc.month
  -> Hash Join  Hash Cond: mc.run_id = pub.run_id
     -> Seq Scan month_completeness (rows=128)     -- 2 pages
     -> Hash -> Index Scan published_run_pkey (rows=1)
Execution Time: 0.148 ms
```

The seq scans on `unlocated_month` (7 pages) and `month_completeness` (2 pages)
are the right plan — the tables are a few kB; an index would be slower. No change.

## Gi* / clusters caveat

`find_gistar.sql` and `find_clusters.sql` could only be run against an **empty**
`cell_gistar` / `cluster` (the Spark `gistar`/`cluster` jobs do not exist yet).
The planner already picks the right index even empty:

```
Index Scan using idx_cell_gistar_window_var on cell_gistar
  Index Cond: (time_window = 'last36m' AND variable = 'n_fatal')
```

When the `gistar` job lands, `cell_gistar` becomes **dense**: ~25,066 cells ×
5 windows × 4 variables ≈ **500 k rows** (or ~7,414 × 20 ≈ 148 k if the P1
universe proposal is adopted). A single `(window, variable)` family is then
7–25 k rows fetched by `idx_cell_gistar_window_var` and joined to `ref.h3_cell`
by PK. That is the same index-scan shape measured above at a comparable row
count, so it is expected to stay well under budget — but **this must be
re-measured once real Gi* data exists**, and is the only open perf risk. A
realistic Gi* fixture for functional testing ships in
`app/src/test/resources/fixtures/` and `infra/postgres/dev-seed/` (Week-5 task 2).

### Index proposal

**None.** Every query is index-served and sub-millisecond; the two seq scans are
on kB-sized tables where a scan is optimal. No `V10` migration is proposed. If a
future dense-Gi* re-measurement shows a regression, the first lever is confirming
`idx_cell_gistar_window_var` selectivity (it already exists from V6), not a new
index.
