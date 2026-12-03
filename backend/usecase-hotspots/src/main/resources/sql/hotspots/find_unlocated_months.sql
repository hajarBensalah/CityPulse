SELECT
    u.borough,
    u.month,
    u.n_unlocated,
    u.n_total
FROM hotspots.unlocated_month u
JOIN ops.published_run pub
    ON pub.table_name = 'hotspots.unlocated_month'
   AND pub.run_id = u.run_id
WHERE (:borough::text IS NULL OR u.borough = :borough)
ORDER BY u.month ASC, u.borough ASC
