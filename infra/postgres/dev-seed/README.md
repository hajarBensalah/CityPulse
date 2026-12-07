# Dev seed — realistic Gi* data

While Spark's `gistar` and `cluster` jobs do not exist yet, the
`hotspots.cell_gistar` and `hotspots.cluster` tables are empty on a freshly
loaded dev database, so `/api/v1/hotspots/gistar`, `/cells/{id}/gistar` and
`/clusters` return nothing. This seed publishes a **realistic** Gi* dataset so
the frontend can develop against those endpoints.

## What it contains

`gen_gistar_fixture.py` emits
`backend/app/src/test/resources/fixtures/hotspots_gistar_realistic.sql`:

- **5 `time_window`s × 4 `variable`s**, each **dense over a 15-cell universe**
  (14 cells with an NTA + one non-NTA cell that is in the universe via ≥1 crash),
  plus one non-NTA / no-crash cell that is **outside** the universe (no row — the
  per-cell `hasData:false` case). Cells are real res-9 ids from the NYC grid.
- `p_value` is the **true two-sided normal p** of each `z_score` (raw,
  uncorrected — correction is the backend's job).
- **Benjamini–Hochberg** (α = 0.05) over each `(time_window, variable)` family
  makes a known set of cells significant; **hotspots** (z > 0 ∧ significant) form
  **connected clusters**. `cluster_id = sha256('<window>|<variable>|<sorted
  cell_ids>')[:16]`, exactly the contract (v1.1 / D3) format. The generator
  *asserts* that BH reproduces the intended hotspots, so the data is correct by
  construction. Clusters produced: `last36m` → one per variable (4/3/1/2 cells),
  `2025/n_fatal` → one (2 cells); all other windows have no hotspots.

The same SQL is the fixture behind `HotspotsGistarRealisticIT`, so dev and CI
see identical data.

## Usage

The dev stack must be up and migrated (`cd data-platform && make up migrate`).

```bash
# publish the Gi* seed into the running dev DB (idempotent, re-runnable)
infra/postgres/dev-seed/seed_gistar_dev.sh

# regenerate the SQL after changing the generator
python infra/postgres/dev-seed/gen_gistar_fixture.py \
  | tr -d '\r' > backend/app/src/test/resources/fixtures/hotspots_gistar_realistic.sql
```

`seed_gistar_dev.sh` reads `POSTGRES_*` from the repo-root `.env`, removes any
previous seed (its fixed `run_id`s) and re-applies — it never touches real
reference or collisions data. Override the container with
`CONTAINER=<name> seed_gistar_dev.sh`.

> This is **dev data**, not a migration and not a real pipeline run. When the
> Spark `gistar`/`cluster` jobs land, drop the seed (re-run the collisions /
> gistar pipeline) and the endpoints serve real output unchanged — the backend
> reads `cluster_id` opaquely.
