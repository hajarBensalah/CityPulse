# CityPulse Backend — Current State

_Snapshot: 2026-12-04 · branch `feature/backend-week5-gistar-e2e` (off `backend_dev`,
which now carries the merged Data-Dev week-5 `gistar` job output)_

## Overview

Multi-module Maven project (Spring Boot 4.1.3, Java 21) implementing the
**read side** of CityPulse Use Case 1 (accident hotspots). Hexagonal
architecture per use case. The backend only **reads** from PostGIS; Spark owns
all writes via `staging.*` + `ops.publish()`.

> Build note: the environment JDK is 25; the build targets release 21. Tests
> run on JDK 25. Spring Boot 4.1 ships **Jackson 3** (`tools.jackson`) as the
> HTTP mapper — there is no injectable Jackson-2 `ObjectMapper` bean, so raw
> GeoJSON is embedded with `@JsonRawValue` on a `String`, not a `JsonNode`.

## Module layout

```
backend/
├── pom.xml                 ← parent (packaging=pom)
├── shared-kernel/          ← value types, no Spring
├── platform/               ← pipeline monitoring use case
├── usecase-hotspots/       ← accident hotspot read use case (+ geo sub-package)
└── app/                    ← assembles modules, owns Flyway migrations + tests
```

Placeholder modules declared but **not built**: `usecase-cyclist-risk`,
`usecase-complaints`, `zone-profile`.

### Per-module architecture
`domain/model` + `domain/port` ← `application` ← `adapter/in/web` + `adapter/out/postgis`
DB access via `JdbcClient` with SQL files in `src/main/resources/sql/<module>/`.

## Endpoints

### `platform` — pipeline monitoring
| Endpoint | Purpose |
|----------|---------|
| `GET /api/v1/platform/runs?job&limit=20` | Latest pipeline runs, newest first |
| `GET /api/v1/platform/freshness` | Freshness per source · published run per table · **grid block** (Week 3): live run, publishedAt, gridVersion, h3Resolution for `ref.nta` and `ref.h3_cell` |

### `usecase-hotspots` — accident hotspots
| Endpoint | Purpose |
|----------|---------|
| `GET /api/v1/hotspots/cells/{cellId}/months?from&to` | Raw monthly crash counts for one H3 cell (`Nature=OBSERVED`) |
| `GET /api/v1/hotspots/data-quality?borough` | Unlocated-crash share + month completeness flags |
| `GET /api/v1/hotspots/gistar?window&variable&borough&limit` | **(Week 3)** Ranked Gi* cells; BH FDR correction; `significant` flag; z-score ranking. `limit` capped by `citypulse.hotspots.max-page-size` → 400 |
| `GET /api/v1/hotspots/cells/{cellId}/gistar?window&variable` | **(Week 5)** Gi* stats for one cell. Unknown cell → 404; known cell outside the Gi* universe → 200 `hasData:false` (null stats); scored cell → 200 with z/p, BH `significant`, `hotspot` (z>0 ∧ significant) and family `rank` |
| `GET /api/v1/hotspots/clusters?window[&variable]` | **(Week 3)** Hotspot clusters as a GeoJSON FeatureCollection |
| `GET /api/v1/hotspots/windows` | **(Week 5)** Resolved calendar range of each time window (contract v1.2 G2). Year windows = Jan–Dec (first-of-month); `last36m` = 36 months ending at the latest `COMPLETE` month of `month_completeness` (inclusive); `last36m` null/null until completeness is published |
| `GET /api/v1/hotspots/cells/{cellId}/crashes?from&to&severity&limit` | **(v1.3)** The located crashes inside a cell as a GeoJSON FeatureCollection (points + properties), newest first; optional date/severity filters; `limit` default 500, max 2000; `total` = match count before the cap. 404 unknown cell, 400 malformed id / bad severity / bad limit, 200 empty when no match |
| `GET /api/v1/hotspots/cells/{cellId}/summary?window&variable` | **(v1.3)** Rich per-cell summary over the window: totals, severity split, victim breakdown, top 5 factors, top 3 streets, hour-of-day (24) + weekday (7) distributions, NTA/borough, and the cell's Gi* standing for window+variable. `variable` defaults to `n_fatal`. 404 unknown cell, 400 bad window/variable |

