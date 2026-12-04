# WIP — Week 5 (gistar-ready backend)

_Branch `feature/backend-week5-gistar-ready` (off `backend_dev`). Snapshot taken mid-task; NOT yet verified with a full `mvn verify`._

## Status summary

| Task | State |
|------|-------|
| 1. Per-cell Gi* "no data" endpoint | Code + tests written, **not yet run** |
| 2. BH parity unit test (ties, m=1) | Written, **not yet run** |
| 3. Universe-rule fixture | Done (fixture rewritten) |
| 4. Caching keyed by published run_id + page-size/bbox limits | Code + tests written, **not yet run** |
| 5. CI workflow | Done (`.github/workflows/backend.yml`) |
| 6. Finalize (full verify, DECISIONS in BACKEND_STATE.md, PR) | **Not started** |

Nothing has been through a green build yet. The only compile/test attempt was a
scoped unit-test run that failed **only** on argument plumbing (see "In progress"),
not on product code.

## Task in progress — #6 verify

**What happened:** tried to run the three changed unit tests scoped to one module:

```
cd backend/app
.\mvnw.cmd -q -f ..\pom.xml -pl usecase-hotspots -am -Dtest='BenjaminiHochbergTest,GetCellGistarUseCaseTest,GetGistarRankingUseCaseTest' test
```

It failed because `-am` also builds `shared-kernel`, which has none of those test
classes, and Surefire errors out with "No tests matching pattern". This is a
harness issue, not a code failure. Fix: add
`-Dsurefire.failIfNoSpecifiedTests=false`.

**What's left for task 6:**
1. Run the unit tests (command below) and fix any failures.
2. Run the full `mvn verify` from `backend/app` with `-f ../pom.xml` (needs Docker
   for Testcontainers). Expect new tests to pass; watch especially:
   - `HotspotsAnalyticsIT.gistar_republish_invalidatesCache` (relies on the new
     `hotspots_gistar_republish.sql` and the run-id cache key).
   - The `@Lazy` self-injection in `GistarQueryAdapter` / `ClusterQueryAdapter`
     actually routing `@Cacheable` through the proxy — if caching silently no-ops,
     the invalidation test still passes (fresh query each time); if the proxy
     cycle fails at startup, every IT fails. Verify context starts.
   - `GistarPageSizeCapIT` and `GeoEndpointIT.getCells_bboxAreaTooLarge_returns400`.
3. Record a **DECISIONS TAKEN** section in `backend/BACKEND_STATE.md` (content
   drafted below — not yet written to that file).
4. Update the test counts / endpoint table in `BACKEND_STATE.md`.
5. Commit, push, open PR into `backend_dev` (do **not** merge).

## Exact next command

```powershell
cd backend\app
.\mvnw.cmd -q -f ..\pom.xml -pl usecase-hotspots -am -Dtest='BenjaminiHochbergTest,GetCellGistarUseCaseTest,GetGistarRankingUseCaseTest' -Dsurefire.failIfNoSpecifiedTests=false test
```

Then the full gate:

```powershell
cd backend\app
.\mvnw.cmd -B -f ..\pom.xml verify
```

## Files touched

### Production (main)
- `usecase-hotspots/.../domain/port/GistarQueryPort.java` — added `boolean cellExists(String)`.
- `usecase-hotspots/.../adapter/out/postgis/GistarQueryAdapter.java` — rewritten:
  implements `cellExists`; caches the published family under the live run_id via
  `@Cacheable("gistarFamily")` + `@Lazy` self-reference; short-circuits to empty
  when nothing is published.
- `usecase-hotspots/.../adapter/out/postgis/ClusterQueryAdapter.java` — rewritten:
  same run-id cache (`@Cacheable("clusterList")`, key includes variable or `*`).
- `usecase-hotspots/.../application/GetGistarRankingUseCase.java` — added
  `citypulse.hotspots.max-page-size` (default 500); `limit > max` → 400.
- `usecase-hotspots/.../application/GetCellGistarUseCase.java` — **new** per-cell
  use case (BH reuse, rank over full family, hotspot = z>0 && significant).
- `usecase-hotspots/.../application/CellGistarResult.java` — **new** result record
  with `hasData` + nullable boxed stats.
- `usecase-hotspots/.../adapter/in/web/CellGistarResponse.java` — **new** response.
- `usecase-hotspots/.../adapter/in/web/HotspotsController.java` — added
  `GET /api/v1/hotspots/cells/{cellId}/gistar` with OpenAPI docs; wired
  `GetCellGistarUseCase`.
- `usecase-hotspots/.../resources/sql/hotspots/published_run_id.sql` — **new**
  cache-key lookup.
