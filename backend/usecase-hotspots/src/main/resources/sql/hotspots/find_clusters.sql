-- Published clusters for one time window, largest first, with GeoJSON geometry.
SELECT
    cl.cluster_id,
    cl.time_window,
    cl.n_cells,
    ST_AsGeoJSON(cl.geom) AS geometry,
    cl.run_id,
    pub.published_at,
    ss.data_as_of
FROM hotspots.cluster cl
JOIN ops.published_run pub
    ON pub.table_name = 'hotspots.cluster'
   AND pub.run_id = cl.run_id
JOIN ops.pipeline_run pr    ON pr.run_id = cl.run_id
JOIN ops.source_snapshot ss ON ss.snapshot_id = pr.snapshot_id
WHERE cl.time_window = :timeWindow
ORDER BY cl.n_cells DESC, cl.cluster_id
