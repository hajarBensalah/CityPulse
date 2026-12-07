# Week 5 — Gi* hotspots and clusters (facts → statistics)

## Overview

`jobs/gistar.py` reads the **published** `hotspots.cell_month_fact` and
`ref.h3_cell` (JDBC, SELECT only), computes Getis-Ord Gi\* for
**5 windows × 4 variables = 20 families**, builds hotspot clusters, and
publishes both tables of contract **hotspots-v1.2** in **one** `ops.publish`:

| Table | Grain | Content |
|-------|-------|---------|
| `hotspots.cell_gistar` | `(cell_id, time_window, variable)` | Raw Gi\* `z_score`, raw two-sided `p_value`. Dense over the window's **universe** |
| `hotspots.cluster` | `(cluster_id, time_window, variable)` | Connected components of hotspot cells: `geom` (MultiPolygon 4326), `n_cells` |

Run wrapper: `pipeline_run(job='gistar', snapshot_id=<snapshot of the input
collisions run>, method_version='gistar-v1', grid_version=GRID_VERSION,
h3_resolution=9, publish=('hotspots.cell_gistar', 'hotspots.cluster'))`.
No schema change: V1–V9 untouched, no V10.

## Contract facts relied on (v1.1, checked against the SQL)

| Fact | Source |
|------|--------|
| `cell_gistar(cell_id TEXT FK, time_window TEXT, variable TEXT, z_score DOUBLE NOT NULL, p_value DOUBLE NOT NULL CHECK 0..1, run_id UUID FK)`, PK `(cell_id, time_window, variable)` | V4 |
| `cluster(cluster_id TEXT, time_window TEXT, variable TEXT, geom GEOMETRY(MultiPolygon,4326) NOT NULL, n_cells INT CHECK > 0, run_id)`, PK `(cluster_id, time_window, variable)` | V4 + V9 |
| `time_window IN ('last36m','2023','2024','2025','2026')`; `variable IN ('n_fatal','n_injury','n_no_injury','n_cyclist_hurt')` | V4, V9 |
| `staging.cell_gistar` / `staging.cluster`: same columns, no constraints | V5, V9 |
| `ops.publish` replaces `cell_gistar` and `cluster` by **`time_window`** present in staging; fails if a table has 0 staging rows | V9 |
| `cluster_id` = first 16 lowercase hex of `sha256('<window>\|<variable>\|<sorted ids joined by ,>')` | contract v1.1 D3 |
| Rule 3: p-values raw; BH (α 0.05, family `(time_window, variable)`) owned by the backend | contract Decision 12 |
| Derived jobs use the `snapshot_id` of the `collisions` run they read | contract `pipeline_run.snapshot_id` |
| Writer may SELECT `ops.published_run`, `ops.pipeline_run`, `ref.*`, `hotspots.*` | V8 |

Docs vs SQL: they agree on everything above. Gaps found (not conflicts): the
contract never defined the windows' date ranges, and named a separate future
`cluster` job. Both resolved below (DECISIONS TAKEN).

## What each file does

| File | Change |
|------|--------|
| `data-platform/spark/src/citypulse_spark/jobs/gistar.py` | New job: `window_bounds`, `universe_values`, `ring_pairs`, `gistar`, `bh_significant`, `connected_components`, `cluster_id`, `cluster_members`, `build_clusters`, `check_outputs`, `run_job` |
| `data-platform/spark/tests/test_gistar.py` | 20 unit tests (`sedona` + plain) + 1 DB test (`db`) |
| `data-platform/Makefile` | `make gistar` (additive) |
| `contracts/db/hotspots-v1.md` | v1.2: changelog G1–G7, Rule 8, windows, `cell_gistar` and `cluster` derivations, P1 applied |

Weeks 2–4 code: **no change**. The job reuses `pipeline_run`, `get_spark`,
`read_table`, `write_staging`, `collisions.CLASSES`, `reference_geo.GRID_VERSION`,
`H3_RESOLUTION` and `reference_geo._ewkb` as they are.

## How to run

```bash
cd data-platform
make up && make migrate                 # DB at V9
make reference-geo SNAPSHOT_ID=<nta>    # grid, if not loaded
make collisions SNAPSHOT_ID=<uuid>      # published cell_month_fact + month_completeness
make gistar                             # ~2 min; no argument: input = the published facts
make test-sedona                        # unit tests (incl. gistar)
make test-db                            # incl. gistar run twice → identical
```

Preconditions, checked before a run row is created (a failure leaves no
FAILED run): `cell_month_fact` and `month_completeness` both published by the
**same** collisions run, on `GRID_VERSION`; every `cell_month_fact` row read
carries that run id; `ref.h3_cell` non-empty and on `GRID_VERSION`; at least
one `COMPLETE` month.

The log prints the input collisions run, the window dates and the results
table below.

## Method (`gistar-v1`)

1. **Windows.** `2023`…`2026` = Jan–Dec of that year. `last36m` = the 36 months
   ending at the latest `COMPLETE` month of `month_completeness`. Current data:
   `last36m` = 2023-12..2026-11.
