-- Analytics fixture for GET /api/v1/hotspots/gistar and /clusters.
--
-- 2 NTAs (2 boroughs), 4 H3 cells, one published run producing cell_gistar
-- (4 rows for last36m/n_fatal + 1 row for 2024/n_fatal to prove the window
-- filter) and 3 clusters for last36m: two for n_fatal and one for n_injury,
-- so the /clusters variable filter can be exercised (contract v1.1 / V9 gave
-- hotspots.cluster a variable dimension, PK (cluster_id, time_window,
-- variable)). A second, UNPUBLISHED run stages a sentinel Gi* row (z=999)
-- that must never surface through the API.
--
-- p-values are chosen so Benjamini-Hochberg at alpha=0.05 marks exactly the
-- two Brooklyn cells (p=0.001, 0.004) significant and the two Manhattan cells
-- (p=0.20, 0.50) not significant — matching GetGistarRankingUseCaseTest.

INSERT INTO ref.nta (nta_code, nta_name, borough, geom) VALUES
    ('BK0101', 'Williamsburg', 'BROOKLYN',
     ST_SetSRID(ST_GeomFromText('MULTIPOLYGON(((-73.96 40.71,-73.95 40.71,-73.95 40.72,-73.96 40.72,-73.96 40.71)))'), 4326)),
    ('MN2501', 'Midtown-Midtown South', 'MANHATTAN',
     ST_SetSRID(ST_GeomFromText('MULTIPOLYGON(((-73.99 40.75,-73.98 40.75,-73.98 40.76,-73.99 40.76,-73.99 40.75)))'), 4326));

INSERT INTO ref.h3_cell (cell_id, resolution, geom, nta_code, borough, grid_version) VALUES
    ('892a100d67bffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.961 40.711,-73.959 40.711,-73.959 40.713,-73.961 40.713,-73.961 40.711))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.1/nyc-bbox-v1'),
    ('892a100d677ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.962 40.712,-73.960 40.712,-73.960 40.714,-73.962 40.714,-73.962 40.712))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.1/nyc-bbox-v1'),
    ('892a1072827ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.991 40.751,-73.989 40.751,-73.989 40.753,-73.991 40.753,-73.991 40.751))'), 4326), 'MN2501', 'MANHATTAN', 'h3-4.1.1/nyc-bbox-v1'),
    ('892a1072823ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.992 40.752,-73.990 40.752,-73.990 40.754,-73.992 40.754,-73.992 40.752))'), 4326), 'MN2501', 'MANHATTAN', 'h3-4.1.1/nyc-bbox-v1');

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

-- Gi* staging: last36m/n_fatal family (4) + one 2024/n_fatal row (window filter).
INSERT INTO staging.cell_gistar (cell_id, time_window, variable, z_score, p_value, run_id) VALUES
    ('892a100d67bffff', 'last36m', 'n_fatal', 3.5, 0.001, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a100d677ffff', 'last36m', 'n_fatal', 2.8, 0.004, 'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a1072827ffff', 'last36m', 'n_fatal', 1.0, 0.20,  'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
    ('892a1072823ffff', 'last36m', 'n_fatal', 0.5, 0.50,  'a2a2a2a2-a2a2-a2a2-a2a2-a2a2a2a2a2a2'),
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