### `usecase-hotspots` → `geo` sub-package — reference geography **(Week 3)**
| Endpoint | Purpose |
|----------|---------|
| `GET /api/v1/geo/ntas?borough` | NTAs without geometry, optional borough filter |
| `GET /api/v1/geo/ntas/{ntaCode}?simplify` | NTA detail + GeoJSON boundary (simplify 0..0.01°) |
| `GET /api/v1/geo/cells?bbox\|nta` | Cells as GeoJSON FeatureCollection (exactly one of bbox/nta); GiST bbox query; capped at `citypulse.geo.max-cells` |
| `GET /api/v1/geo/cells/{cellId}` | One cell + nullable NTA/borough + gridVersion |

**Config:** `citypulse.geo.max-cells` (5000), `citypulse.geo.max-bbox-area-sq-deg`
(0.5), `citypulse.hotspots.alpha` (0.05), `citypulse.hotspots.max-page-size` (500,
**Week 5** — `/gistar?limit` cap), `citypulse.freshness.stale-threshold-days` (14).
All surfaced as `citypulse.*` keys in `application.yml`.

## Key invariants
- **Published-run filter:** every `hotspots.*` query (incl. `cell_gistar`,
  `cluster`) JOINs `ops.published_run ON table_name = '<table>' AND run_id = f.run_id`.
  Unpublished staging rows never surface. Verified by IT.
- **Reference reads are unfiltered:** `ref.nta` / `ref.h3_cell` are upserted and
  never deleted, so the `/geo/*` endpoints read them directly (no published
  filter), matching the pre-existing `cell_exists` query.
- **Business logic in Java, never SQL/Spark:** severity, ranking, trend labels
  and **p-value correction** live in the application layer. Gi* p-values are
  raw in the DB; Benjamini-Hochberg runs over the full `(window, variable)`
  family in `BenjaminiHochberg` / `GetGistarRankingUseCase`.
- **GeoJSON** is produced by `ST_AsGeoJSON` and embedded via `@JsonRawValue`.
- **Published reads are cached by run_id (Week 5):** the Gi* family, cluster and
  (v1.3) per-cell crash reads are cached (`ConcurrentMapCacheManager`:
  `gistarFamily`, `clusterList`, `cellCrashes`) keyed by the live
  `ops.published_run.run_id` for the table. A new `ops.publish()` rewrites that
  run_id, so the key changes and stale entries are never served — no explicit
  eviction. Implemented in the outbound adapters (`@Cacheable` + `@Lazy`
  self-reference so the proxy applies); borough/limit/variable filtering happens
  **after** the cached fetch, so results are unchanged.

## Real data vs. test data
- **Real (Spark `reference_geo`, loaded on `backend_dev`):** `ref.nta`
  (262 rows, 5 uppercase boroughs, MultiPolygon/4326) and `ref.h3_cell`
  (25,066 res-9 cells, lowercase 15-hex, Polygon/4326; ~29.6% have
  `nta_code`/`borough`, the rest NULL together). `ops.published_run` has rows
  for `ref.nta` and `ref.h3_cell`. → `/geo/*` and the freshness grid block run
  against real data.
- **Real (Week-4 `collisions`, loadable locally):** `hotspots.cell_month_fact`
  (482,666 rows / 6,699 cells / 128 months), `unlocated_month`,
  `month_completeness`, `street_month_fact`, from snapshot `0a73e058`. →
  `/hotspots/cells/{id}/months`, `/data-quality` and `/platform/freshness` run
  against real data; perf measured in `docs/PERF-WEEK5.md`.
- **Real Gi*/cluster output now exists (Week 5, merged from Data-Dev):** the
  `gistar` job (gistar-v1, contract v1.2) publishes `hotspots.cell_gistar`
  (151,640 rows — 20 `(window, variable)` families of ~7,570–7,621 universe
  cells) and `hotspots.cluster` (706 clusters, 11,123 cells) in one
  `ops.publish` (shared `run_id`). → `/hotspots/gistar`, `/cells/{id}/gistar`,
  `/clusters` and `/windows` run against real data locally; perf re-measured in
  `docs/PERF-WEEK5.md`. CI still uses the fixtures
  (`hotspots_gistar_sample.sql`, `hotspots_gistar_realistic.sql`); the backend
  reads `cluster_id` opaquely so no code changed when the real job landed.