2. **Values.** Per window, per cell: sum of `cell_month_fact.<variable>` over the
   window's months (0 when no row).
3. **Universe** (per window, same for its 4 variables): cells with `nta_code`
   **or** ≥ 1 crash in the window. Only these cells get a row.
4. **Weights.** Binary; `w_ij = 1` if `j` is in the H3 k = 1 disk of `i`
   (`ST_H3KRing(i, 1, false)`: `i` itself + its 6 neighbours) and `j` is in the
   universe. `W_i = Σ_j w_ij` (1 to 7).
5. **Gi\*** (Ord & Getis 1995), `n` = universe size, `x̄`, `S` = population mean/SD:
   `z_i = (Σ_j w_ij x_j − x̄ W_i) / (S √((n W_i − W_i²)/(n − 1)))`.
   Computed from exact integer sums (`n·L − Σx·W` over `√(nΣx² − (Σx)²)`), so reruns are
   bit-identical. Cross-checked in PostgreSQL with h3-pg `h3_grid_disk`: max
   |Δz| = 1.8e-15 over the 7,621 cells of `last36m × n_injury`.
6. **p-value.** Raw two-sided normal: `p = erfc(|z|/√2) = 2(1 − Φ(|z|))`.
7. **Hotspot** (clusters only): `z > 0` AND BH-significant: within each
   `(time_window, variable)`, sort by raw `p` ascending (ties broken by
   `cell_id`; this does not change the result), rank `k = 1..m`, `m` = family
   row count; find the largest `k` with `p_(k) <= (k / m) * 0.05`; every
   `p <= p_(k)` is significant. Same as statsmodels `fdr_bh`.
8. **Cluster.** Connected component of the family's hotspot cells under H3
   k = 1 adjacency (union-find). `cluster_id` per contract; `geom` =
   `ST_SetSRID(ST_Normalize(ST_Multi(ST_Union_Aggr(ST_H3ToGeom(cell)))), 4326)`;
   `n_cells` = component size. A lone hotspot is a 1-cell cluster.

### Checks that fail the run (nothing published)

