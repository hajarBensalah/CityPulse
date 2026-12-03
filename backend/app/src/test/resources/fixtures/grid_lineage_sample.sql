-- Grid-lineage fixture for GET /api/v1/platform/freshness (grid block).
--
-- Publishes ref.nta + ref.h3_cell through ops.publish() with a reference_geo
-- run, so ops.published_run gets rows for 'ref.nta' and 'ref.h3_cell' and the
-- freshness grid block can join them to ops.pipeline_run for grid_version /
-- h3_resolution. Designed to load ALONGSIDE hotspots_sample.sql: it uses a
-- distinct snapshot, run, NTA code (QN9999) and real res-9 cells, so nothing
-- collides with that fixture's rows.

INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count)
VALUES (
    'eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee',
    'nyc-reference-geo',
    'https://data.cityofnewyork.us/resource/nta-boundaries.geojson',
    'geojson',
    'eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee1',  -- 64 hex chars
    '2026-11-01T09:00:00Z',
    '2026-10-31',
    100
);

INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at)
VALUES (
    'ffffffff-ffff-ffff-ffff-ffffffffffff',
    'reference_geo',
    'cafebabecafebabe',
    '4.0.5',
    '1.9.1',
    'reference-geo-v1',
    'h3-4.1.1/nyc-bbox-v1',
    9,
    'eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee',
    100,
    100,
    0,
    'RUNNING',
    '2026-11-01T09:05:00Z',
    NULL
);

INSERT INTO staging.nta (nta_code, nta_name, borough, geom, run_id) VALUES
    ('QN9999', 'Astoria', 'QUEENS',
     ST_SetSRID(ST_GeomFromText(
       'MULTIPOLYGON(((-73.93 40.76,-73.91 40.76,-73.91 40.78,-73.93 40.78,-73.93 40.76)))'), 4326),
     'ffffffff-ffff-ffff-ffff-ffffffffffff');

INSERT INTO staging.h3_cell (cell_id, resolution, geom, nta_code, borough, grid_version, run_id)
SELECT c::text, 9, ST_SetSRID(h3_cell_to_boundary_geometry(c), 4326), 'QN9999', 'QUEENS',
       'h3-4.1.1/nyc-bbox-v1', 'ffffffff-ffff-ffff-ffff-ffffffffffff'
FROM h3_polygon_to_cells(ST_MakeEnvelope(-73.93, 40.76, -73.91, 40.78, 4326), 9) AS c;

-- Publish ref.nta before ref.h3_cell (the cells' nta_code FK references it).
SELECT ops.publish(
    'ffffffff-ffff-ffff-ffff-ffffffffffff'::uuid,
    ARRAY['ref.nta', 'ref.h3_cell']
);
