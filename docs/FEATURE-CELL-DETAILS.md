# Feature — Cell crash details (where crashes happened + rich panel)

_Branch `feature/cell-crash-details` · contract hotspots **v1.3** · 2026-12-04_

## What it does

Clicking an H3 cell on the hotspot map now answers **where** the crashes
happened inside that cell and **what** they were, in a readable French panel:

- The map **zooms to the cell** and draws its crashes as **points coloured by
  severity** — fatal (red), injury (orange), no-injury (grey) — clustered at low
  zoom and individual at street level. Clicking a point opens a popup with the
  date, time, streets, victims, contributing factor and vehicle type.
- A right-hand **detail panel** shows, for the selected window + variable:
  the NTA/borough header, the **Gi\* status** with a plain-language sentence
  (e.g. _« Zone significativement plus accidentogène que ses voisines »_), the
  **key figures** (accidents, tués, blessés, cyclistes, piétons, motards), a
  **severity bar**, **hour-of-day** and **weekday** mini-charts, the **top
  factors** and **top streets**, the **monthly trend**, and the **data date**
  (freshness). A **severity filter** re-draws the points; **Esc** or the close
  button clears the points and the selection.

### Screenshot

> _To capture once the stack is running with a v1.3 `collisions` publish:_
> `docs/img/cell-details.png`. Run the app (see [Run it locally](#run-it-locally)),
> click a red hotspot cell, and screenshot the map + panel.

Layout (stand-in until the screenshot is added):

```
┌───────────── map ─────────────┐  ┌──── panel (#panel) ─────────┐
│  choropleth (Gi* z)           │  │ Williamsburg · Brooklyn   × │
│    ● ● red/orange/grey points │  │ 892a100d67bffff             │
│      ◍ cluster (count)        │  │ 36 derniers mois · Mortels  │
│  ┌ popup ┐                    │  │ ┌ POINT CHAUD ┐             │
│  │ Mortel │  date/heure       │  │ « Zone … accidentogène »    │
│  │ lieu / victimes / facteur  │  │ z +3,60 · p 3,2e-4 · rang 1 │
│  └────────┘                   │  │ [42] [1] [23] accidents…    │
│  legend (z ramp + severities) │  │ ▇▇▇▇▁ gravité · heures · j.  │
└───────────────────────────────┘  │ facteurs · rues · tendance  │
                                    └─────────────────────────────┘
```

## Data flow (job → table → API → map)

```
collisions job (Spark, collisions-facts-v1)
  prepare() per-crash → crash_point() (LOCATED only, severity label, geom)
        │  write_staging(staging.crash_point)
        ▼
ops.publish(run, [... , 'hotspots.crash_point'])   ← same call as the 4 facts
  whole-month replace by date_trunc('month', crash_date)
        ▼
hotspots.crash_point  (PK collision_id, idx (cell_id, crash_date DESC), GiST geom)
        │  JOIN ops.published_run  (only the live run is served)
        ▼
backend  GET /cells/{id}/crashes   → GeoJSON points (filter + page in Java)
         GET /cells/{id}/summary   → aggregates + Gi* standing (cached by run_id)
        ▼
frontend map crash layer (clustered points) + rich side panel
```

**Invariant (held by construction, tested):** for every `(cell, month)`,
`count(crash_point) = cell_month_fact.(n_fatal + n_injury + n_no_injury)` —
both are published in the same `ops.publish`, so a cell's points and its monthly
counts can never disagree.

## Endpoints

### `GET /api/v1/hotspots/cells/{cellId}/crashes`

The located crashes inside a cell as a **GeoJSON FeatureCollection**, newest
first.

| Param | Meaning |
|-------|---------|
| `from`, `to` | Inclusive ISO crash-date bounds (optional) |
| `severity` | `fatal` / `injury` / `no_injury` (optional) |
| `limit` | Page size, default **500**, max **2000** |

`total` is how many crashes matched the filters before the page cap; `returned`
is how many features are in the response. **404** unknown cell, **400** malformed
id / bad severity / bad limit, **200** with `total:0` and `features:[]` when a
valid cell has no matching crash.

```
GET /api/v1/hotspots/cells/892a100d67bffff/crashes?severity=injury&limit=200
{
  "type": "FeatureCollection",
  "cellId": "892a100d67bffff", "total": 2, "returned": 2, "limit": 200,
  "provenance": { "runId": "...", "publishedAt": "...", "dataAsOf": "2026-10-31" },
  "features": [
    { "type": "Feature",
      "geometry": { "type": "Point", "coordinates": [-73.9603, 40.7121] },
      "properties": {
        "collisionId": "4400002", "crashDate": "2026-10-07", "crashTime": "18:45:00",
        "severity": "injury", "nKilled": 0, "nInjured": 2, "nPedInjured": 0,
        "nCycInjured": 1, "nMotoInjured": 1, "onStreet": "ATLANTIC AVENUE",
        "crossStreet": "FLATBUSH AVENUE", "factor1": "Driver Inattention/Distraction",
        "vehicleType1": "Sedan" } }
  ]
}
```

### `GET /api/v1/hotspots/cells/{cellId}/summary?window=&variable=`

Everything the panel needs, aggregated over the crashes whose date falls in the
window. `window` is required; `variable` (default `n_fatal`) selects the Gi\*
standing. **404** unknown cell, **400** malformed id / unknown window or
variable. `rangeResolved` is false only when `last36m` has no published
completeness yet (then all crashes are summed).

```
GET /api/v1/hotspots/cells/892a100d67bffff/summary?window=2026&variable=n_fatal
{
  "cellId": "892a100d67bffff", "window": "2026", "variable": "n_fatal",
  "from": "2026-01-01", "to": "2026-12-01", "rangeResolved": true,
  "ntaName": "Williamsburg", "borough": "BROOKLYN", "totalCrashes": 6,
  "severity": { "fatal": 1, "injury": 3, "noInjury": 2 },
  "victims": { "killed": 1, "injured": 4, "pedInjured": 1, "cycInjured": 1, "motoInjured": 2 },
  "topFactors": [ { "label": "Driver Inattention/Distraction", "count": 3 } ],
  "topStreets": [ { "label": "ATLANTIC AVENUE", "count": 4 } ],
  "hourOfDay": [ /* 24 buckets, index 0..23 */ ],
  "weekday":   [ /* 7 buckets, index 0=Mon..6=Sun */ ],
  "gistar": { "hasData": true, "zScore": 3.6, "pValue": 0.000318,
              "significant": true, "hotspot": true, "rank": 1,
              "totalTests": 2, "alpha": 0.05 },
  "provenance": { "runId": "...", "publishedAt": "...", "dataAsOf": "2026-10-31" }
}
```

## Field meanings (en clair)

| Champ | Signification |
|-------|---------------|
| `severity` | Gravité la plus élevée de l'accident : **mortel** (au moins un tué), **avec blessés** (au moins un blessé, aucun tué), **sans blessé** |
| `nKilled` / `nInjured` | Nombre de personnes **tuées** / **blessées** |
| `nPedInjured` / `nCycInjured` / `nMotoInjured` | Piétons / cyclistes / automobilistes (motorists) blessés |
| `onStreet` / `crossStreet` | Rue et rue transversale (noms normalisés, échange CROSS/OFF corrigé) |
| `factor1` | Premier facteur contributif déclaré (`contributing_factor_vehicle_1`) |
| `vehicleType1` | Type du premier véhicule (`vehicle_type_code_1`) |
| `totalCrashes` | Accidents **localisés** de la cellule sur la fenêtre |
| `topFactors` / `topStreets` | 5 principaux facteurs / 3 principales rues, par nombre d'accidents |
| `hourOfDay` / `weekday` | Répartition par heure (0–23 h) et par jour (lun→dim) |
| `gistar` | Statut Gi\* de la cellule : score z, p-value brute, significatif (Benjamini-Hochberg), point chaud (z>0 ∧ significatif), rang dans la famille |

## Limits

- **Only located crashes are shown.** A crash with no valid coordinate inside an
  existing grid cell is *unlocated* (counted in `unlocated_month`), so it has no
  point — same rule as `cell_month_fact`. The panel says so when a cell is empty.
- **At most `limit` points** are returned (default 500, max 2000); `total`
  always reports the true match count so the UI can say "N accidents" honestly.
- **Window-bounded.** The panel's figures and points cover the selected window's
  date range (resolved from `/hotspots/windows`); `last36m` falls back to all
  crashes until a completeness run is published.
- `crashTime` can be null (the source had no time of day); such crashes are
  excluded from the hour-of-day chart but still counted everywhere else.

## Run it locally

1. **Database + data (v1.3)** — from `data-platform/` (Docker):
   ```
   make up && make migrate                       # schema now includes V10 (crash_point)
   make ingest-nta && make reference-geo SNAPSHOT_ID=<nta uuid>
   make ingest-collisions
   make clean SNAPSHOT_ID=<uuid> RAW_PATH=raw/collisions/<date>
   make collisions SNAPSHOT_ID=<uuid>            # publishes the 4 facts + crash_point
   ```
2. **Backend** — from `backend/`: `mvn spring-boot:run -pl app` (serves on `:8083`).
3. **Frontend** — from `frontend/`: `npm install && npm run dev`, open the
   printed URL, click a hotspot cell.

Tests: `cd data-platform && make test-sedona` (crash_point invariant) ·
`cd backend && mvn verify` (incl. `HotspotsCrashesIT`) ·
`cd frontend && npm run test && npm run build && npm run lint` and
`npm run test:e2e` against a running backend.
