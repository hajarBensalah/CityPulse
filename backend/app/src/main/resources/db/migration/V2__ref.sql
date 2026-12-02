-- =============================================================
-- V2: Reference / geographic tables.
-- Writer: Spark (reference_geo job, via staging + ops.publish).
-- Reader: Backend (spatial joins, map rendering).
-- =============================================================

CREATE TABLE ref.nta (
    nta_code TEXT PRIMARY KEY,
    nta_name TEXT NOT NULL,
    borough  TEXT NOT NULL,
    geom     GEOMETRY(MultiPolygon, 4326) NOT NULL,
    CONSTRAINT nta_borough CHECK (
        borough IN ('MANHATTAN', 'BROOKLYN', 'QUEENS', 'BRONX', 'STATEN ISLAND')
    )
);

-- Pre-computed H3 resolution-9 grid covering the NYC bounding box.
CREATE TABLE ref.h3_cell (
    cell_id      TEXT PRIMARY KEY,
    resolution   SMALLINT NOT NULL,
    geom         GEOMETRY(Polygon, 4326) NOT NULL,
    nta_code     TEXT REFERENCES ref.nta (nta_code),
    borough      TEXT,
    grid_version TEXT NOT NULL,
    CONSTRAINT h3_cell_id_format   CHECK (cell_id ~ '^[0-9a-f]{15}$'),
    CONSTRAINT h3_cell_resolution  CHECK (resolution = 9),
    -- nta_code and borough are both null (water / outside NTA) or both set.
    CONSTRAINT h3_cell_nta_borough CHECK ((nta_code IS NULL) = (borough IS NULL))
);
