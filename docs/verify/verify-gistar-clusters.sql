-- =============================================================================
-- End-to-end check: backend BH hotspot cells == cells inside hotspots.cluster
-- -----------------------------------------------------------------------------
-- Contract v1.2 / gistar-v1 (changelog G5): a hotspot cell is z_score > 0 AND
-- Benjamini-Hochberg significant at alpha = 0.05 within the (time_window,
-- variable) family; a cluster is a connected component of those cells. This
-- script re-derives the backend's hotspot set *independently* (BH implemented
-- here in SQL, matching dev.citypulse.hotspots.application.BenjaminiHochberg)
-- and proves it equals the cells that fall inside hotspots.cluster.geom for
-- every one of the 20 (time_window x variable) families.
--
-- "Cells inside a cluster" is derived spatially from the published geometry the
-- API actually serves: a cell is inside iff its interior point (ST_PointOnSurface)
-- is contained by the cluster MultiPolygon. This is a true end-to-end check --
-- it does not trust cluster_id, n_cells, or any cluster-build code.
--
-- Run (local Compose DB):
--   docker exec -i citypulse-postgis psql -U citypulse -d citypulse \
--     -v ON_ERROR_STOP=1 -f - < docs/verify/verify-gistar-clusters.sql
-- Exits non-zero (RAISE EXCEPTION) on any mismatch; prints a per-family table
-- and a final verdict otherwise.
-- =============================================================================

\set alpha 0.05

-- Per-family comparison table (for the human reading the output).
WITH fam AS (
  SELECT time_window, variable, cell_id, z_score, p_value,
         count(*)      OVER (PARTITION BY time_window, variable) AS m,
         row_number()  OVER (PARTITION BY time_window, variable
                             ORDER BY p_value, cell_id)          AS k
  FROM hotspots.cell_gistar
),
maxk AS (                              -- largest BH rank meeting p(k) <= (k/m)*alpha
  SELECT time_window, variable, max(k) AS maxk
  FROM fam
  WHERE p_value <= (k::float / m) * :alpha
  GROUP BY 1, 2
),
pstar AS (                             -- the BH threshold p-value p(maxk)
  SELECT f.time_window, f.variable, f.p_value AS threshold
  FROM fam f
  JOIN maxk mk ON f.time_window = mk.time_window
              AND f.variable    = mk.variable
              AND f.k           = mk.maxk
),
bh AS (                                -- backend hotspot cells: z>0 AND BH-significant
  SELECT f.time_window, f.variable, f.cell_id
  FROM fam f
  JOIN pstar ps ON f.time_window = ps.time_window AND f.variable = ps.variable
  WHERE f.z_score > 0 AND f.p_value <= ps.threshold
),
cc AS (                                -- cells whose interior point is inside a cluster
  SELECT DISTINCT cl.time_window, cl.variable, h.cell_id
  FROM hotspots.cluster cl
  JOIN ref.h3_cell h ON ST_Contains(cl.geom, ST_PointOnSurface(h.geom))
),
cmp AS (
  SELECT COALESCE(bh.time_window, cc.time_window) AS tw,
         COALESCE(bh.variable,    cc.variable)    AS v,
         bh.cell_id AS bh_cell, cc.cell_id AS cc_cell
  FROM bh
  FULL OUTER JOIN cc ON bh.time_window = cc.time_window
                    AND bh.variable    = cc.variable
                    AND bh.cell_id     = cc.cell_id
)
SELECT tw AS time_window, v AS variable,
       count(*) FILTER (WHERE bh_cell IS NOT NULL AND cc_cell IS NOT NULL) AS matched,
       count(*) FILTER (WHERE bh_cell IS NOT NULL AND cc_cell IS NULL)     AS in_bh_not_cluster,
       count(*) FILTER (WHERE bh_cell IS NULL     AND cc_cell IS NOT NULL) AS in_cluster_not_bh
FROM cmp
GROUP BY tw, v
ORDER BY tw, v;

-- Hard verdict: fail the run (non-zero exit under ON_ERROR_STOP) on any mismatch,
-- and also assert sum(n_cells) == number of cells actually inside the geometry.
DO $$
DECLARE
  n_families       int;
  n_bad_membership int;
  n_bad_ncells     int;
BEGIN
  WITH fam AS (
    SELECT time_window, variable, cell_id, z_score, p_value,
           count(*)     OVER (PARTITION BY time_window, variable) AS m,
           row_number() OVER (PARTITION BY time_window, variable
                              ORDER BY p_value, cell_id)          AS k
    FROM hotspots.cell_gistar
  ),
  maxk AS (
    SELECT time_window, variable, max(k) AS maxk
    FROM fam WHERE p_value <= (k::float / m) * 0.05 GROUP BY 1, 2
  ),
  pstar AS (
    SELECT f.time_window, f.variable, f.p_value AS threshold
    FROM fam f JOIN maxk mk ON f.time_window = mk.time_window
                           AND f.variable    = mk.variable
                           AND f.k           = mk.maxk
  ),
  bh AS (
    SELECT f.time_window, f.variable, f.cell_id
    FROM fam f JOIN pstar ps ON f.time_window = ps.time_window AND f.variable = ps.variable
    WHERE f.z_score > 0 AND f.p_value <= ps.threshold
  ),
  cc AS (
    SELECT DISTINCT cl.time_window, cl.variable, h.cell_id
    FROM hotspots.cluster cl
    JOIN ref.h3_cell h ON ST_Contains(cl.geom, ST_PointOnSurface(h.geom))
  ),
  cmp AS (
    SELECT COALESCE(bh.time_window, cc.time_window) AS tw,
           COALESCE(bh.variable, cc.variable)       AS v,
           bh.cell_id AS bh_cell, cc.cell_id AS cc_cell
    FROM bh FULL OUTER JOIN cc ON bh.time_window = cc.time_window
                              AND bh.variable    = cc.variable
                              AND bh.cell_id     = cc.cell_id
  ),
  declared AS (
    SELECT time_window, variable, sum(n_cells) AS declared_cells FROM hotspots.cluster GROUP BY 1, 2
  ),
  spatial AS (
    SELECT time_window, variable, count(*) AS spatial_cells FROM cc GROUP BY 1, 2
  )
  SELECT
    (SELECT count(DISTINCT (tw, v)) FROM cmp),
    (SELECT count(*) FROM cmp WHERE bh_cell IS NULL OR cc_cell IS NULL),
    (SELECT count(*) FROM declared d JOIN spatial s USING (time_window, variable)
       WHERE d.declared_cells <> s.spatial_cells)
  INTO n_families, n_bad_membership, n_bad_ncells;

  IF n_families <> 20 THEN
    RAISE EXCEPTION 'Expected 20 (time_window, variable) families, found %', n_families;
  END IF;
  IF n_bad_membership <> 0 THEN
    RAISE EXCEPTION 'BH hotspot set != cluster cells: % mismatched cell(s)', n_bad_membership;
  END IF;
  IF n_bad_ncells <> 0 THEN
    RAISE EXCEPTION 'cluster.n_cells != cells inside geometry for % famil(ies)', n_bad_ncells;
  END IF;

  RAISE NOTICE 'PASS: all % families -- BH hotspot cells == cluster cells, n_cells consistent', n_families;
END $$;
