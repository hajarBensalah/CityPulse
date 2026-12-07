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

## 4. ~~No `/hotspots/windows` endpoint~~ — RESOLVED (contract v1.2 G2)

The backend now exposes `GET /api/v1/hotspots/windows`, returning
`{ windows: [{ code, from, to }] }` with first-of-month dates (`last36m` is the
36 months ending at the latest `COMPLETE` month; `from`/`to` are null until a
completeness run is published). The frontend consumes it via `WindowCatalog`
(`src/domain/windows.ts`): the **date ranges now come from the backend** and are
shown in the UI, so the rolling-`last36m` guesswork is gone.

- **Remaining nit:** the endpoint returns no human **label**, so the French
  labels still live client-side (keyed by `code`). A `label` field would remove
  the last client-side piece, but it is minor and arguably a localisation
  concern the frontend should own anyway.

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

## 7. Ranking rows and map tooltip need a place name + crash count per cell

The UI names each zone "quartier · rue principale" and shows its crash / death
counts in the ranking and the hover tooltip. `/hotspots/gistar` and
`/gistar/layer` carry neither `ntaName`, `topStreets` nor `totalCrashes`; only
`/cells/{id}/summary` does.

- **Workaround:** `src/api/summaryCache.ts` loads the summary lazily for the 20
  visible ranking rows and for the hovered cell (debounced 200 ms), memoised
  per (cell, window, variable). Up to 20 summary calls per ranking page.
- **Would help:** `ntaName`, `topStreet` and `totalCrashes` on `/hotspots/gistar`
  rows (contract change, so not done in the display-only refactor).
