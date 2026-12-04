-- Latest COMPLETE month in the published month_completeness, anchoring last36m
-- (contract v1.2 G2). Only the live published run is considered; an incomplete
-- (partly loaded) current month is excluded by the status filter.
SELECT max(mc.month) AS latest_complete
FROM hotspots.month_completeness mc
JOIN ops.published_run pub
    ON pub.table_name = 'hotspots.month_completeness'
   AND pub.run_id = mc.run_id
WHERE mc.status = 'COMPLETE'
