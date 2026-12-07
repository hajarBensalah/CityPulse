-- Every published crash point inside one cell, newest first. Uses the
-- idx_crash_point_cell_date index (cell_id, crash_date DESC). The published-run
-- JOIN guarantees only the live run's rows are returned; date/severity filtering
-- and the limit are applied in the application layer over the cached result.
SELECT
    cp.collision_id,
    cp.cell_id,
    cp.crash_date,
    cp.crash_time,
    ST_AsGeoJSON(cp.geom) AS geometry,
    cp.severity,
    cp.n_killed,
    cp.n_injured,
    cp.n_ped_injured,
    cp.n_cyc_injured,
    cp.n_moto_injured,
    cp.on_street,
    cp.cross_street,
    cp.factor_1,
    cp.vehicle_type_1,
    cp.run_id,
    pub.published_at,
    ss.data_as_of
FROM hotspots.crash_point cp
JOIN ops.published_run pub
    ON pub.table_name = 'hotspots.crash_point'
   AND pub.run_id = cp.run_id
JOIN ops.pipeline_run pr    ON pr.run_id = cp.run_id
JOIN ops.source_snapshot ss ON ss.snapshot_id = pr.snapshot_id
WHERE cp.cell_id = :cellId
ORDER BY cp.crash_date DESC, cp.crash_time DESC NULLS LAST, cp.collision_id DESC