- **grid_version mismatch:** the deleted Flyway grid seed wrote
  `h3-4.1.0/nyc-bbox-v1`; the Week-3 docs/data use `h3-4.1.1/nyc-bbox-v1`.
  Fixtures use `4.1.1`. See OPEN QUESTIONS.

## Flyway migrations
V1 schemas/roles · V2 ref · V3 ops · V4 hotspots · V5 staging · V6 indexes ·
V7 `ops.publish()` · V8 grants · V9 publish-revoke + `cluster.variable` ·
**V10 `crash_point`** (v1.3: `hotspots.crash_point` + `staging.crash_point`,
`idx_crash_point_cell_date (cell_id, crash_date DESC)` + `GiST(geom)`, the
`published_run` CHECK gains `hotspots.crash_point`, grants, and `ops.publish`
re-created to publish `crash_point` with whole-month replace).

> **Week-3 change:** the `origin/Data-Dev` merge introduced a **duplicate V8**
> (`V8__grid_seed_publish_grant.sql`) that broke Flyway startup
> ("Found more than one migration with version 8"). It was **removed** to
> restore a single V8. That file also seeded the bare H3 grid and did
> `REVOKE EXECUTE ON ops.publish FROM PUBLIC`; both are now absent from
> migrations. See OPEN QUESTIONS. **Never edit V1–V8**; schema changes go in a
> V9 proposal for Zakariae.

## Test infrastructure
- `BaseIntegrationTest` — shared Testcontainers (`postgis/postgis:17-3.7` +
  `postgresql-17-h3`), fixtures via `ResourceDatabasePopulator`, `cleanup.sql`
  truncation after each test.
- `BaseIntegrationTest` also clears all caches after each test (fixtures reuse
  run_ids, so a cached family must not leak between tests).
- Fixtures: `hotspots_sample.sql` (unchanged), `geo_sample.sql` (real res-9
  cells via the h3 extension incl. null-NTA harbor cells), `grid_lineage_sample.sql`
  (publishes ref via `ops.publish`), `hotspots_gistar_sample.sql` (**Week 5:**
  now follows the universe rule — a harbor cell with no `cell_gistar` row, and all
  4 variables dense over the 4-cell `last36m` universe; `2024/n_fatal` kept as a
  single-row window probe + unpublished sentinel), `hotspots_gistar_republish.sql`
  (**Week 5:** second publish with a new run_id for the cache-invalidation IT).
- **All green (`mvn verify`, Docker required for Testcontainers).** Week 5 added
  19 tests:
  - IT: `HotspotsAnalyticsIT` +5 (4 per-cell Gi* + 1 cache-invalidation),
    `GeoEndpointIT` +1 (bbox-area 400), new `GistarPageSizeCapIT` (2).
  - Unit: `BenjaminiHochbergTest` +3 (m=1, ties), `GetGistarRankingUseCaseTest`
    +1 (page-size cap), new `GetCellGistarUseCaseTest` (7).

## OPEN QUESTIONS for Zakariae

1. **grid_version authority.** Seed SQL said `h3-4.1.0/nyc-bbox-v1`; docs/data
   say `h3-4.1.1/nyc-bbox-v1`. Which is authoritative for the freshness grid
   block and fixtures? (Currently assuming `4.1.1`, set by the `reference_geo`
   upsert.)
2. **Deleted V8 grid seed.** Resolving the duplicate-V8 collision removed the
   Flyway grid seed and the `REVOKE EXECUTE ON ops.publish FROM PUBLIC`. Should
   the grid seed return as a clean **V9**, or does Spark's `reference_geo` job
   now own grid creation end-to-end? The publish REVOKE should probably come
   back regardless (security).
3. **Gi* windows & variables actually produced.** `TimeWindow` =
   {last36m, 2023, 2024, 2025, 2026} and `Variable` =
   {n_fatal, n_injury, n_no_injury, n_cyclist_hurt} from the CHECK lists. Which
   combinations will the `gistar` job actually populate?
4. **BH correction family.** Backend applies Benjamini-Hochberg at
   α=`citypulse.hotspots.alpha` (0.05) over the `(time_window, variable)` family.
   Confirm this is the intended test family and α.
