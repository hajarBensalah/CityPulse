-- Analytics fixture for GET /api/v1/hotspots/gistar, /clusters and
-- /cells/{id}/gistar.
--
-- Geography: 2 NTAs (2 boroughs), 4 H3 cells inside them, plus ONE harbor cell
-- with no NTA and no crash. The Gi* "universe" per window is cells with an NTA
-- OR ≥1 crash, so the harbor cell is deliberately OUTSIDE it and has NO
-- cell_gistar row in any variable — it exercises the per-cell "known cell, no
-- data" (200, hasData=false) path and proves cell_gistar is dense over the
-- universe, not the whole grid.
--
-- cell_gistar (one published run):
--   * last36m: ALL FOUR variables, each dense over the 4-cell universe
--     (4 cells × 4 variables = 16 rows), honouring the "all variables for a
--     covered window" rule.
--   * 2024/n_fatal: a single row — a deliberately sparse window kept only to
--     prove the window filter isolates a family (totalTests=1).
-- n_fatal last36m p-values are chosen so Benjamini-Hochberg at alpha=0.05 marks
-- exactly the two Brooklyn cells (p=0.001, 0.004) significant and the two
-- Manhattan cells (p=0.20, 0.50) not — matching GetGistarRankingUseCaseTest.
-- The other three last36m variables use non-significant p-values (0.30).
--
-- clusters: 3 for last36m — two n_fatal and one n_injury — so the /clusters
-- variable filter can be exercised (contract v1.1 / V9 gave hotspots.cluster a
-- variable dimension, PK (cluster_id, time_window, variable)).
--
-- A second, UNPUBLISHED run stages a sentinel Gi* row (z=999) that must never
-- surface through the API.

INSERT INTO ref.nta (nta_code, nta_name, borough, geom) VALUES
    ('BK0101', 'Williamsburg', 'BROOKLYN',
     ST_SetSRID(ST_GeomFromText('MULTIPOLYGON(((-73.96 40.71,-73.95 40.71,-73.95 40.72,-73.96 40.72,-73.96 40.71)))'), 4326)),
    ('MN2501', 'Midtown-Midtown South', 'MANHATTAN',
     ST_SetSRID(ST_GeomFromText('MULTIPOLYGON(((-73.99 40.75,-73.98 40.75,-73.98 40.76,-73.99 40.76,-73.99 40.75)))'), 4326));

INSERT INTO ref.h3_cell (cell_id, resolution, geom, nta_code, borough, grid_version) VALUES
    ('892a100d67bffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.961 40.711,-73.959 40.711,-73.959 40.713,-73.961 40.713,-73.961 40.711))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.1/nyc-bbox-v1'),
    ('892a100d677ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.962 40.712,-73.960 40.712,-73.960 40.714,-73.962 40.714,-73.962 40.712))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.1/nyc-bbox-v1'),
    ('892a1072827ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.991 40.751,-73.989 40.751,-73.989 40.753,-73.991 40.753,-73.991 40.751))'), 4326), 'MN2501', 'MANHATTAN', 'h3-4.1.1/nyc-bbox-v1'),
    ('892a1072823ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.992 40.752,-73.990 40.752,-73.990 40.754,-73.992 40.754,-73.992 40.752))'), 4326), 'MN2501', 'MANHATTAN', 'h3-4.1.1/nyc-bbox-v1'),
    -- Harbor cell: no NTA, no crash → outside the Gi* universe, no cell_gistar row.
    ('892a1072800ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-74.021 40.681,-74.019 40.681,-74.019 40.683,-74.021 40.683,-74.021 40.681))'), 4326), NULL, NULL, 'h3-4.1.1/nyc-bbox-v1');

INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count)
VALUES (
    'a1a1a1a1-a1a1-a1a1-a1a1-a1a1a1a1a1a1',
    'nyc-collisions-h9gi', 'https://data.cityofnewyork.us/resource/h9gi-nx95.json', 'soda-json',
    'a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1a1',
    '2026-11-01T10:00:00Z', '2026-10-31', 230000);

INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at)
VALUES (
    'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2',
    'gistar', 'feedfacefeedface', '4.0.5', '1.9.1', 'gistar-v1', 'h3-4.1.1/nyc-bbox-v1', 9,
    'a1a1a1a1-a1a1-a1a1-a1a1-a1a1a1a1a1a1',
    230000, 230000, 0, 'RUNNING', '2026-11-01T11:00:00Z', NULL);