- any `z_score` NaN, ±inf or null;
- rows per `(window, variable)` ≠ universe size of the window, or any of the 20 families missing;
- two clusters of one `(window, variable)` share a cell;
- a cluster cell without a `cell_gistar` row with `z > 0`;
- a window with no cluster at all (publish would keep that window's stale clusters).

## Results (run `0aa422fd`, input collisions run `cf3ac335`, snapshot `36784e3c`)

151,640 `cell_gistar` rows, 706 clusters, `rows_read` = 155,604
`cell_month_fact` rows (2023-01..2026-11). "BH sig" = BH-significant at 0.05;
"hot" = BH sig and z > 0.

| window | variable | universe | z>0 | BH sig | hot | clusters | biggest |
|--------|----------|---------:|----:|-------:|----:|---------:|--------:|
| last36m | n_fatal | 7,621 | 2,598 | 259 | 259 | 66 | 14 |
| last36m | n_injury | 7,621 | 3,176 | 712 | 712 | 39 | 128 |
| last36m | n_no_injury | 7,621 | 2,997 | 843 | 843 | 37 | 203 |
| last36m | n_cyclist_hurt | 7,621 | 2,261 | 611 | 611 | 18 | 310 |
| 2023 | n_fatal | 7,570 | 1,321 | 188 | 188 | 41 | 14 |
| 2023 | n_injury | 7,570 | 3,006 | 751 | 751 | 33 | 168 |
| 2023 | n_no_injury | 7,570 | 2,956 | 867 | 867 | 27 | 243 |
| 2023 | n_cyclist_hurt | 7,570 | 2,253 | 568 | 568 | 20 | 167 |
| 2024 | n_fatal | 7,566 | 1,233 | 183 | 183 | 45 | 12 |
| 2024 | n_injury | 7,566 | 3,067 | 658 | 658 | 37 | 126 |
| 2024 | n_no_injury | 7,566 | 2,984 | 815 | 815 | 38 | 188 |
| 2024 | n_cyclist_hurt | 7,566 | 2,190 | 576 | 576 | 22 | 280 |
| 2025 | n_fatal | 7,573 | 1,028 | 149 | 149 | 40 | 10 |
| 2025 | n_injury | 7,573 | 3,115 | 643 | 643 | 45 | 131 |
| 2025 | n_no_injury | 7,573 | 3,001 | 719 | 719 | 39 | 105 |
| 2025 | n_cyclist_hurt | 7,573 | 2,095 | 567 | 567 | 21 | 305 |
| 2026 | n_fatal | 7,580 | 891 | 104 | 104 | 29 | 7 |
| 2026 | n_injury | 7,580 | 3,151 | 618 | 618 | 48 | 126 |
| 2026 | n_no_injury | 7,580 | 2,995 | 772 | 772 | 35 | 211 |
| 2026 | n_cyclist_hurt | 7,580 | 2,470 | 544 | 544 | 26 | 282 |

No significant cold spot anywhere (BH sig = hot): with right-skewed counts a
zero cell's z is only mildly negative.

**Sanity check, top `last36m` clusters (largest NTA overlaps):**

| variable | #1 | #2 | #3 |
|----------|----|----|----|
| n_injury | Midtown-Times Square, Midtown South-Flatiron, Murray Hill (128 cells) | East Harlem (N), Mott Haven, Harlem (N) (106) | Crown Heights (N), East Flatbush, East New York (104) |
| n_no_injury | East Harlem (N), Harlem (N), Mott Haven (203) | Midtown-Times Square, Chelsea-Hudson Yards (173) | Crown Heights (N), East New York, Downtown Brooklyn-DUMBO (171) |
| n_cyclist_hurt | Midtown-Times Square, Chelsea, East Harlem (310) | Bed-Stuy (W), Downtown Brooklyn-DUMBO-Boerum Hill, Fort Greene (168) | Elmhurst, Jackson Heights, North Corona (25) |
| n_fatal | East Village, Lower East Side (14) | South & East Williamsburg (14) | Sunset Park (10) |

Midtown, Downtown Brooklyn and the Roosevelt Ave corridor come out on top,
as expected. Independent SQL check: for all 20 families, BH computed in SQL
on `cell_gistar` gives exactly the cells inside `hotspots.cluster`, and no two
clusters of a family overlap.

## DECISIONS TAKEN

Chosen in this order: Flyway SQL → contract → spatial-statistics practice →
simplest option that keeps the backend working. Each is also in the contract
changelog (G1–G7).

| # | Decision | Reason | Alternative rejected |
|---|----------|--------|----------------------|
| 1 | Windows: years = Jan–Dec; `last36m` = 36 months ending at the latest `COMPLETE` month | Contract had names only; a partly loaded month (flagged `INCOMPLETE_MONTH`) must never enter | End at `max(month)` of facts |
| 2 | Universe = NTA cells ∪ cells with ≥ 1 crash in the window, per window (P1 applied, Rule 8 rewritten) | Team decision; open water inflated the BH family | Whole grid |
| 3 | k = 1 binary weights, self included, restricted to the universe | Team decision; Gi\* definition | README's k = 2; row-standardized weights (esda default) |
| 4 | Cell with no universe neighbour: `W = 1`, z = standardized value | Follows the formula; finite | Drop the row (breaks density) |
| 5 | Zero-variance family or `W_i = n`: `z = 0`, `p = 1` | Gi\* is 0/0; `NOT NULL` forbids NULL; "no evidence" is safe | NULL / drop |
| 6 | Two-sided p via `erfc` (stdlib, Python UDF) | Team decision; no SciPy dependency | Adding SciPy |
| 7 | Clusters built in the `gistar` job, from BH hotspots, connected components | Team decision; one publish keeps both tables consistent | Separate `cluster` job; DBSCAN on points (README) |
| 8 | Cluster `geom` rebuilt from `cell_id` with `ST_H3ToGeom` (same call as `reference_geo`), unioned, `ST_Normalize`d | Avoids pulling geometry over JDBC; normalized bytes make reruns identical | Reading `ref.h3_cell.geom` |
| 9 | A window with no cluster fails the run | Publish replaces clusters by window; an empty window would keep old clusters | Publishing anyway |
| 10 | Input = facts published by **one** collisions run (checked for `cell_month_fact` and `month_completeness`), its `snapshot_id` recorded; input run id in the log | Contract rule for derived jobs; no column for an input run id | Mixed lineage |
| 11 | `rows_read = rows_valid` = `cell_month_fact` rows in 2023-01..2026-12, `rows_rejected = 0` | Statistics reject nothing; satisfies the `pipeline_run` CHECKs | Counting all 670k rows |
| 12 | Year windows keep every published month (even `INCOMPLETE_MONTH`) | Gi\* compares cells within one window: a month-wide shortfall hits all cells alike | Dropping months (changes window meaning) |

### V10 I would propose (not applied)

- `ops.pipeline_run.input_run_id UUID REFERENCES ops.pipeline_run` (nullable):
  exact lineage gistar → collisions instead of the log line.
- Optional: let `ops.publish` accept an explicit window list for `cluster`
  (replace a window even when it has 0 clusters), so check 5 can be relaxed.

## Limits

- **Normal approximation.** p-values assume z ~ N(0,1). With sparse, skewed
  counts (`n_fatal`: mostly zeros) that is approximate; esda's conditional
  permutation inference would be more robust (candidate `gistar-v2`).
- **Single resolution and scale.** Res 9 (~0.1 km² per cell) + k = 1 (7 cells, ~0.7 km²); results
  depend on cell size (MAUP).
- **Edges.** Cells at the universe edge have fewer neighbours; the formula
  accounts for `W_i`, but their z rests on less data.
- **2026** covers Jan–Nov until December is loaded; rerun `make gistar` after
  each `make collisions`.
- **Clusters use α = 0.05 BH.** If the backend changes α or the family, its
  hotspots will no longer match `hotspots.cluster`.
- **Clusters of different variables or windows may overlap** (by design);
  within one `(window, variable)` they never do.
- README §10.1 still describes k = 2 and DBSCAN; the contract (v1.2) is the
  source of truth.
