-- =============================================================
-- V10: hotspots.crash_point — individual located crashes inside each H3 cell.
--
-- New objects only (contract hotspots-v1.3). One row per LOCATED crash that
-- maps to a cell in ref.h3_cell. Published by the `collisions` job in the SAME
-- ops.publish() call as the four fact tables (located crashes only), so the
-- per-cell/month crash_point count equals the cell_month_fact class totals.
--
-- This migration:
--   1. creates hotspots.crash_point + staging.crash_point,
--   2. indexes it ((cell_id, crash_date DESC) + GiST(geom)),
--   3. adds 'hotspots.crash_point' to ops.published_run's table_name CHECK,
--   4. grants it like the other hotspots tables,
--   5. re-creates ops.publish (V7/V9 untouched) to publish crash_point,
--      replacing whole months exactly like the other collisions facts.
-- =============================================================

-- 1. Target table --------------------------------------------------
CREATE TABLE hotspots.crash_point (
    collision_id   BIGINT                NOT NULL,
    cell_id        TEXT                  NOT NULL REFERENCES ref.h3_cell (cell_id),
    crash_date     DATE                  NOT NULL,
    crash_time     TIME,
    geom           GEOMETRY(Point, 4326) NOT NULL,
    severity       TEXT                  NOT NULL,
    n_killed       INTEGER               NOT NULL,
    n_injured      INTEGER               NOT NULL,
    n_ped_injured  INTEGER               NOT NULL,
    n_cyc_injured  INTEGER               NOT NULL,
    n_moto_injured INTEGER               NOT NULL,
    on_street      TEXT,
    cross_street   TEXT,
    factor_1       TEXT,
    vehicle_type_1 TEXT,
    run_id         UUID                  NOT NULL REFERENCES ops.pipeline_run (run_id),
    CONSTRAINT crash_point_pk        PRIMARY KEY (collision_id),
    CONSTRAINT crash_point_severity  CHECK (severity IN ('fatal', 'injury', 'no_injury')),
    CONSTRAINT crash_point_n_killed  CHECK (n_killed       >= 0),
    CONSTRAINT crash_point_n_injured CHECK (n_injured      >= 0),
    CONSTRAINT crash_point_n_ped     CHECK (n_ped_injured  >= 0),
    CONSTRAINT crash_point_n_cyc     CHECK (n_cyc_injured  >= 0),
    CONSTRAINT crash_point_n_moto    CHECK (n_moto_injured >= 0)
);

-- 2. Indexes -------------------------------------------------------
-- Newest-first history of one cell (the /cells/{id}/crashes query).
CREATE INDEX idx_crash_point_cell_date ON hotspots.crash_point (cell_id, crash_date DESC);
-- Spatial index (map / bbox use).
CREATE INDEX idx_crash_point_geom      ON hotspots.crash_point USING GIST (geom);

-- Staging mirror (UNLOGGED, no PK/FK/CHECK — validated inside ops.publish).
-- crash_time is written by Spark as an 'HH:mm:ss' string and bound untyped
-- (stringtype=unspecified), so Postgres casts it to TIME on insert, exactly as
-- geom (hex EWKB) and run_id (uuid) are cast elsewhere.
CREATE UNLOGGED TABLE staging.crash_point (
    collision_id   BIGINT,
    cell_id        TEXT,
    crash_date     DATE,
    crash_time     TIME,
    geom           GEOMETRY(Point, 4326),
    severity       TEXT,
    n_killed       INTEGER,
    n_injured      INTEGER,
    n_ped_injured  INTEGER,
    n_cyc_injured  INTEGER,
    n_moto_injured INTEGER,
    on_street      TEXT,
    cross_street   TEXT,
    factor_1       TEXT,
    vehicle_type_1 TEXT,
    run_id         UUID
);