-- Gi* staging. last36m: all 4 variables, each dense over the 4-cell universe.
-- 2024/n_fatal: one row only (window-isolation probe). The harbor cell
-- (892a1072800ffff) appears in NO row — it is outside the universe.
INSERT INTO staging.cell_gistar (cell_id, time_window, variable, z_score, p_value, run_id) VALUES
    -- last36m / n_fatal — the BH reference family (2 significant, 2 not).
    ('892a100d67bffff', 'last36m', 'n_fatal', 3.5, 0.001, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a100d677ffff', 'last36m', 'n_fatal', 2.8, 0.004, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a1072827ffff', 'last36m', 'n_fatal', 1.0, 0.20,  'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a1072823ffff', 'last36m', 'n_fatal', 0.5, 0.50,  'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    -- last36m / n_injury — dense, none significant.
    ('892a100d67bffff', 'last36m', 'n_injury', 1.2, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a100d677ffff', 'last36m', 'n_injury', 1.1, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a1072827ffff', 'last36m', 'n_injury', 0.9, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a1072823ffff', 'last36m', 'n_injury', 0.8, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    -- last36m / n_no_injury — dense, none significant.
    ('892a100d67bffff', 'last36m', 'n_no_injury', 1.2, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a100d677ffff', 'last36m', 'n_no_injury', 1.1, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a1072827ffff', 'last36m', 'n_no_injury', 0.9, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a1072823ffff', 'last36m', 'n_no_injury', 0.8, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    -- last36m / n_cyclist_hurt — dense, none significant.
    ('892a100d67bffff', 'last36m', 'n_cyclist_hurt', 1.2, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a100d677ffff', 'last36m', 'n_cyclist_hurt', 1.1, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a1072827ffff', 'last36m', 'n_cyclist_hurt', 0.9, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a1072823ffff', 'last36m', 'n_cyclist_hurt', 0.8, 0.30, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    -- 2024 / n_fatal — single-row window-isolation probe.
    ('892a100d67bffff', '2024',    'n_fatal', 2.0, 0.03,  'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2');

-- Cluster staging: every row carries a variable (V9). Two n_fatal clusters
-- and one n_injury cluster, all last36m, so the variable filter can isolate.
INSERT INTO staging.cluster (cluster_id, time_window, variable, geom, n_cells, run_id) VALUES
    ('last36m-001', 'last36m', 'n_fatal',
     ST_SetSRID(ST_GeomFromText('MULTIPOLYGON(((-73.961 40.711,-73.959 40.711,-73.959 40.713,-73.961 40.713,-73.961 40.711)))'), 4326),
     3, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('last36m-002', 'last36m', 'n_fatal',
     ST_SetSRID(ST_GeomFromText('MULTIPOLYGON(((-73.991 40.751,-73.989 40.751,-73.989 40.753,-73.991 40.753,-73.991 40.751)))'), 4326),
     1, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('last36m-003', 'last36m', 'n_injury',
     ST_SetSRID(ST_GeomFromText('MULTIPOLYGON(((-73.962 40.712,-73.960 40.712,-73.960 40.714,-73.962 40.714,-73.962 40.712)))'), 4326),
     2, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2');

SELECT ops.publish(
    'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'::uuid,
    ARRAY['hotspots.cell_gistar', 'hotspots.cluster']
);

-- A second, UNPUBLISHED run: its staging Gi* row (z=999) must never appear.
INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count)
VALUES (
    'a3a3a3a3-a3a3-a3a3-a3a3-a3a3a3a3a3a3',
    'nyc-collisions-h9gi', 'https://data.cityofnewyork.us/resource/h9gi-nx95.json', 'soda-json',
    'a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3a3',
    '2026-11-15T10:00:00Z', '2026-11-14', 231000);

INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at)
VALUES (
    'a4a4a4a4-a4a4-a4a4-a4a4-a4a4a4a4a4a4',
    'gistar', 'feedfacefeedface', '4.0.5', '1.9.1', 'gistar-v1', 'h3-4.1.1/nyc-bbox-v1', 9,
    'a3a3a3a3-a3a3-a3a3-a3a3-a3a3a3a3a3a3',
    NULL, NULL, NULL, 'RUNNING', '2026-11-15T11:00:00Z', NULL);

INSERT INTO staging.cell_gistar (cell_id, time_window, variable, z_score, p_value, run_id) VALUES
    ('892a100d67bffff', 'last36m', 'n_fatal', 999.0, 0.99, 'a4a4a4a4-a4a4-a4a4-a4a4-a4a4a4a4a4a4');
