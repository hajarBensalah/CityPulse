-- Test fixture: 2 NTAs, ~10 H3 cells, 6 months, 1 published SUCCESS run
-- Uses ops.publish() so the backend read filter is exercised correctly.

-- NTAs
INSERT INTO ref.nta (nta_code, nta_name, borough, geom) VALUES
    ('BK0101', 'Williamsburg', 'BROOKLYN',
     ST_SetSRID(ST_GeomFromText('MULTIPOLYGON(((-73.96 40.71,-73.95 40.71,-73.95 40.72,-73.96 40.72,-73.96 40.71)))'), 4326)),
    ('MN2501', 'Midtown-Midtown South', 'MANHATTAN',
     ST_SetSRID(ST_GeomFromText('MULTIPOLYGON(((-73.99 40.75,-73.98 40.75,-73.98 40.76,-73.99 40.76,-73.99 40.75)))'), 4326));

-- H3 cells (resolution 9, lowercase hex, 15 chars)
INSERT INTO ref.h3_cell (cell_id, resolution, geom, nta_code, borough, grid_version) VALUES
    ('892a100d67bffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.961 40.711,-73.959 40.711,-73.959 40.713,-73.961 40.713,-73.961 40.711))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.0/nyc-bbox-v1'),
    ('892a100d677ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.962 40.712,-73.960 40.712,-73.960 40.714,-73.962 40.714,-73.962 40.712))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.0/nyc-bbox-v1'),
    ('892a100d673ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.963 40.713,-73.961 40.713,-73.961 40.715,-73.963 40.715,-73.963 40.713))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.0/nyc-bbox-v1'),
    ('892a100d64bffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.964 40.714,-73.962 40.714,-73.962 40.716,-73.964 40.716,-73.964 40.714))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.0/nyc-bbox-v1'),
    ('892a100d647ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.965 40.715,-73.963 40.715,-73.963 40.717,-73.965 40.717,-73.965 40.715))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.0/nyc-bbox-v1'),
    ('892a1072827ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.991 40.751,-73.989 40.751,-73.989 40.753,-73.991 40.753,-73.991 40.751))'), 4326), 'MN2501', 'MANHATTAN', 'h3-4.1.0/nyc-bbox-v1'),
    ('892a1072823ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.992 40.752,-73.990 40.752,-73.990 40.754,-73.992 40.754,-73.992 40.752))'), 4326), 'MN2501', 'MANHATTAN', 'h3-4.1.0/nyc-bbox-v1'),
    ('892a107282fffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.993 40.753,-73.991 40.753,-73.991 40.755,-73.993 40.755,-73.993 40.753))'), 4326), 'MN2501', 'MANHATTAN', 'h3-4.1.0/nyc-bbox-v1'),
    ('892a107282bffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.994 40.754,-73.992 40.754,-73.992 40.756,-73.994 40.756,-73.994 40.754))'), 4326), 'MN2501', 'MANHATTAN', 'h3-4.1.0/nyc-bbox-v1'),
    ('892a10728a3ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.995 40.755,-73.993 40.755,-73.993 40.757,-73.995 40.757,-73.995 40.755))'), 4326), 'MN2501', 'MANHATTAN', 'h3-4.1.0/nyc-bbox-v1');

-- Source snapshot
INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count)
VALUES (
    'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa',
    'nyc-collisions-h9gi',
    'https://data.cityofnewyork.us/resource/h9gi-nx95.json',
    'soda-json',
    'abcdef1234567890abcdef1234567890abcdef1234567890abcdef1234567890',
    '2026-11-01T10:00:00Z',
    '2026-10-31',
    230000
);

-- Pipeline run (initially RUNNING — publish() will set SUCCESS)
INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at)
VALUES (
    'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb',
    'collisions',
    'deadbeefdeadbeef',
    '4.0.5',
    '1.9.1',
    'collisions-v1',
    'h3-4.1.0/nyc-bbox-v1',
    9,
    'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa',
    230000,
    229950,
    50,
    'RUNNING',
    '2026-11-01T10:05:00Z',
    NULL
);

-- Rejection breakdown (50 rows total)
INSERT INTO ops.pipeline_rejection (run_id, reason, n_rows) VALUES
    ('bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', 'MISSING_ID', 30),
    ('bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', 'INVALID_DATE', 20);

-- Staging: cell_month_fact (6 months for cell 892a100d67bffff)
INSERT INTO staging.cell_month_fact (cell_id, month, n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id) VALUES
    ('892a100d67bffff', '2026-05-01', 0, 3, 5, 1, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('892a100d67bffff', '2026-06-01', 1, 4, 6, 2, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('892a100d67bffff', '2026-07-01', 0, 2, 3, 0, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('892a100d67bffff', '2026-08-01', 1, 5, 7, 3, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('892a100d67bffff', '2026-09-01', 0, 1, 4, 1, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('892a100d67bffff', '2026-10-01', 2, 6, 8, 4, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    -- A few other cells (not the main test cell)
    ('892a1072827ffff', '2026-09-01', 0, 1, 2, 0, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('892a1072827ffff', '2026-10-01', 1, 2, 3, 1, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb');

-- Staging: unlocated_month
INSERT INTO staging.unlocated_month (borough, month, n_unlocated, n_total, run_id) VALUES
    ('BROOKLYN', '2026-09-01', 5, 500, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('BROOKLYN', '2026-10-01', 8, 520, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('MANHATTAN', '2026-09-01', 3, 300, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('MANHATTAN', '2026-10-01', 4, 310, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb');

-- Staging: month_completeness
INSERT INTO staging.month_completeness (month, n_crashes, baseline_median, status, run_id) VALUES
    ('2026-05-01', 1200, 1150.0, 'COMPLETE', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('2026-06-01', 1350, 1200.0, 'COMPLETE', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('2026-07-01', 1100, 1180.0, 'COMPLETE', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('2026-08-01', 1250, 1220.0, 'COMPLETE', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('2026-09-01', 980, 1100.0, 'COMPLETE', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('2026-10-01', 400, 1050.0, 'INCOMPLETE_MONTH', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb');

-- PUBLISH: atomically moves staging → hotspots and sets run SUCCESS
-- This is the same mechanism the backend read filter depends on.
SELECT ops.publish(
    'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'::uuid,
    ARRAY['hotspots.cell_month_fact', 'hotspots.unlocated_month', 'hotspots.month_completeness']
);

-- A second, UNPUBLISHED staging run — backend must never return these rows.
INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count)
VALUES (
    'cccccccc-cccc-cccc-cccc-cccccccccccc',
    'nyc-collisions-h9gi',
    'https://data.cityofnewyork.us/resource/h9gi-nx95.json',
    'soda-json',
    'cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc',
    '2026-11-15T10:00:00Z',
    '2026-11-14',
    231000
);

INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at)
VALUES (
    'dddddddd-dddd-dddd-dddd-dddddddddddd',
    'collisions',
    'deadbeefdeadbeef',
    '4.0.5',
    '1.9.1',
    'collisions-v1',
    'h3-4.1.0/nyc-bbox-v1',
    9,
    'cccccccc-cccc-cccc-cccc-cccccccccccc',
    NULL,
    NULL,
    NULL,
    'RUNNING',
    '2026-11-15T10:05:00Z',
    NULL
);

-- These staging rows must NOT be visible through the API
INSERT INTO staging.cell_month_fact (cell_id, month, n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id) VALUES
    ('892a100d67bffff', '2026-10-01', 99, 99, 99, 99, 'dddddddd-dddd-dddd-dddd-dddddddddddd');
