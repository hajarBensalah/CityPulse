-- =============================================================
-- V5: Unlogged staging tables — Spark JDBC landing area.
-- Mirror each published table's columns (plus run_id on ref
-- tables that don't have it in the target). No PKs, no FKs,
-- no CHECKs. Validation happens inside ops.publish().
-- Not visible to citypulse_reader.
-- =============================================================

CREATE UNLOGGED TABLE staging.nta (
    nta_code TEXT,
    nta_name TEXT,
    borough  TEXT,
    geom     GEOMETRY(MultiPolygon, 4326),
    run_id   UUID
);

CREATE UNLOGGED TABLE staging.h3_cell (
    cell_id      TEXT,
    resolution   SMALLINT,
    geom         GEOMETRY(Polygon, 4326),
    nta_code     TEXT,
    borough      TEXT,
    grid_version TEXT,
    run_id       UUID
);

CREATE UNLOGGED TABLE staging.cell_month_fact (
    cell_id        TEXT,
    month          DATE,
    n_fatal        INTEGER,
    n_injury       INTEGER,
    n_no_injury    INTEGER,
    n_cyclist_hurt INTEGER,
    run_id         UUID
);

CREATE UNLOGGED TABLE staging.unlocated_month (
    borough     TEXT,
    month       DATE,
    n_unlocated INTEGER,
    n_total     INTEGER,
    run_id      UUID
);

CREATE UNLOGGED TABLE staging.month_completeness (
    month           DATE,
    n_crashes       INTEGER,
    baseline_median NUMERIC(10,1),
    status          TEXT,
    run_id          UUID
);

CREATE UNLOGGED TABLE staging.cell_gistar (
    cell_id     TEXT,
    time_window TEXT,
    variable    TEXT,
    z_score     DOUBLE PRECISION,
    p_value     DOUBLE PRECISION,
    run_id      UUID
);

CREATE UNLOGGED TABLE staging.cluster (
    cluster_id  TEXT,
    time_window TEXT,
    geom        GEOMETRY(MultiPolygon, 4326),
    n_cells     INTEGER,
    run_id      UUID
);

CREATE UNLOGGED TABLE staging.street_month_fact (
    location_key      TEXT,
    month             DATE,
    location_type     TEXT,
    borough           TEXT,
    on_street_name    TEXT,
    cross_street_name TEXT,
    n_fatal           INTEGER,
    n_injury          INTEGER,
    n_no_injury       INTEGER,
    n_cyclist_hurt    INTEGER,
    run_id            UUID
);
