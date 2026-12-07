SELECT
    pub.run_id,
    pub.published_at,
    ss.data_as_of
FROM ops.published_run pub
JOIN ops.pipeline_run pr ON pr.run_id = pub.run_id
JOIN ops.source_snapshot ss ON ss.snapshot_id = pr.snapshot_id
WHERE pub.table_name = 'hotspots.cell_month_fact'
LIMIT 1
