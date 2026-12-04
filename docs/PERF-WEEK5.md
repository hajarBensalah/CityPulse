# Week 5 — Read-endpoint performance on real Week-4 data

_Measured 2026-12-04 · branch `feature/backend-week5-realdata-docs`; Gi*/cluster
section re-measured on real gistar-v1 data on `feature/backend-week5-gistar-e2e`_

## What was measured

The Week-4 `collisions` job was run locally end-to-end and published, then every
cell-month / hotspots read endpoint (plus `platform/freshness`) was called
against the real facts. This documents the data volumes, p50/p95 latency per
endpoint, and `EXPLAIN ANALYZE` plans for the heaviest queries.

**Conclusion up front:** every endpoint is far under the 300 ms budget. The
Week-4 fact-table endpoints measured at worst p95 = 31 ms; the Gi*/cluster
endpoints — now exercisable against **real gistar-v1 data** (151,640 Gi* rows,
706 clusters) — measured at worst p95 = 35.3 ms (the Week-5
`/hotspots/gistar/layer` full-family endpoint, 7,621 cells, gzipped), worst cold
query `Execution Time` = 33.5 ms. **No slow query (>300 ms) was found, so no
index is needed and no `V10` migration is proposed.** The existing V6 indexes already
serve every query via an index scan. The Gi*/cluster results that the earlier
revision flagged as un-measured are now in
[Gi* / clusters on real data](#gi--clusters-on-real-data-gistar-v1-2026-12-04).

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
| `hotspots.cell_gistar`       | 151,640 | 20 MB  | gistar-v1; 20 families, ~7,570–7,621 cells each (see [real-data Gi*](#gi--clusters-on-real-data-gistar-v1-2026-12-04)) |
| `hotspots.cluster`           | 706     | 1.5 MB | 20 families, 11,123 cluster cells total |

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
| `GET /platform/freshness` | 4.9 | 6.0 | — |

> The Gi*/cluster endpoints returned 0 rows here (empty tables at the time). They
> are now measured against real gistar-v1 data in
> [Gi* / clusters on real data](#gi--clusters-on-real-data-gistar-v1-2026-12-04).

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

## Gi* / clusters on real data (gistar-v1, 2026-12-04)

The earlier revision could only run `find_gistar.sql` / `find_clusters.sql`
against **empty** tables. The `gistar` job (gistar-v1, contract v1.2) has since
published real data to the local DB, so these were re-measured. The Gi* universe
(P1) holds: `cell_gistar` is dense over each window's universe, **not** the whole
grid — 20 families of ~7,570–7,621 cells (151,640 rows), well below the ~500 k
worst case the old caveat sized.

Same methodology (app as `citypulse`, warm, 1 warm-up + n = 60 serial calls,
`docs/perf/bench-week5.sh`):

| Endpoint | p50 (ms) | p95 (ms) | rows out |
|----------|---------:|---------:|---------:|
| `GET /hotspots/gistar?window=last36m&variable=n_fatal` (top 100) | 15.1 | 24.6 | 100 |
| `GET /hotspots/gistar …&variable=n_cyclist_hurt&limit=500` (max family, 7,621) | 16.7 | 21.3 | 500 |
| `GET /hotspots/gistar …&variable=n_injury&borough=QUEENS&limit=500` | 16.3 | 23.7 | 500 |
| `GET /hotspots/gistar/layer?window=last36m&variable=n_fatal` (**full family, 7,621**) | 9.1 | 34.2 | 7,621 |
| `GET /hotspots/gistar/layer …&variable=n_cyclist_hurt` (full family, 7,621) | 8.6 | 31.2 | 7,621 |
| `GET /hotspots/gistar/layer …` as above, `Accept-Encoding: gzip` | 13.1 | 35.3 | 7,621 |
| `GET /hotspots/cells/{id}/gistar` (scored hotspot cell) | 13.6 | 18.9 | 1 |
| `GET /hotspots/clusters?window=last36m` (all variables, 159 features) | 14.9 | 17.7 | 159 |
| `GET /hotspots/clusters?window=last36m&variable=n_fatal` | 11.1 | 16.6 | ~30 |
| `GET /hotspots/windows` (date ranges, Week-5) | 5.6 | 10.8 | 5 |

Worst Gi*/cluster p95 = **35.3 ms**, far inside 300 ms. The `/gistar*` paths run
Benjamini–Hochberg over the full ~7.6 k-cell family in the JVM on every request;
the family fetch itself is `@Cacheable` by published `run_id`, so after the first
call the DB is not touched again until a republish. HTTP p50s are therefore below
the cold SQL cost shown next.

**`/hotspots/gistar/layer` (Week-5, full family for the map).** The map
choropleth needs every scored cell of a `(window, variable)`, not the top 500
that `/gistar` caps at, so `layer` returns the whole family uncapped and compact
(`{cellId, z, p, significant, hotspot}`, no geometry — the client rebuilds the
H3 boundaries). Even returning all 7,621 cells it is the fastest `/gistar*` p50
(≈9 ms): it skips the sort, the borough pass and the 500-row `rank` assignment,
and shares the same `run_id`-keyed family cache, so only the BH pass and JSON
serialization remain. The uncompressed body is ~836 kB; with `Accept-Encoding:
gzip` (now enabled server-side, `min-response-size` 2 kB) it ships at ~26 kB
(~33×), adding ~4 ms of p50 compression cost — still p95 = 35.3 ms. Measured the
same way (1 warm-up + n = 60 serial, `docs/perf/bench-week5.sh`).

### EXPLAIN ANALYZE — densest family (`find_gistar.sql`, 7,621 rows)

```
Nested Loop (actual time=0.214..33.145 rows=7621)                 -- + ref.h3_cell by PK
  -> Nested Loop (rows=7621)                                      -- + source_snapshot by PK
     -> Nested Loop (rows=7621)                                   -- + pipeline_run (Memoize, 1 miss)
        -> Hash Join (rows=7621)  Hash Cond: g.run_id = pub.run_id
           -> Bitmap Heap Scan cell_gistar (rows=7621)            -- 150 heap blocks
              -> Bitmap Index Scan idx_cell_gistar_window_var     -- V6 index
                 Index Cond: time_window='last36m' AND variable='n_cyclist_hurt'
           -> Index Scan published_run_pkey (rows=1)
Execution Time: 33.547 ms
```

Fully index-served, all buffers `shared hit`: the V6 `idx_cell_gistar_window_var`
selects the family, the three `ops.*` joins are PK index scans (`pipeline_run`
memoized to one lookup), and each cell joins `ref.h3_cell` by PK. 33.5 ms is the
cold cost of materializing 7,621 rows with 7,621 PK probes into `h3_cell`.

### EXPLAIN ANALYZE — clusters (`find_clusters.sql`, 159 rows + ST_AsGeoJSON)

```
Sort (actual time=1.225..1.233 rows=159)  Sort Key: n_cells DESC, cluster_id, variable
  -> Nested Loop (rows=159)
     -> Hash Join  Hash Cond: cl.run_id = pub.run_id
        -> Seq Scan cluster cl (rows=159)   Rows Removed by Filter: 547   -- 706-row table
        -> Index Scan published_run_pkey (rows=1)
     -> Index Scan pipeline_run_pkey / source_snapshot_pkey (rows=1 each)
Execution Time: 11.588 ms
```

The seq scan on the 706-row `cluster` table is the right plan (its GiST index is
for spatial reads, not this `time_window` filter); `ST_AsGeoJSON` of 159 polygons
is included in the 11.6 ms.

### Index proposal

**None.** Every query is index-served; the Gi* families scan the V6
`idx_cell_gistar_window_var`, and the only seq scan is on the kB-sized `cluster`
table where a scan is optimal. Worst cold query 33.5 ms, worst p95 35.3 ms — no
query approaches the 300 ms budget, so no `V10` migration is proposed. The first
lever if a future, larger dataset regresses the Gi* path is the `ref.h3_cell` PK
probe per cell (already the cheapest join shape), not a new index.

---

## Cell-detail endpoints (crash_point, v1.3 — 2026-12-04)

_Branch `feature/cell-crash-details`._ Two new reads back the cell-detail panel:
`GET /cells/{id}/crashes` (GeoJSON points) and `GET /cells/{id}/summary`
(aggregates + Gi* standing). Both go through one cached per-cell fetch.

### Query shape

The single DB query that both endpoints share is `find_crashes.sql`: all
published crashes of one cell, newest first. It is served by the new V10 index
`idx_crash_point_cell_date (cell_id, crash_date DESC)` — a single-cell index
range scan, then four PK joins (`published_run`, `pipeline_run`,
`source_snapshot`) of one row each, plus `ST_AsGeoJSON` per point:

```
Index Scan using idx_crash_point_cell_date on crash_point   (cell_id = $1)
  -> Nested Loop  published_run_pkey / pipeline_run_pkey / source_snapshot_pkey (1 row each)
```

The result is cached by the live `run_id` (cache `cellCrashes`), so repeat
clicks and the summary's reuse are in-process; all date/severity filtering,
paging and aggregation (severity split, victims, top factors/streets, 24h/7d
distributions) run in Java over that list. The summary additionally reuses the
**already-cached** Gi* family (`GetCellGistarUseCase`) and the cheap
`/windows` resolution — no extra heavy query.

### Bound

The per-cell list is small: in the Week-4 real data the **busiest** cell
(`892a100d6bbffff`) holds 2,099 crashes over 128 months, and `crash_point` has
one row per located crash — so the worst-case cached list is a few thousand
rows, filtered/aggregated in microseconds. The index scan touches only the one
cell's rows.

### Measurement status

The IT suite (`HotspotsCrashesIT`, 14 tests on Testcontainers) exercises both
endpoints end-to-end on fixture data with sub-millisecond queries. A **real-data
p95** (as for the other endpoints above) is **pending the first v1.3
`collisions` publish** that writes `hotspots.crash_point` locally; given the
single-cell index scan and the few-thousand-row bound, it is expected to land in
the same low-single-digit-to-tens-of-ms range as `/cells/{id}/months`
(p95 = 31 ms) — far under the 300 ms budget. Re-run `docs/perf/bench-week5.sh`
with the two new paths after the publish to record the numbers here.

### Index proposal

**None beyond V10.** `idx_crash_point_cell_date` is created with the table (it is
the access path for the only query) and `GiST(geom)` covers spatial/bbox use.
