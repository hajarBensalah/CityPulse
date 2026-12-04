# Frontend decisions (Use Case 1 — collision hotspots)

Choices made autonomously per the working agreement. Branch
`feature/frontend-hotspots-map` off `backend_dev`. Dated 2026-12-04.

## Stack & tooling

1. **Vite + vanilla TypeScript (strict), no UI framework.** The brief said no
   React-heavy framework is needed and the UI is a map + a few panels. A tiny
   observable store (`SelectionStore`) and plain DOM helpers (`ui/dom.ts`) are
   enough; this keeps the bundle small (app code) and the surface easy to test.
2. **TypeScript `strict` + extra safety flags** (`noUncheckedIndexedAccess`,
   `exactOptionalPropertyTypes`, `noUnusedLocals`). ESLint
   `recommendedTypeChecked` plus Prettier, enforced by `npm run lint`.
3. **Hand-written typed API client, not generated.** The running backend's
   springdoc document was not reachable at build time (the app was down and
   `:8080` is an unrelated EDB page; the app is on `:8083`). The read surface is
   small and stable, so `src/api/types.ts` mirrors the controller DTOs and the
   OpenAPI `@ApiResponse` examples exactly, with the source of truth cited in
   the file header. If the OpenAPI is later wired into CI, this can be swapped
   for a generated client behind the same `ApiClient` interface.

## Map & rendering

