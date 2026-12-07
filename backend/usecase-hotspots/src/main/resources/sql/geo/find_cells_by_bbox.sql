-- geom && ST_MakeEnvelope(...) uses the GiST index on ref.h3_cell(geom).
SELECT
    cell_id,
    nta_code,
    borough,
    grid_version,
    ST_AsGeoJSON(geom) AS geometry
FROM ref.h3_cell
WHERE geom && ST_MakeEnvelope(:minLon, :minLat, :maxLon, :maxLat, 4326)
ORDER BY cell_id
LIMIT :limit
