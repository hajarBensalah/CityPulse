-- Grid provenance for the published reference tables, newest first by table.
SELECT
    pub.table_name,
    pub.run_id,
    pub.published_at,
    pr.grid_version,
    pr.h3_resolution
FROM ops.published_run pub
JOIN ops.pipeline_run pr ON pr.run_id = pub.run_id
WHERE pub.table_name IN ('ref.nta', 'ref.h3_cell')
ORDER BY pub.table_name
