-- All published Gi* rows for one (time_window, variable) family, with the
-- cell's borough (nullable) for post-correction filtering and provenance.
-- No borough filter / limit here: correction needs the full set of tests.
SELECT
    g.cell_id,
    c.borough,
    g.z_score,
    g.p_value,
    g.run_id,
    pub.published_at,
    ss.data_as_of
FROM hotspots.cell_gistar g
JOIN ops.published_run pub
    ON pub.table_name = 'hotspots.cell_gistar'
   AND pub.run_id = g.run_id
JOIN ops.pipeline_run pr   ON pr.run_id = g.run_id
JOIN ops.source_snapshot ss ON ss.snapshot_id = pr.snapshot_id
JOIN ref.h3_cell c          ON c.cell_id = g.cell_id
WHERE g.time_window = :timeWindow
  AND g.variable = :variable
