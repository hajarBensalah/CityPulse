-- =============================================================
-- V8: Seed the bare H3 grid; restrict ops.publish to the writer.
-- =============================================================

-- Functions are EXECUTE-able by PUBLIC by default, so V7's GRANT alone
-- left ops.publish callable by citypulse_reader and every other role.
REVOKE EXECUTE ON FUNCTION ops.publish(UUID, TEXT[]) FROM PUBLIC;

-- The grid is a pure function of (bbox, resolution), not source data, so it is
-- seeded here rather than via a source snapshot. nta_code/borough stay NULL;
-- the reference_geo job fills them later through ops.publish's upsert.
-- Bbox = clean_collisions' NYC bbox (lat 40.49..40.92, lon -74.27..-73.68)
-- padded by 0.01° so edge cells whose centre lies just outside it still exist
-- (h3_polygon_to_cells keeps a cell only if its centre is inside the polygon).
INSERT INTO ref.h3_cell (cell_id, resolution, geom, grid_version)
SELECT c::text, 9, h3_cell_to_boundary_geometry(c), 'h3-4.1.0/nyc-bbox-v1'
FROM   h3_polygon_to_cells(ST_MakeEnvelope(-74.28, 40.48, -73.67, 40.93, 4326), 9) AS c
ON CONFLICT (cell_id) DO NOTHING;
