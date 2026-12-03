-- =============================================================
-- V9: Restrict ops.publish to the writer; clusters become per-variable.
--
-- 1. Functions are EXECUTE-able by PUBLIC by default, so V7's GRANT alone
--    left ops.publish callable by citypulse_reader and every other role.
-- 2. hotspots.cluster / staging.cluster gain `variable` (same list as
--    cell_gistar); PK becomes (cluster_id, time_window, variable).
--    staging.cluster stays constraint-free like every staging table (V5);
--    the target's NOT NULL/CHECK/PK validate rows inside ops.publish.
-- 3. ops.publish re-created (V7 untouched) only to copy `variable` when
--    publishing clusters. Replace key stays time_window (contract v1.1).
-- The H3 grid is NOT seeded here: the reference_geo Spark job owns it.
-- =============================================================

-- NOT NULL column without default: only safe on empty tables, so refuse otherwise.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM hotspots.cluster) OR EXISTS (SELECT 1 FROM staging.cluster) THEN
        RAISE EXCEPTION 'V9: hotspots.cluster and staging.cluster must be empty before adding cluster.variable';
    END IF;
END
$$;

ALTER TABLE hotspots.cluster
    ADD COLUMN variable TEXT NOT NULL,
    ADD CONSTRAINT cluster_variable
        CHECK (variable IN ('n_fatal', 'n_injury', 'n_no_injury', 'n_cyclist_hurt'));
ALTER TABLE hotspots.cluster DROP CONSTRAINT cluster_pk;
ALTER TABLE hotspots.cluster
    ADD CONSTRAINT cluster_pk PRIMARY KEY (cluster_id, time_window, variable);

ALTER TABLE staging.cluster ADD COLUMN variable TEXT;

CREATE OR REPLACE FUNCTION ops.publish(p_run_id UUID, p_tables TEXT[])
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
-- Fixed search_path prevents search-path injection.
SET search_path = pg_catalog, public, ops, ref, hotspots, staging
AS $$
DECLARE
    v_tbl           TEXT;
    v_run           ops.pipeline_run%ROWTYPE;
    v_rejection_sum INTEGER;
    v_count         BIGINT;
BEGIN
    -- Step 1: Advisory lock per table so two concurrent publishes of the
    -- same table serialize rather than interleave.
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
            ELSE RAISE EXCEPTION 'Unknown table in publish(): %', v_tbl;
        END CASE;

        IF v_count = 0 THEN
            RAISE EXCEPTION 'staging has 0 rows for table % and run %', v_tbl, p_run_id;
        END IF;

        -- 4b. Replace data: strategy differs by table type.
        CASE v_tbl

            -- ref tables: upsert (never delete, facts reference these rows).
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

            -- Fact tables keyed by month: delete the months this run covers, then insert.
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

            -- Gi* and cluster: keyed by time_window.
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