5. **Severity weights.** Not defined in the contract and **not applied** — the
   Gi* endpoint ranks by raw z-score per spec. If a weighted severity score is
   wanted, define the weights (per outcome variable) and we'll add them as
   `@ConfigurationProperties`.
6. **`cluster` has no `variable`.** The `/hotspots/clusters` endpoint accepts a
   `variable` param (validated) but cannot filter by it — `hotspots.cluster`
   has only `(cluster_id, time_window)`. Should clusters become per-variable, or
   should the param be dropped?
7. **`cluster_id` format.** Still open from the contract (UUID vs deterministic
   hash vs sequential). Fixtures use `<window>-NNN` placeholders. Zakariae's
   Week-5 plan is `sha256('<window>|<variable>|<sorted cell_ids>')[:16]`; the
   backend stores/returns `cluster_id` opaquely, so no code change is needed when
   that lands.

## DECISIONS TAKEN (Week 5)

Chosen without blocking when the brief left a choice; recorded here per the
working agreement.

1. **Per-cell "no data" is `200` + `hasData:false` + null stats, not `404`.** A
   cell present in `ref.h3_cell` is a real resource; being outside the Gi*
   universe (cells with an NTA or ≥1 crash) for a given window/variable is a
   *successful empty answer*, not a missing resource. `404` is reserved for an
   **unknown** cell id; a malformed id is `400` (existing `InvalidCellIdException`).
   Documented in the endpoint's OpenAPI `@Operation`. This keeps the three states
   unambiguous for the frontend.
2. **`significant` vs `hotspot` are distinct fields.** `significant` remains the
   Benjamini-Hochberg (two-sided) decision — identical to the `/gistar` list, so
   the meaning never shifts between endpoints. The team's hotspot rule (z>0 ∧
   BH-significant) is exposed as a **separate** `hotspot` boolean, rather than
   silently redefining `significant`.
3. **BH lives in exactly one place.** `BenjaminiHochberg.significant(double[],
   double)` is the sole implementation; both `GetGistarRankingUseCase` and
   `GetCellGistarUseCase` call it, and the per-cell `rank` reuses the same
   comparator (z desc, cellId asc) as the ranked list. Unit tests pin the
   algorithm with hand-computed expectations including ties and m=1.
4. **Caching is per published run_id, in-process, in the outbound adapters.**
   Keying on `ops.published_run.run_id` means a republish invalidates implicitly
   (new key) with no eviction logic. Placed in the adapters (an infrastructure
   concern) via `@Cacheable` + `@Lazy` self-reference so the Spring proxy
   applies; `ConcurrentMapCacheManager` avoids a new dependency. Use cases and
   their unit tests were untouched except the page-size cap. An IT
   (`gistar_republish_invalidatesCache`) proves invalidation end-to-end.
5. **Limits return `400` via the existing `ProblemDetail` model.** New
   `citypulse.hotspots.max-page-size` (500) caps `/gistar?limit`; the bbox-area
   cap (`citypulse.geo.max-bbox-area-sq-deg`, 0.5) was already enforced in
   `Bbox.parse` and now has an end-to-end IT.
6. **Fixture `2024/n_fatal` intentionally breaks the universe rule** (1 of 4
   cells) to keep `totalTests=1` for the window-isolation test; `last36m` is the
   universe-complete window (all 4 variables × 4 cells). Called out in the
   fixture header so it is not mistaken for a bug.
7. **No schema change / no migration.** V9 already gave `hotspots.cluster` its
   `variable` dimension; Week-5 work needed no DDL.

## DECISIONS TAKEN (Week 5 — real data & docs)

Branch `feature/backend-week5-realdata-docs`.

1. **Ran the real Week-4 pipeline locally; perf is well under budget.** Loaded
   real data via `make reference-geo` + `clean` + `collisions` (snapshot
   `0a73e058`, 482,666 `cell_month_fact` rows / 6,699 cells / 128 months). Every
   cell-month/hotspots endpoint benchmarks at p50 3–7 ms, worst p95 31 ms;
   `EXPLAIN ANALYZE` shows all queries index-served and sub-millisecond. **No
   index needed, no V10 proposed.** Full write-up in `docs/PERF-WEEK5.md`
   (bench script `docs/perf/bench-week5.sh`). The one un-measured path is
   Gi*/cluster (Spark jobs absent) — flagged to re-measure once dense.
