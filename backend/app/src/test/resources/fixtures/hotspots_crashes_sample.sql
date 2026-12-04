-- Fixture for the per-cell crash endpoints (contract v1.3, hotspots.crash_point).
-- One published collisions run (bbbb) with cell_month_fact + crash_point +
-- cell_gistar, plus:
--   * a cell with no crashes (892a100d673ffff) for the empty-result path,
--   * a crash_point row under an UNPUBLISHED run (dddd) that must never surface.
-- Published via ops.publish() so the backend's published-run filter is exercised.
-- Invariant held on purpose: per (cell, month) count(crash_point) == the
-- cell_month_fact (n_fatal + n_injury + n_no_injury) total.

INSERT INTO ref.nta (nta_code, nta_name, borough, geom) VALUES
    ('BK0101', 'Williamsburg', 'BROOKLYN',
     ST_SetSRID(ST_GeomFromText('MULTIPOLYGON(((-73.96 40.71,-73.95 40.71,-73.95 40.72,-73.96 40.72,-73.96 40.71)))'), 4326));

INSERT INTO ref.h3_cell (cell_id, resolution, geom, nta_code, borough, grid_version) VALUES
    ('892a100d67bffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.961 40.711,-73.959 40.711,-73.959 40.713,-73.961 40.713,-73.961 40.711))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.1/nyc-bbox-v1'),
    ('892a100d677ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.962 40.712,-73.960 40.712,-73.960 40.714,-73.962 40.714,-73.962 40.712))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.1/nyc-bbox-v1'),
    ('892a100d673ffff', 9, ST_SetSRID(ST_GeomFromText('POLYGON((-73.963 40.713,-73.961 40.713,-73.961 40.715,-73.963 40.715,-73.963 40.713))'), 4326), 'BK0101', 'BROOKLYN', 'h3-4.1.1/nyc-bbox-v1');

INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count)
VALUES ('aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', 'nyc-collisions-h9gi',
        'https://data.cityofnewyork.us/resource/h9gi-nx95.json', 'soda-json',
        'abcdef1234567890abcdef1234567890abcdef1234567890abcdef1234567890',
        '2026-11-01T10:00:00Z', '2026-10-31', 230000);

INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at)
VALUES ('bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', 'collisions', 'deadbeefdeadbeef', '4.0.5', '1.9.1',
        'collisions-facts-v1', 'h3-4.1.1/nyc-bbox-v1', 9, 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa',
        230000, 229950, 50, 'RUNNING', '2026-11-01T10:05:00Z', NULL);

INSERT INTO ops.pipeline_rejection (run_id, reason, n_rows) VALUES
    ('bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', 'MISSING_ID', 30),
    ('bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', 'INVALID_DATE', 20);