-- 3. published_run CHECK: allow the new table ----------------------
ALTER TABLE ops.published_run DROP CONSTRAINT published_run_table;
ALTER TABLE ops.published_run ADD  CONSTRAINT published_run_table CHECK (table_name IN (
    'ref.nta', 'ref.h3_cell',
    'hotspots.cell_month_fact', 'hotspots.unlocated_month',
    'hotspots.month_completeness', 'hotspots.cell_gistar',
    'hotspots.cluster', 'hotspots.street_month_fact',
    'hotspots.crash_point'
));

-- 4. Grants (like the other hotspots / staging tables) -------------
GRANT SELECT ON hotspots.crash_point TO citypulse_reader, citypulse_writer;
GRANT SELECT, INSERT, UPDATE, DELETE, TRUNCATE ON staging.crash_point TO citypulse_writer;

-- 5. ops.publish: add crash_point (whole-month replace, like the facts) --------
CREATE OR REPLACE FUNCTION ops.publish(p_run_id UUID, p_tables TEXT[])
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public, ops, ref, hotspots, staging
AS $$
DECLARE
    v_tbl           TEXT;
    v_run           ops.pipeline_run%ROWTYPE;
    v_rejection_sum INTEGER;
    v_count         BIGINT;
BEGIN
    -- Step 1: Advisory lock per table so two concurrent publishes serialize.
    FOREACH v_tbl IN ARRAY p_tables LOOP
        PERFORM pg_advisory_xact_lock(hashtext(v_tbl)::bigint);
    END LOOP;

    -- Step 2: Validate the run.
    SELECT * INTO v_run
    FROM ops.pipeline_run
    WHERE run_id = p_run_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'run_id % not found in ops.pipeline_run', p_run_id;
    END IF;
    IF v_run.status <> 'RUNNING' THEN
        RAISE EXCEPTION 'run % has status %, expected RUNNING', p_run_id, v_run.status;
    END IF;

    -- Step 3: Row counts must be populated before publishing.
    IF v_run.rows_read IS NULL OR v_run.rows_valid IS NULL OR v_run.rows_rejected IS NULL THEN
        RAISE EXCEPTION
            'run % has NULL row counts; set rows_read/valid/rejected before calling publish()',
            p_run_id;
    END IF;

    SELECT COALESCE(SUM(n_rows), 0)
    INTO   v_rejection_sum
    FROM   ops.pipeline_rejection
    WHERE  run_id = p_run_id;

    IF v_rejection_sum <> v_run.rows_rejected THEN
        RAISE EXCEPTION
            'pipeline_rejection sum (%) != rows_rejected (%) for run %',
            v_rejection_sum, v_run.rows_rejected, p_run_id;
    END IF;

    -- Step 4: Publish each table.
    FOREACH v_tbl IN ARRAY p_tables LOOP

        -- 4a. Staging must have rows for this run.
        CASE v_tbl
            WHEN 'ref.nta'                      THEN SELECT COUNT(*) INTO v_count FROM staging.nta              WHERE run_id = p_run_id;
            WHEN 'ref.h3_cell'                  THEN SELECT COUNT(*) INTO v_count FROM staging.h3_cell          WHERE run_id = p_run_id;
            WHEN 'hotspots.cell_month_fact'     THEN SELECT COUNT(*) INTO v_count FROM staging.cell_month_fact  WHERE run_id = p_run_id;
            WHEN 'hotspots.unlocated_month'     THEN SELECT COUNT(*) INTO v_count FROM staging.unlocated_month  WHERE run_id = p_run_id;
            WHEN 'hotspots.month_completeness'  THEN SELECT COUNT(*) INTO v_count FROM staging.month_completeness WHERE run_id = p_run_id;
            WHEN 'hotspots.cell_gistar'         THEN SELECT COUNT(*) INTO v_count FROM staging.cell_gistar      WHERE run_id = p_run_id;
            WHEN 'hotspots.cluster'             THEN SELECT COUNT(*) INTO v_count FROM staging.cluster          WHERE run_id = p_run_id;
            WHEN 'hotspots.street_month_fact'   THEN SELECT COUNT(*) INTO v_count FROM staging.street_month_fact WHERE run_id = p_run_id;
            WHEN 'hotspots.crash_point'         THEN SELECT COUNT(*) INTO v_count FROM staging.crash_point      WHERE run_id = p_run_id;
            ELSE RAISE EXCEPTION 'Unknown table in publish(): %', v_tbl;
        END CASE;

        IF v_count = 0 THEN
            RAISE EXCEPTION 'staging has 0 rows for table % and run %', v_tbl, p_run_id;
        END IF;

        -- 4b. Replace data: strategy differs by table type.
        CASE v_tbl

            WHEN 'ref.nta' THEN
                INSERT INTO ref.nta (nta_code, nta_name, borough, geom)
                SELECT nta_code, nta_name, borough, geom
                FROM   staging.nta
                WHERE  run_id = p_run_id
                ON CONFLICT (nta_code) DO UPDATE
                    SET nta_name = EXCLUDED.nta_name,
                        borough  = EXCLUDED.borough,
                        geom     = EXCLUDED.geom;

            WHEN 'ref.h3_cell' THEN
                INSERT INTO ref.h3_cell (cell_id, resolution, geom, nta_code, borough, grid_version)
                SELECT cell_id, resolution, geom, nta_code, borough, grid_version
                FROM   staging.h3_cell
                WHERE  run_id = p_run_id
                ON CONFLICT (cell_id) DO UPDATE
                    SET resolution   = EXCLUDED.resolution,
                        geom         = EXCLUDED.geom,
                        nta_code     = EXCLUDED.nta_code,
                        borough      = EXCLUDED.borough,
                        grid_version = EXCLUDED.grid_version;

            WHEN 'hotspots.cell_month_fact' THEN
                DELETE FROM hotspots.cell_month_fact
                WHERE month IN (SELECT DISTINCT month FROM staging.cell_month_fact WHERE run_id = p_run_id);

                INSERT INTO hotspots.cell_month_fact
                    (cell_id, month, n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id)
                SELECT cell_id, month, n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id
                FROM   staging.cell_month_fact
                WHERE  run_id = p_run_id;

            WHEN 'hotspots.unlocated_month' THEN
                DELETE FROM hotspots.unlocated_month
                WHERE month IN (SELECT DISTINCT month FROM staging.unlocated_month WHERE run_id = p_run_id);

                INSERT INTO hotspots.unlocated_month
                    (borough, month, n_unlocated, n_total, run_id)
                SELECT borough, month, n_unlocated, n_total, run_id
                FROM   staging.unlocated_month
                WHERE  run_id = p_run_id;

            WHEN 'hotspots.month_completeness' THEN
                DELETE FROM hotspots.month_completeness
                WHERE month IN (SELECT DISTINCT month FROM staging.month_completeness WHERE run_id = p_run_id);

                INSERT INTO hotspots.month_completeness
                    (month, n_crashes, baseline_median, status, run_id)
                SELECT month, n_crashes, baseline_median, status, run_id
                FROM   staging.month_completeness
                WHERE  run_id = p_run_id;

            WHEN 'hotspots.cell_gistar' THEN
                DELETE FROM hotspots.cell_gistar
                WHERE time_window IN (SELECT DISTINCT time_window FROM staging.cell_gistar WHERE run_id = p_run_id);

                INSERT INTO hotspots.cell_gistar
                    (cell_id, time_window, variable, z_score, p_value, run_id)
                SELECT cell_id, time_window, variable, z_score, p_value, run_id
                FROM   staging.cell_gistar
                WHERE  run_id = p_run_id;

            WHEN 'hotspots.cluster' THEN
                DELETE FROM hotspots.cluster
                WHERE time_window IN (SELECT DISTINCT time_window FROM staging.cluster WHERE run_id = p_run_id);

                INSERT INTO hotspots.cluster
                    (cluster_id, time_window, variable, geom, n_cells, run_id)
                SELECT cluster_id, time_window, variable, geom, n_cells, run_id
                FROM   staging.cluster
                WHERE  run_id = p_run_id;

            WHEN 'hotspots.street_month_fact' THEN
                DELETE FROM hotspots.street_month_fact
                WHERE month IN (SELECT DISTINCT month FROM staging.street_month_fact WHERE run_id = p_run_id);

                INSERT INTO hotspots.street_month_fact
                    (location_key, month, location_type, borough,
                     on_street_name, cross_street_name,
                     n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id)
                SELECT location_key, month, location_type, borough,
                       on_street_name, cross_street_name,
                       n_fatal, n_injury, n_no_injury, n_cyclist_hurt, run_id
                FROM   staging.street_month_fact
                WHERE  run_id = p_run_id;

            -- crash_point: keyed by crash_date, replaced by whole month (same
            -- strategy as cell_month_fact) so a re-published month is idempotent
            -- and stays consistent with the facts published in the same call.
            WHEN 'hotspots.crash_point' THEN
                DELETE FROM hotspots.crash_point
                WHERE date_trunc('month', crash_date)::date IN (
                    SELECT DISTINCT date_trunc('month', crash_date)::date
                    FROM staging.crash_point WHERE run_id = p_run_id);

                INSERT INTO hotspots.crash_point
                    (collision_id, cell_id, crash_date, crash_time, geom, severity,
                     n_killed, n_injured, n_ped_injured, n_cyc_injured, n_moto_injured,
                     on_street, cross_street, factor_1, vehicle_type_1, run_id)
                SELECT collision_id, cell_id, crash_date, crash_time, geom, severity,
                       n_killed, n_injured, n_ped_injured, n_cyc_injured, n_moto_injured,
                       on_street, cross_street, factor_1, vehicle_type_1, run_id
                FROM   staging.crash_point
                WHERE  run_id = p_run_id;

        END CASE;

        -- Step 5: Remove published staging rows.
        CASE v_tbl
            WHEN 'ref.nta'                     THEN DELETE FROM staging.nta              WHERE run_id = p_run_id;
            WHEN 'ref.h3_cell'                 THEN DELETE FROM staging.h3_cell          WHERE run_id = p_run_id;
            WHEN 'hotspots.cell_month_fact'    THEN DELETE FROM staging.cell_month_fact  WHERE run_id = p_run_id;
            WHEN 'hotspots.unlocated_month'    THEN DELETE FROM staging.unlocated_month  WHERE run_id = p_run_id;
            WHEN 'hotspots.month_completeness' THEN DELETE FROM staging.month_completeness WHERE run_id = p_run_id;
            WHEN 'hotspots.cell_gistar'        THEN DELETE FROM staging.cell_gistar      WHERE run_id = p_run_id;
            WHEN 'hotspots.cluster'            THEN DELETE FROM staging.cluster          WHERE run_id = p_run_id;
            WHEN 'hotspots.street_month_fact'  THEN DELETE FROM staging.street_month_fact WHERE run_id = p_run_id;
            WHEN 'hotspots.crash_point'        THEN DELETE FROM staging.crash_point      WHERE run_id = p_run_id;
            ELSE NULL; -- already raised above
        END CASE;

        -- Step 6: Record which run is live for this table.
        INSERT INTO ops.published_run (table_name, run_id, published_at)
        VALUES (v_tbl, p_run_id, now())
        ON CONFLICT (table_name) DO UPDATE
            SET run_id       = EXCLUDED.run_id,
                published_at = EXCLUDED.published_at;

    END LOOP;

    -- Step 7: Mark the run as SUCCESS (only here, never by Spark directly).
    UPDATE ops.pipeline_run
    SET    status      = 'SUCCESS',
           finished_at = now()
    WHERE  run_id = p_run_id;

END;
$$;

REVOKE EXECUTE ON FUNCTION ops.publish(UUID, TEXT[]) FROM PUBLIC;
GRANT  EXECUTE ON FUNCTION ops.publish(UUID, TEXT[]) TO citypulse_writer;
