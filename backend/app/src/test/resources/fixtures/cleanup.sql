-- Truncate all tables in correct FK order for test teardown.
-- RESTART IDENTITY resets sequences; CASCADE handles FK dependencies.
TRUNCATE TABLE
    hotspots.cell_month_fact,
    hotspots.unlocated_month,
    hotspots.month_completeness,
    hotspots.cell_gistar,
    hotspots.cluster,
    hotspots.street_month_fact,
    hotspots.crash_point,
    staging.crash_point,
    staging.cell_month_fact,
    staging.unlocated_month,
    staging.month_completeness,
    staging.cell_gistar,
    staging.cluster,
    staging.street_month_fact,
    staging.nta,
    staging.h3_cell,
    ops.published_run,
    ops.pipeline_rejection,
    ops.pipeline_run,
    ops.source_snapshot,
    ref.h3_cell,
    ref.nta
CASCADE;