4. **Open basemap: OpenStreetMap raster tiles**, no API key. MapLibre GL JS.
5. **The Gi-star hotspot layer is built client-side with `h3-js`.** The
   `/hotspots/gistar` endpoint returns only `cellId` + stats (no geometry) and
   is capped at 500 cells. The ids are standard H3 res-9 indexes, so we
   reconstruct each cell boundary with `cellToBoundary` instead of making 500
   per-cell `/geo/cells/{id}` calls or trying to bulk-load geometry (the
   `/geo/cells?bbox` path is area-capped and can't cover the whole city). This
   is exact (H3 is deterministic) and removes a network dependency. See
   `API-GAPS.md` for the consequence (we colour the ranked cells, not the full
   dense grid).
6. **Clusters are drawn as dashed outlines** over the coloured cells (the
   `/hotspots/clusters` GeoJSON is used as-is), so cell colours stay visible.
7. **`flyTo` uses the H3 centroid** (`cellToLatLng`) — again no geo call.

## Data semantics

8. **Hotspot = `significant` AND `zScore > 0`.** This matches the backend's
   own `hotspot` field on the per-cell endpoint (z>0 ∧ BH-significant) and is
   kept distinct from `significant` (which can be a significant _cold_ spot).
   Encoded once in `isHotspot()` and reused by the map, ranking and panel.
9. **Nature label by data type.** The backend only returns `nature` on
   cell-months (`OBSERVED`). Gi* / clusters are derived statistics, so the UI
   labels them `CALCULÉ` and observed counts `OBSERVÉ`. See `API-GAPS.md`.
10. **`method_version` is joined from `/platform/runs` by `run_id`**, because
    the per-endpoint `provenance` block does not carry it. Fetched once and
    cached.
11. **Data-age badge thresholds mirror the backend**: OK < 14 days, WARN
    14–30, STALE > 30 (the backend's `stale-threshold-days` is 14).
12. **Window date ranges come from the backend `/hotspots/windows`** endpoint
    (contract v1.2 G2), loaded once into a `WindowCatalog`. The ranges are shown
    in the UI (control caption + side-panel subtitle) and bound the monthly
    chart, so the Gi\* dates match the backend exactly — no client-side
    computation. Only the French **labels** stay client-side (the endpoint
    returns none); keyed by the closed `code` set. See `API-GAPS.md` §4.

## UX

13. **Ranking is client-side paginated** (20/page) over the same ≤500-cell
    `/gistar` response the map uses — one request feeds both, and the backend
    page-size cap is never exceeded. A "points chauds seulement" toggle filters
    to hotspots.
14. **Errors normalised into `ApiError` kinds** (`bad-request` / `not-found` /
    `server` / `network`) → French messages + a toast; empty results and the
    per-cell `hasData:false` case render as explicit "hors univers d’analyse"
    states, not errors.
15. **Same-origin via the Vite dev proxy** (`/api` → `:8083`), so no CORS
    change is needed on the backend (which we must not touch).

## Full-family map layer (Week 5 — branch `feature/map-full-gistar`)

18. **The choropleth is sourced from `/hotspots/gistar/layer`, not `/gistar`.**
    `/gistar` caps at 500 cells (it ranks), but a family has ~7,600, so the map
    only ever showed the top 500. The new backend endpoint returns the whole
    family, compact (`{cellId, z, p, significant, hotspot}`, no geometry). The
    map now loads that; `/gistar` is kept **only** to feed the ranking list
    (ranked + capped), so the sidebar and the map answer different questions
    from the two endpoints. Both share the backend's `run_id` cache, so it is
    two cheap reads per selection. Supersedes decision 5's "we colour the ranked
    cells" caveat — we now colour the full family. H3 boundaries are still
    rebuilt client-side with `h3-js` (decision 5 otherwise stands).
19. **`hotspot` comes from the backend, not recomputed.** The layer carries the
    backend's own `hotspot` flag (z>0 ∧ BH-significant); `toFeature` copies it
    through. `isHotspot()` stays only for the ranking list, which reads the
    `/gistar` shape (`zScore`). Same rule, single source of truth per endpoint.
20. **One GeoJSON source + feature-state for hover/selection, keyed by
    `cellId` via `promoteId`.** At ~7,600 cells we never diff features or swap
    layers to show hover/selection: `setFeatureState` toggles `hover`/`selected`
    and the paint expressions react. `promoteId: 'cellId'` means the selection
    survives a window/variable data swap (re-applied in `setHotspots` if the
    cell is still in the new family; a stale selection is dropped).
21. **Colour: the existing diverging z ramp, centred on ~0** (cool z<0 → warm
    z>0, decision 5's `Z_COLOR_STOPS`). Emphasis is by **opacity + outline**, not
    hue: non-hotspot cells are faded (`fill-opacity` 0.3), hotspot cells are
    opaque (0.8) with a bold dark outline; the hovered/selected cell is brought
    fully forward with a sky-blue highlight line. A bottom-left **legend**
    (`ui/legend.ts`, built from `Z_COLOR_STOPS`) explains the ramp and the
    hotspot / faded / cluster encodings.
22. **Hover tooltips** (MapLibre `Popup`, no close button): cells show z, p and
    hotspot yes/no; clusters show cell count and variable. Clusters stay a dashed
    outline drawn above the cells (decision 6), now also hover-highlightable.
23. **Loading state without flicker.** A pill spinner (`#map-loading`) shows
    while a selection loads; the previous layer stays on the map (dimmed via
    `#app.busy`) and is replaced in a single `setData` once all three reads
    resolve, so switching window/variable never blanks the map. The existing
    `loadToken` guard already drops stale responses.
24. **Relies on backend gzip.** The full-family body is ~836 kB uncompressed;
    the backend now gzips it (~26 kB). No client change needed (the browser
    sends `Accept-Encoding` automatically); the dev proxy passes it through.

## Not done / deferred

16. **No `docker-compose` frontend service.** The backend is not in
    `docker-compose.yml` (only Postgres/Kafka/batch jobs are; the Spring app is
    run via Maven on the host). A compose frontend would have no in-network
    backend to proxy to, so it would not be "simple". Running instructions are
    in `README.md` instead. Revisit if the backend is containerised.
17. **Bundle size**: the production bundle is ~1 MB (mostly MapLibre). Left
    un-split for v1; code-splitting MapLibre is a later optimisation.