2. **Jobs run as the DB superuser locally.** `.env` had no `PGUSER/PGPASSWORD/
   PGDATABASE`; rather than mint a new login role, the data-platform jobs point
   at the existing superuser (has all writer privileges, can `EXECUTE
   ops.publish`). `.env` is gitignored so no secret is committed. Real
   environments should point `PGUSER` at the `citypulse_writer` login
   (`make db-roles`); noted inline in `.env`.
3. **Realistic Gi* fixture is generated, not hand-written.**
   `infra/postgres/dev-seed/gen_gistar_fixture.py` emits
   `hotspots_gistar_realistic.sql`: 5 windows × 4 variables dense over a 15-cell
   universe (14 NTA cells + 1 non-NTA cell in the universe via a crash; +1
   excluded cell for the `hasData:false` path), **real res-9 cell ids**, true
   two-sided normal p-values, and clusters that are the **connected components
   of the BH hotspots** with `cluster_id = sha256('<w>|<v>|<sorted ids>')[:16]`.
   The generator *asserts* BH reproduces the intended hotspots, so the fixture is
   correct by construction. Exercised by `HotspotsGistarRealisticIT` (13 tests;
   the cluster-id assertion recomputes the sha256 in Java).
4. **Dev seed reuses the collisions snapshot.** `seed_gistar_dev.sh` publishes
   the same fixture to the dev DB (idempotent) so the frontend has Gi*/cluster
   data, then repoints the seed run at the live collisions snapshot (as a real
   derived `gistar` run would) so `/platform/freshness` keeps the true
   collisions `data_as_of` instead of the fixture placeholder. See
   `infra/postgres/dev-seed/README.md`.
5. **OpenAPI completed with real, fixture-derived examples.** `/clusters`,
   per-cell Gi*, Gi* ranking, cell-month, data-quality and `/platform/freshness`
   now document every status (200 with example, 400, 404, and the per-cell
   `hasData:false` example), all query params, and the `max-page-size` cap.
   Examples use real cell ids and the dev-seed run/provenance so they match what
   the API actually returns.
6. **`graphify-out/` is ignored and untracked.** Code-graph tooling output
   (100 files under `graphify-out/` and `data-platform/graphify-out/`), not
   source.

### Disagreements with the contract / notes
- None blocking. The only nuance: the brief offered "200 vs 404" for a universe-
  excluded cell; we chose 200 (decision 1). If the contract later mandates 404,
  it is a one-line change in `GetCellGistarUseCase` + the OpenAPI text.

## DECISIONS TAKEN (Week 5 — Gi* end-to-end & contract v1.2 audit)

Branch `feature/backend-week5-gistar-e2e`. Real gistar-v1 data is now in the
local DB (see "Real data vs. test data"). `mvn verify` green (app module: 76
tests; +4 `GetWindowsUseCaseTest`, +2 `HotspotsEndpointIT`, +2
`HotspotsGistarRealisticIT`).

1. **BH hotspots == cluster cells is proven end-to-end on real data, not just
   by construction.** For all 20 `(time_window, variable)` families, an
   independent BH-in-SQL re-derivation (matching `BenjaminiHochberg`) of the
   hotspot set (z>0 ∧ BH-significant, α=0.05) equals the cells spatially inside
   `hotspots.cluster.geom` (`ST_Contains(cluster, ST_PointOnSurface(cell))`):
   **0 mismatches**, and `sum(cluster.n_cells)` = 11,123 = the cells inside the
   geometry. Committed as `docs/verify/verify-gistar-clusters.sql` (hard
   verdict: RAISEs on any mismatch). Chosen over reconstructing `cluster_id`
   because the spatial check trusts only the published geometry the API serves,
   not the cluster-build code or the id hash.
2. **CI regression guard is a cross-endpoint count invariant.** For every
   fixture family, the backend `/gistar` hotspot count (its own BH over the
   dense family) must equal `sum(cluster.n_cells)`
   (`HotspotsGistarRealisticIT.everyFamily_…`). Clusters of one family never
   share a cell (G5), so count equality suffices for CI; exact membership
   identity stays pinned by the existing `cluster_id = sha256(...)` tests and
   proven exhaustively on real data by the SQL script.
