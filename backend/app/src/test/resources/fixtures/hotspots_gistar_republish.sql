-- Second publish of hotspots.cell_gistar, loaded ON TOP OF hotspots_gistar_sample.sql.
-- A fresh run (a5a5…) re-stages last36m/n_fatal with a distinctive z-score (9.9)
-- and publishes it. ops.publish rewrites ops.published_run.run_id for
-- hotspots.cell_gistar, which is the cache key — so a read after this must show
-- the new value, proving the published-run-id cache invalidates on republish.

INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count)
VALUES (
    'a5a5a5a5-a5a5-a5a5-a5a5-a5a5a5a5a5a5',
    'nyc-collisions-h9gi', 'https://data.cityofnewyork.us/resource/h9gi-nx95.json', 'soda-json',
    'a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5',
    '2026-12-01T10:00:00Z', '2026-11-30', 232000);

INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at)
VALUES (
    'a6a6a6a6-a6a6-a6a6-a6a6-a6a6a6a6a6a6',
    'gistar', 'feedfacefeedface', '4.0.5', '1.9.1', 'gistar-v1', 'h3-4.1.1/nyc-bbox-v1', 9,
    'a5a5a5a5-a5a5-a5a5-a5a5-a5a5a5a5a5a5',
    232000, 232000, 0, 'RUNNING', '2026-12-01T11:00:00Z', NULL);

INSERT INTO staging.cell_gistar (cell_id, time_window, variable, z_score, p_value, run_id) VALUES
    ('892a100d67bffff', 'last36m', 'n_fatal', 9.9, 0.0005, 'a6a6a6a6-a6a6-a6a6-a6a6-a6a6a6a6a6a6'),
    ('892a100d677ffff', 'last36m', 'n_fatal', 2.8, 0.004,  'a6a6a6a6-a6a6-a6a6-a6a6-a6a6a6a6a6a6'),
    ('892a1072827ffff', 'last36m', 'n_fatal', 1.0, 0.20,   'a6a6a6a6-a6a6-a6a6-a6a6-a6a6a6a6a6a6'),
    ('892a1072823ffff', 'last36m', 'n_fatal', 0.5, 0.50,   'a6a6a6a6-a6a6-a6a6-a6a6-a6a6a6a6a6a6');

SELECT ops.publish(
    'a6a6a6a6-a6a6-a6a6-a6a6-a6a6a6a6a6a6'::uuid,
    ARRAY['hotspots.cell_gistar']
);