- `app/.../CacheConfig.java` — **new** `@EnableCaching` + `ConcurrentMapCacheManager("gistarFamily","clusterList")`.
- `app/src/main/resources/application.yml` — added `citypulse.hotspots.alpha`,
  `citypulse.hotspots.max-page-size`, `citypulse.geo.*` keys.

### Tests
- `usecase-hotspots/.../test/.../BenjaminiHochbergTest.java` — +3 tests (m=1,
  ties partial, ties step-up).
- `usecase-hotspots/.../test/.../GetGistarRankingUseCaseTest.java` — constructor
  updated to `(port, 0.05, 500)`; +`limitAboveMaxPageSize_rejected`.
- `usecase-hotspots/.../test/.../GetCellGistarUseCaseTest.java` — **new** (7 tests).
- `app/.../test/.../HotspotsAnalyticsIT.java` — +4 per-cell cases, +1 cache
  invalidation case.
- `app/.../test/.../GistarPageSizeCapIT.java` — **new** (2 tests, capped prop).
- `app/.../test/.../GeoEndpointIT.java` — +`getCells_bboxAreaTooLarge_returns400`.
- `app/.../test/.../BaseIntegrationTest.java` — autowire `CacheManager`, clear all
  caches in `@AfterEach` (fixtures reuse run_ids across tests).

### Fixtures
- `app/.../test/resources/fixtures/hotspots_gistar_sample.sql` — rewritten to the
  universe rule: added a harbor cell (`892a1072800ffff`, no NTA/crash, no gistar
  row) and all 4 variables for `last36m` (dense over the 4-cell universe);
  `2024/n_fatal` kept as a single-row window probe.
- `app/.../test/resources/fixtures/hotspots_gistar_republish.sql` — **new**
  second publish (run `a6a6…`, z=9.9) for the cache-invalidation test.

### CI
- `.github/workflows/backend.yml` — **new**: `mvn -B verify` on push/PR for
  `backend/**`, JDK 21 (Temurin), Docker-backed Testcontainers, wrapper invoked
  from `backend/app` with `-f ../pom.xml`.

## Decisions taken (to be copied into BACKEND_STATE.md on finalize)

1. **Per-cell "no data" = 200 + `hasData:false` + null stats, not 404.** The cell
   is a real resource in `ref.h3_cell`; being outside the Gi* universe (cells with
   an NTA or ≥1 crash) is a successful empty answer. 404 is reserved for an
   **unknown** cell id; a malformed id is 400. Documented in the endpoint's
   OpenAPI `@Operation`.
2. **`hotspot` vs `significant`.** `significant` stays the Benjamini-Hochberg
   (two-sided) decision — unchanged from the `/gistar` list. The team's hotspot
   definition (z>0 AND BH-significant) is exposed as a **separate** `hotspot`
   boolean on the per-cell response, not by redefining `significant`.
3. **BH stays in one place.** `BenjaminiHochberg.significant(...)` is the single
   implementation; both `GetGistarRankingUseCase` and the new
   `GetCellGistarUseCase` call it. Per-cell rank uses the same comparator (z desc,
   cellId asc) as the ranked list.
4. **Cache = per published run_id, in-process.** Family/cluster reads are cached
   under the live `ops.published_run.run_id`; a republish rewrites that run_id so
   stale entries are never served (no explicit eviction). Implemented in the
   outbound adapters (infrastructure concern) via `@Lazy` self-injection so the
   `@Cacheable` proxy is honoured. `ConcurrentMapCacheManager` (no external cache
   dependency). Borough/limit/variable filtering happens **after** the cached
   fetch, so behaviour is unchanged.
5. **Limits → 400 via the existing error model.** New
   `citypulse.hotspots.max-page-size` (500) caps `/gistar?limit`; bbox-area cap
   (`citypulse.geo.max-bbox-area-sq-deg`, 0.5) was already enforced in `Bbox.parse`
   and now has an IT.
6. **Fixture `2024/n_fatal` deliberately violates the universe rule** (1 of 4
   cells) to keep `gistar_windowFilter_isolatesFamily` asserting `totalTests=1`.
   `last36m` is the universe-complete window (all 4 variables, all 4 cells).
7. **No schema change / no migration.** V9 already gave `hotspots.cluster` its
   `variable` dimension; nothing new was needed.

## Not started
- Task 6 finalize steps 2–5 above (full verify, BACKEND_STATE.md DECISIONS +
  counts, PR into `backend_dev`).

## Open risk to check on resume
- Spring `@Lazy` self-injection in a package-private `@Repository` proxied by
  CGLIB: confirm the context starts and `@Cacheable` is actually applied (add a
  temporary assertion or log if unsure). If problematic, fall back to a dedicated
  cache `@Component` bean that the adapter delegates to.
