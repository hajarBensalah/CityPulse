# CityPulse Backend — Current State

_Snapshot: 2026-12-03 · branch `feature/backend-week3-geo-analytics` (off `backend_dev`)_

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
| `GET /api/v1/hotspots/gistar?window&variable&borough&limit` | **(Week 3)** Ranked Gi* cells; BH FDR correction; `significant` flag; z-score ranking |
| `GET /api/v1/hotspots/clusters?window[&variable]` | **(Week 3)** Hotspot clusters as a GeoJSON FeatureCollection |

### `usecase-hotspots` → `geo` sub-package — reference geography **(Week 3)**
| Endpoint | Purpose |
|----------|---------|
| `GET /api/v1/geo/ntas?borough` | NTAs without geometry, optional borough filter |
| `GET /api/v1/geo/ntas/{ntaCode}?simplify` | NTA detail + GeoJSON boundary (simplify 0..0.01°) |
| `GET /api/v1/geo/cells?bbox\|nta` | Cells as GeoJSON FeatureCollection (exactly one of bbox/nta); GiST bbox query; capped at `citypulse.geo.max-cells` |
| `GET /api/v1/geo/cells/{cellId}` | One cell + nullable NTA/borough + gridVersion |

**Config:** `citypulse.geo.max-cells` (5000), `citypulse.geo.max-bbox-area-sq-deg`
(0.5), `citypulse.hotspots.alpha` (0.05), `citypulse.freshness.stale-threshold-days` (14).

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

## Real data vs. test data
- **Real (Spark `reference_geo`, loaded on `backend_dev`):** `ref.nta`
  (262 rows, 5 uppercase boroughs, MultiPolygon/4326) and `ref.h3_cell`
  (25,066 res-9 cells, lowercase 15-hex, Polygon/4326; ~29.6% have
  `nta_code`/`borough`, the rest NULL together). `ops.published_run` has rows
  for `ref.nta` and `ref.h3_cell`. → `/geo/*` and the freshness grid block run
  against real data.
- **Test data only:** `hotspots.cell_gistar` and `hotspots.cluster` — Spark's
  `gistar`/`cluster` jobs do not exist yet. The `/hotspots/gistar` and
  `/hotspots/clusters` endpoints are exercised **only by fixtures**
  (`hotspots_gistar_sample.sql`); they will serve real data once those jobs run.
- **grid_version mismatch:** the deleted Flyway grid seed wrote
  `h3-4.1.0/nyc-bbox-v1`; the Week-3 docs/data use `h3-4.1.1/nyc-bbox-v1`.
  Fixtures use `4.1.1`. See OPEN QUESTIONS.

## Flyway migrations
V1 schemas/roles · V2 ref · V3 ops · V4 hotspots · V5 staging · V6 indexes ·
V7 `ops.publish()` · V8 grants.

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
- Fixtures: `hotspots_sample.sql` (unchanged), `geo_sample.sql` (real res-9
  cells via the h3 extension incl. null-NTA harbor cells), `grid_lineage_sample.sql`
  (publishes ref via `ops.publish`), `hotspots_gistar_sample.sql`
  (gi*/cluster + unpublished sentinel).
- **112 tests**, all green (`mvn verify`). Baseline was 45; +67 added, none
  removed or modified except additive fixture loading.
  - IT: `GeoEndpointIT` (17), `HotspotsAnalyticsIT` (10), `GeoCellCapIT` (1),
    `HotspotsEndpointIT` (7), `PlatformEndpointIT` (9), `DatabaseMigrationTest` (7).
  - Unit/arch: `BboxTest` (7), `GetCellsUseCaseTest` (5),
    `GetGistarRankingUseCaseTest` (8), `BenjaminiHochbergTest` (4),
    `BoroughTest` (5), `VariableTest` (4), `CellIdTest` (8), `MonthTest` (5),
    `GeoArchTest` (4), `HotspotsArchTest` (4), `PlatformArchTest` (4),
    `CrossModuleArchTest` (3).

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
   hash vs sequential). Fixtures use `<window>-NNN` placeholders.
