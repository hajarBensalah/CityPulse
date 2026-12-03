SELECT
    mc.month,
    mc.n_crashes,
    mc.baseline_median,
    mc.status
FROM hotspots.month_completeness mc
JOIN ops.published_run pub
    ON pub.table_name = 'hotspots.month_completeness'
   AND pub.run_id = mc.run_id
ORDER BY mc.month ASC
