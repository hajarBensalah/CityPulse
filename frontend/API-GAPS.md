# API gaps & frictions (frontend view)

Things that blocked or complicated the frontend and were worked around without
touching the backend. For the backend team to consider. None is blocking for
v1; each lists the current workaround.

## 1. No bulk "cells with geometry + Gi* score" endpoint

`/hotspots/gistar` returns `cellId` + stats but **no geometry**, and is capped
at `limit ≤ 500`. `/geo/cells` returns geometry but is bbox/NTA-scoped and
area-capped (`max-bbox-area-sq-deg = 0.5`), so it can't return a city-wide
choropleth either.

- **Workaround:** reconstruct H3 cell polygons client-side from the ids with
  `h3-js` (res-9 is deterministic). We therefore colour **the top ≤500 ranked
  cells**, not the full dense grid.
- **Would help:** either vector tiles for the grid, or a `/hotspots/gistar`
  variant that can embed geometry / return more than 500 cells for map use
  (e.g. a GeoJSON content type, or a bbox filter so paging is spatial).

## 2. No vector tiles

The backend exposes GeoJSON only. For res-9 over a whole city this is fine via
`h3-js`, but PostGIS `ST_AsMVT` tiles would scale better and remove the 500 cap
for the map. Not needed for v1.

## 3. `provenance` has no `method_version`

The per-endpoint `provenance` block is `{ runId, publishedAt, dataAsOf }`.
`method_version` (required by the provenance panel in the brief) lives only on
`ops.pipeline_run`, exposed by `/platform/runs`.

- **Workaround:** fetch `/platform/runs?limit=50` once and map `runId →
methodVersion`.
- **Would help:** add `methodVersion` to the `Provenance` record so one call
  per view suffices.

## 4. No `/hotspots/windows` endpoint

A DB note referenced `GET /api/v1/hotspots/windows` for "window labels and date
ranges", but no such endpoint exists in `HotspotsController`. The window set is
the closed enum `{last36m, 2023, 2024, 2025, 2026}`.

- **Workaround:** window labels (French) and the date ranges used to bound the
  monthly-counts chart are defined client-side in `src/domain/windows.ts`, from
  the contract. The `last36m` range is computed as a rolling 36 months and may
  not match the backend's exact definition.
- **Would help:** a small `/windows` endpoint returning `{code, label?, from,
to}` so the ranges have a single source of truth.

## 5. `nature` is only on cell-months

Only `/hotspots/cells/{id}/months` returns a `nature` field (`OBSERVED`). Gi*
and clusters have none.

- **Workaround:** the UI labels Gi*/clusters `CALCULÉ` and observed counts
  `OBSERVÉ` by convention.
- **Would help:** a `nature` field on the Gi* / cluster responses for
  consistency.

## 6. Cluster features carry no `dataAsOf`

`ClusterProperties` has `runId` + `publishedAt` but no `dataAsOf`, so a
cluster's data-age badge can't be computed from the feature alone.

- **Workaround:** cluster panel shows size/window/variable; the global
  freshness bar carries the age.
