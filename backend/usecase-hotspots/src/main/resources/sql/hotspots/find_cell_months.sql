SELECT
    f.cell_id,
    f.month,
    f.n_fatal,
    f.n_injury,
    f.n_no_injury,
    f.n_cyclist_hurt,
    f.run_id,
    pub.published_at,
    ss.data_as_of
FROM hotspots.cell_month_fact f
JOIN ops.published_run pub
    ON pub.table_name = 'hotspots.cell_month_fact'
   AND pub.run_id = f.run_id
JOIN ops.pipeline_run pr ON pr.run_id = f.run_id
JOIN ops.source_snapshot ss ON ss.snapshot_id = pr.snapshot_id
WHERE f.cell_id = :cellId
  AND f.month >= :from
  AND f.month <= :to
ORDER BY f.month ASC