-- cell_month_fact: totals match the crash_point counts below.
--   892a100d67bffff 2026-10: 1 fatal + 2 injury + 1 no_injury = 4 points
--   892a100d67bffff 2026-09: 0 fatal + 1 injury + 1 no_injury = 2 points
INSERT INTO staging.cell_month_fact (cell_id, month, n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id) VALUES
    ('892a100d67bffff', '2026-10-01', 1, 2, 1, 1, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('892a100d67bffff', '2026-09-01', 0, 1, 1, 0, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb');

-- crash_point: 6 located crashes for 892a100d67bffff (points inside its polygon).
INSERT INTO staging.crash_point
    (collision_id, cell_id, crash_date, crash_time, geom, severity,
     n_killed, n_injured, n_ped_injured, n_cyc_injured, n_moto_injured,
     on_street, cross_street, factor_1, vehicle_type_1, run_id) VALUES
    (4400001, '892a100d67bffff', '2026-10-01', '08:15:00', ST_SetSRID(ST_Point(-73.9601, 40.7118), 4326), 'fatal',
     1, 0, 0, 0, 0, 'ATLANTIC AVENUE', 'FLATBUSH AVENUE', 'Driver Inattention/Distraction', 'Sedan', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    (4400002, '892a100d67bffff', '2026-10-07', '18:45:00', ST_SetSRID(ST_Point(-73.9603, 40.7121), 4326), 'injury',
     0, 2, 0, 1, 1, 'ATLANTIC AVENUE', 'FLATBUSH AVENUE', 'Driver Inattention/Distraction', 'Sedan', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    (4400003, '892a100d67bffff', '2026-10-15', '12:00:00', ST_SetSRID(ST_Point(-73.9598, 40.7124), 4326), 'injury',
     0, 1, 1, 0, 0, 'BEDFORD AVENUE', NULL, 'Failure to Yield Right-of-Way', 'Taxi', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    (4400004, '892a100d67bffff', '2026-10-20', '23:30:00', ST_SetSRID(ST_Point(-73.9605, 40.7119), 4326), 'no_injury',
     0, 0, 0, 0, 0, 'ATLANTIC AVENUE', NULL, 'Unspecified', 'Box Truck', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    (4400005, '892a100d67bffff', '2026-09-05', '09:00:00', ST_SetSRID(ST_Point(-73.9602, 40.7122), 4326), 'injury',
     0, 1, 0, 0, 1, 'ATLANTIC AVENUE', 'BEDFORD AVENUE', 'Driver Inattention/Distraction', 'Sedan', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    (4400006, '892a100d67bffff', '2026-09-18', '14:20:00', ST_SetSRID(ST_Point(-73.9600, 40.7120), 4326), 'no_injury',
     0, 0, 0, 0, 0, 'BEDFORD AVENUE', NULL, 'Backing Unsafely', 'Bike', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb');

-- cell_gistar: family of 2 for window 2026 / n_fatal, so the summary Gi* block has
-- hasData=true and the main cell ranks #1 (z>0, BH-significant → hotspot).
INSERT INTO staging.cell_gistar (cell_id, time_window, variable, z_score, p_value, run_id) VALUES
    ('892a100d67bffff', '2026', 'n_fatal', 3.6, 0.000318, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'),
    ('892a100d677ffff', '2026', 'n_fatal', -0.8, 0.423711, 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb');

SELECT ops.publish(
    'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'::uuid,
    ARRAY['hotspots.cell_month_fact', 'hotspots.crash_point', 'hotspots.cell_gistar']
);

-- An UNPUBLISHED run with a crash_point row written straight into the target
-- (publish is never called for it). The published-run filter must hide it.
INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count)
VALUES ('cccccccc-cccc-cccc-cccc-cccccccccccc', 'nyc-collisions-h9gi',
        'https://data.cityofnewyork.us/resource/h9gi-nx95.json', 'soda-json',
        'cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc',
        '2026-11-15T10:00:00Z', '2026-11-14', 231000);

INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at)
VALUES ('dddddddd-dddd-dddd-dddd-dddddddddddd', 'collisions', 'deadbeefdeadbeef', '4.0.5', '1.9.1',
        'collisions-facts-v1', 'h3-4.1.1/nyc-bbox-v1', 9, 'cccccccc-cccc-cccc-cccc-cccccccccccc',
        NULL, NULL, NULL, 'RUNNING', '2026-11-15T10:05:00Z', NULL);

INSERT INTO hotspots.crash_point
    (collision_id, cell_id, crash_date, crash_time, geom, severity,
     n_killed, n_injured, n_ped_injured, n_cyc_injured, n_moto_injured,
     on_street, cross_street, factor_1, vehicle_type_1, run_id) VALUES
    (9999999, '892a100d67bffff', '2026-10-28', '03:03:00', ST_SetSRID(ST_Point(-73.9604, 40.7117), 4326), 'fatal',
     9, 9, 9, 9, 9, 'UNPUBLISHED STREET', NULL, 'SHOULD NOT APPEAR', 'Ghost', 'dddddddd-dddd-dddd-dddd-dddddddddddd');
