-- When :simplify is 0 the stored geometry is returned unchanged (preserving
-- its MultiPolygon type); a positive tolerance applies Douglas-Peucker.
SELECT
    nta_code,
    nta_name,
    borough,
    ST_AsGeoJSON(
        CASE WHEN :simplify > 0
             THEN ST_SimplifyPreserveTopology(geom, :simplify)
             ELSE geom
        END
    ) AS geometry
FROM ref.nta
WHERE nta_code = :ntaCode