3. **Contract gap found and fixed: window→date resolution (G2).** The contract
   requires the backend to label maps with the same window dates the job used,
   but nothing resolved a window code to a range (`TimeWindow` only claimed to
   in a javadoc). Added `GET /api/v1/hotspots/windows`. **Chosen a dedicated
   endpoint** over embedding `from`/`to` in `/gistar` + `/cells/{id}/gistar` +
   `/clusters`: one cacheable source of truth, lower blast radius (no reshaping
   of three existing response contracts). Year windows resolve in-JVM;
   `last36m` anchors on the latest `COMPLETE` month of the published
   `month_completeness` (new `latest_complete_month.sql`), so a partly loaded
   `INCOMPLETE_MONTH` never becomes its upper bound. Unresolved (null/null) when
   no completeness is published.
4. **Contract checks that passed unchanged:** (a) *raw two-sided p* — the API
   returns `cell_gistar.p_value` verbatim; only `significant` carries the BH
   decision. Pinned by `gistar_pValueIsRawAndTwoSided` (equal |z| of opposite
   sign share a p; rank-1 cell keeps the exact stored value). (b) *universe = no
   data, not error* — a known cell outside the window's universe is 200 +
   `hasData:false`, an empty family/clusters window is 200 empty; already
   covered, re-confirmed on real data.
5. **No V10.** Re-measured Gi*/ranking/per-cell/cluster on real data: worst p95
   24.6 ms, worst cold query 33.5 ms (dense 7,621-cell family, index-served by
   V6 `idx_cell_gistar_window_var`). Nothing near the 300 ms budget, so no index
   and no migration proposed. See `docs/PERF-WEEK5.md`.

## DECISIONS TAKEN (Cell crash details — v1.3)

Branch `feature/cell-crash-details`. Adds `hotspots.crash_point` (V10) and two
read endpoints. `mvn verify` green locally (app module ITs: `HotspotsCrashesIT`
+14; all pre-existing ITs still green — GeoEndpointIT 18, HotspotsAnalyticsIT 18,
HotspotsGistarRealisticIT 15, etc.).

1. **crash_point is published in the SAME `ops.publish` as the facts, by the
   `collisions` job.** One run, one atomic swap: a cell's points and its monthly
   counts share a `run_id` and can never disagree. The invariant
   `count(crash_point) per (cell, month) = n_fatal + n_injury + n_no_injury` is
   held by construction and tested in the Spark suite. Rejected a separate
   `crash_point` job (second run_id could drift).
2. **One per-cell fetch, cached by run_id, filtered in Java.**
   `find_crashes.sql` returns the cell's whole published history (newest first,
   index `idx_crash_point_cell_date`); the `cellCrashes` cache is keyed by the
   live run_id so a republish invalidates implicitly. The `/crashes` date/
   severity/limit filtering and the `/summary` aggregation (severity split,
   victims, top factors/streets, 24h/7d, Gi* standing) run in the application
   layer — business logic stays out of SQL, per the standing invariant. Rejected
   per-filter SQL + COUNT round-trips (more DB load, no caching reuse).
3. **Three-state semantics mirror the existing cells endpoints.** 404 for an
   unknown cell id, 400 for a malformed id / bad severity / bad window-variable /
   limit outside 1..2000, and 200 with zero data for a valid cell with no match
   (not an error). `limit` cap via new config `citypulse.hotspots.crashes.
   {default-limit:500, max-limit:2000}`.
4. **Summary reuses `GetCellGistarUseCase`** for the Gi* standing, so the panel
   and the map share one Benjamini-Hochberg correction and one `gistarFamily`
   cache entry — the Gi* block can never disagree with `/gistar`.
5. **Perf: real-data p95 pending the v1.3 publish.** The query is a single-cell
   index scan over a few-thousand-row-max list; expected well under the 300 ms
   budget (like `/cells/{id}/months`, p95 31 ms). Documented in
   `docs/PERF-WEEK5.md` with the measurement plan; ITs already exercise the paths
   sub-ms on fixtures.
