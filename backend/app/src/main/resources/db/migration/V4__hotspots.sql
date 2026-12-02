-- =============================================================
-- V4: Hotspot fact tables (Use Case 1).
-- All FKs: cell_id → ref.h3_cell, run_id → ops.pipeline_run.
-- All month columns: CHECK (month = date_trunc('month', month)::date).
-- No business weights or scoring — raw counts and Gi* outputs only.
-- =============================================================

-- Core fact table: crash counts per H3 cell per month. --------
-- Sparse: a row exists only when the cell had ≥ 1 crash that month.
CREATE TABLE hotspots.cell_month_fact (
    cell_id        TEXT    NOT NULL REFERENCES ref.h3_cell (cell_id),
    month          DATE    NOT NULL,
    n_fatal        INTEGER NOT NULL,
    n_injury       INTEGER NOT NULL,
    n_no_injury    INTEGER NOT NULL,
    n_cyclist_hurt INTEGER NOT NULL,
    run_id         UUID    NOT NULL REFERENCES ops.pipeline_run (run_id),
    CONSTRAINT cell_month_fact_pk          PRIMARY KEY (cell_id, month),
    CONSTRAINT cell_month_fact_month_first CHECK (month = date_trunc('month', month)::date),
    CONSTRAINT cell_month_fact_n_fatal     CHECK (n_fatal        >= 0),
    CONSTRAINT cell_month_fact_n_injury    CHECK (n_injury       >= 0),
    CONSTRAINT cell_month_fact_n_no_inj    CHECK (n_no_injury    >= 0),
    CONSTRAINT cell_month_fact_n_cyclist   CHECK (n_cyclist_hurt >= 0),
    CONSTRAINT cell_month_fact_nonzero     CHECK (n_fatal + n_injury + n_no_injury > 0)
);

-- Crashes that could not be placed on the H3 grid. -----------
CREATE TABLE hotspots.unlocated_month (
    borough     TEXT    NOT NULL,
    month       DATE    NOT NULL,
    n_unlocated INTEGER NOT NULL,
    n_total     INTEGER NOT NULL,
    run_id      UUID    NOT NULL REFERENCES ops.pipeline_run (run_id),
    CONSTRAINT unlocated_month_pk           PRIMARY KEY (borough, month),
    CONSTRAINT unlocated_month_borough      CHECK (borough IN (
        'MANHATTAN', 'BROOKLYN', 'QUEENS', 'BRONX', 'STATEN ISLAND', 'UNKNOWN'
    )),
    CONSTRAINT unlocated_month_month_first  CHECK (month = date_trunc('month', month)::date),
    CONSTRAINT unlocated_month_n_unlocated  CHECK (n_unlocated >= 0),
    CONSTRAINT unlocated_month_n_total      CHECK (n_total     >= 0),
    CONSTRAINT unlocated_month_subset       CHECK (n_unlocated <= n_total)
);

-- Flags months with apparent data gaps (e.g. the Jun–Oct 2026 freeze). --
CREATE TABLE hotspots.month_completeness (
    month           DATE          PRIMARY KEY,
    n_crashes       INTEGER       NOT NULL,
    baseline_median NUMERIC(10,1) NOT NULL,
    status          TEXT          NOT NULL,
    run_id          UUID          NOT NULL REFERENCES ops.pipeline_run (run_id),
    CONSTRAINT month_completeness_month_first CHECK (month = date_trunc('month', month)::date),
    CONSTRAINT month_completeness_n_crashes   CHECK (n_crashes       >= 0),
    CONSTRAINT month_completeness_baseline    CHECK (baseline_median >= 0),
    CONSTRAINT month_completeness_status      CHECK (status IN ('COMPLETE', 'INCOMPLETE_MONTH'))
);

-- Getis-Ord Gi* z-scores. Dense: one row per cell × window × variable. --
-- p_values are RAW (uncorrected). Correction is a backend business rule.
CREATE TABLE hotspots.cell_gistar (
    cell_id     TEXT             NOT NULL REFERENCES ref.h3_cell (cell_id),
    time_window TEXT             NOT NULL,
    variable    TEXT             NOT NULL,
    z_score     DOUBLE PRECISION NOT NULL,
    p_value     DOUBLE PRECISION NOT NULL,
    run_id      UUID             NOT NULL REFERENCES ops.pipeline_run (run_id),
    CONSTRAINT cell_gistar_pk       PRIMARY KEY (cell_id, time_window, variable),
    CONSTRAINT cell_gistar_window   CHECK (time_window IN ('last36m', '2023', '2024', '2025', '2026')),
    CONSTRAINT cell_gistar_variable CHECK (variable IN (
        'n_fatal', 'n_injury', 'n_no_injury', 'n_cyclist_hurt'
    )),
    CONSTRAINT cell_gistar_p_value  CHECK (p_value BETWEEN 0 AND 1)
);

-- Contiguous clusters of significant hotspot cells (DBSCAN output). --
CREATE TABLE hotspots.cluster (
    cluster_id  TEXT                                NOT NULL,
    time_window TEXT                                NOT NULL,
    geom        GEOMETRY(MultiPolygon, 4326) NOT NULL,
    n_cells     INTEGER                             NOT NULL,
    run_id      UUID                                NOT NULL REFERENCES ops.pipeline_run (run_id),
    CONSTRAINT cluster_pk       PRIMARY KEY (cluster_id, time_window),
    CONSTRAINT cluster_window   CHECK (time_window IN ('last36m', '2023', '2024', '2025', '2026')),
    CONSTRAINT cluster_n_cells  CHECK (n_cells > 0)
);

-- Crash counts aggregated by street-level location and month. --
CREATE TABLE hotspots.street_month_fact (
    location_key      TEXT    NOT NULL,
    month             DATE    NOT NULL,
    location_type     TEXT    NOT NULL,
    borough           TEXT    NOT NULL,
    on_street_name    TEXT,
    cross_street_name TEXT,
    n_fatal           INTEGER NOT NULL,
    n_injury          INTEGER NOT NULL,
    n_no_injury       INTEGER NOT NULL,
    n_cyclist_hurt    INTEGER NOT NULL,
    run_id            UUID    NOT NULL REFERENCES ops.pipeline_run (run_id),
    CONSTRAINT street_month_fact_pk           PRIMARY KEY (location_key, month),
    CONSTRAINT street_month_fact_location_key CHECK (location_key ~ '^[0-9a-f]{16}$'),
    CONSTRAINT street_month_fact_month_first  CHECK (month = date_trunc('month', month)::date),
    CONSTRAINT street_month_fact_loc_type     CHECK (location_type IN ('INTERSECTION', 'MIDBLOCK')),
    CONSTRAINT street_month_fact_borough      CHECK (borough IN (
        'MANHATTAN', 'BROOKLYN', 'QUEENS', 'BRONX', 'STATEN ISLAND', 'UNKNOWN'
    )),
    -- Intersections must have a cross street; midblocks may not.
    CONSTRAINT street_month_fact_cross_st     CHECK (
        location_type = 'MIDBLOCK' OR cross_street_name IS NOT NULL
    ),
    CONSTRAINT street_month_fact_n_fatal      CHECK (n_fatal        >= 0),
    CONSTRAINT street_month_fact_n_injury     CHECK (n_injury       >= 0),
    CONSTRAINT street_month_fact_n_no_inj     CHECK (n_no_injury    >= 0),
    CONSTRAINT street_month_fact_n_cyclist    CHECK (n_cyclist_hurt >= 0)
);
