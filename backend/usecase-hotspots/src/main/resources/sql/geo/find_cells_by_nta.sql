SELECT
    cell_id,
    nta_code,
    borough,
    grid_version,
    ST_AsGeoJSON(geom) AS geometry
FROM ref.h3_cell
WHERE nta_code = :ntaCode
ORDER BY cell_id
LIMIT :limit
