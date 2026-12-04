-- A `collisions_clean`-style run that ends SUCCESS but publishes nothing
-- (contract v1.1, Decision 6 / changelog W4b: runs with publish=() end SUCCESS).
--
-- Designed to load ALONGSIDE hotspots_sample.sql. It reads a NEWER snapshot
-- than the published run (data_as_of 2026-11-30 vs the published 2026-10-31),
-- so a correct freshness report must still report the PUBLISHED snapshot's
-- dates, never this run's. Pipeline health, however, must still list this run.

INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count)
VALUES (
    '99999999-9999-9999-9999-999999999999',
    'nyc-collisions-h9gi',
    'https://data.cityofnewyork.us/resource/h9gi-nx95.json',
    'soda-json',
    '9999999999999999999999999999999999999999999999999999999999999999',
    '2026-12-01T10:00:00Z',
    '2026-11-30',
    232000
);

-- status = SUCCESS, finished_at set, counts complete — but no ops.publish()
-- call, so no ops.published_run row references this run.
INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at)
VALUES (
    '88888888-8888-8888-8888-888888888888',
    'collisions_clean',
    'deadbeefdeadbeef',
    '4.0.5',
    '1.9.1',
    'collisions-clean-v1',
    'h3-4.1.1/nyc-bbox-v1',
    9,
    '99999999-9999-9999-9999-999999999999',
    232000,
    232000,
    0,
    'SUCCESS',
    '2026-12-01T10:05:00Z',
    '2026-12-01T10:10:00Z'
);
