# CityPulse — Frontend (collision hotspots map)

First version of the CityPulse web app for **Use Case 1: accident hotspots**.
A MapLibre GL JS map of NYC that colours H3 cells by their Getis-Ord Gi*
z-score, highlights significant hotspots and their clusters, and exposes the
provenance of every number. UI in **French**.

Built with **Vite + TypeScript (strict)**, no UI framework. Talks to the
read-only Spring Boot backend (`../backend`) over its documented REST API.

## Features

- **Map** (open OSM basemap, no key): cells coloured by **danger level**
  (`niveauDanger(z, significant)` in `src/domain/niveau.ts`, shared by map,
  ranking, panel and tooltip), hotspot cells outlined, clusters drawn as dashed
  outlines. All UI text lives in `src/i18n/fr.ts`; statistics (z, p, BH, rank,
  H3 id) only appear under the panel's « Détails techniques ».
- **Controls**: time-window (5) and variable (4) selectors that reload layers.
- **Cell click** → the map zooms to the cell and draws **its crashes as points
  coloured by severity** (clustered at low zoom; point click → popup with date,
  time, streets, victims, factor, vehicle), and a **rich French side panel**
  opens: NTA/borough header, Gi\* status with a plain-language sentence, key
  figures, severity bar, hour-of-day + weekday mini-charts, top factors/streets,
  monthly trend and data date. A **severity filter** re-draws the points; **Esc**
  / close clears them. A cell outside the Gi* universe shows "hors univers
  d’analyse". Cluster click → size + cells. See
  [`docs/FEATURE-CELL-DETAILS.md`](../docs/FEATURE-CELL-DETAILS.md).
- **Provenance bar** (always visible): nature (OBSERVÉ/CALCULÉ), method_version,
  run_id, data_as_of, grid version, and a **data-age badge**.
- **Ranking** of top hotspot cells, paginated, click to fly to the cell.
- Loading / empty / error states for 400 / 404 / network failures.

## Prerequisites

- **Node ≥ 20** (developed on 22).
- The **backend running on `http://localhost:8083`** with Gi* data seeded.
  From `../backend`:
  ```bash
  ./mvnw -pl app spring-boot:run
  ```
  The DB must have the dev seed (`infra/postgres/dev-seed/`) so `/hotspots/*`
  returns data. See `backend/BACKEND_STATE.md`.

## Run

```bash
npm install
npm run dev        # http://localhost:5173  (proxies /api → :8083)
```

The Vite dev server proxies `/api` and `/actuator` to the backend, so the
browser always talks to a same-origin URL and the backend needs no CORS change.
Point at a different backend with `VITE_BACKEND_ORIGIN` (see `.env.example`).

## Scripts

| Script             | What it does                                       |
| ------------------ | -------------------------------------------------- |
| `npm run dev`      | Dev server with HMR + API proxy                    |
| `npm run build`    | Type-check (`tsc --noEmit`) then production build  |
| `npm run preview`  | Serve the production build                         |
| `npm test`         | Vitest unit tests (client + data formatting + Gi*) |
| `npm run test:e2e` | Playwright smoke test (needs dev server + backend) |
| `npm run lint`     | ESLint + Prettier check                            |
| `npm run format`   | Prettier write                                     |

For the Playwright smoke test the first time:
`npx playwright install chromium`.

## Architecture

```
src/
  api/        types.ts (contract mirror) · client.ts (typed fetch + ApiError)
  domain/     windows · variables · format · gistar (h3-js → GeoJSON) · crashes (severity palette + popup helpers) — pure, unit-tested
  ui/         map (MapLibre: Gi* + clustered crash points) · controls · ranking · sidePanel (rich cell detail) · provenance · chart (SVG) · state · dom · feedback
  main.ts     wires the store → data loading → map/ranking/provenance
```

- **`domain/`** is pure and framework-free — all the logic that is unit-tested.
- **`ui/`** owns the DOM/MapLibre; a tiny `SelectionStore` connects the
  controls to the data loader.
- The Gi* choropleth is reconstructed from H3 cell ids client-side — see
  `DECISIONS.md` (§5) and `API-GAPS.md` (§1).

## Known gaps

See **`API-GAPS.md`** for backend frictions (no bulk geometry+score endpoint,
`method_version` not in `provenance`, no `/windows` endpoint, etc.) and
**`DECISIONS.md`** for the choices made.
