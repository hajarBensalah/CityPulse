-- =============================================================
-- V3: Operational metadata tables.
-- =============================================================

-- Tracks each downloaded dataset file. -------------------------
CREATE TABLE ops.source_snapshot (
    snapshot_id  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    source       TEXT NOT NULL,
    source_uri   TEXT NOT NULL,
    format       TEXT NOT NULL,
    checksum     TEXT NOT NULL,
    retrieved_at TIMESTAMPTZ NOT NULL,
    data_as_of   DATE,
    row_count    INTEGER NOT NULL,
    CONSTRAINT source_snapshot_format   CHECK (format IN ('csv', 'soda-json', 'geojson', 'shapefile')),
    CONSTRAINT source_snapshot_checksum CHECK (checksum ~ '^[0-9a-f]{64}$'),
    CONSTRAINT source_snapshot_rows     CHECK (row_count >= 0),
    UNIQUE (source, checksum)
);

-- One row per Spark job execution. -----------------------------
CREATE TABLE ops.pipeline_run (
    run_id         UUID PRIMARY KEY,
    job            TEXT NOT NULL,
    git_sha        TEXT NOT NULL,
    spark_version  TEXT NOT NULL,
    sedona_version TEXT NOT NULL,
    method_version TEXT NOT NULL,
    grid_version   TEXT NOT NULL,
    h3_resolution  SMALLINT NOT NULL,
    snapshot_id    UUID NOT NULL REFERENCES ops.source_snapshot (snapshot_id),
    rows_read      INTEGER,
    rows_valid     INTEGER,
    rows_rejected  INTEGER,
    status         TEXT NOT NULL,
    error_message  TEXT,
    started_at     TIMESTAMPTZ NOT NULL,
    finished_at    TIMESTAMPTZ,
    CONSTRAINT pipeline_run_status       CHECK (status IN ('RUNNING', 'SUCCESS', 'FAILED')),
    CONSTRAINT pipeline_run_h3res        CHECK (h3_resolution = 9),
    -- finished_at must be null iff status is RUNNING.
    CONSTRAINT pipeline_run_running_fin  CHECK ((status = 'RUNNING') = (finished_at IS NULL)),
    CONSTRAINT pipeline_run_fin_order    CHECK (finished_at IS NULL OR finished_at >= started_at),
    -- All three counts must be set before SUCCESS.
    CONSTRAINT pipeline_run_success_counts CHECK (
        status <> 'SUCCESS'
        OR (rows_read IS NOT NULL AND rows_valid IS NOT NULL AND rows_rejected IS NOT NULL)
    ),
    -- When set, counts must be consistent.
    CONSTRAINT pipeline_run_counts_sum CHECK (
        rows_read IS NULL
        OR rows_valid IS NULL
        OR rows_rejected IS NULL
        OR rows_valid + rows_rejected = rows_read
    ),
    CONSTRAINT pipeline_run_counts_nonneg CHECK (
        (rows_read    IS NULL OR rows_read    >= 0)
        AND (rows_valid   IS NULL OR rows_valid   >= 0)
        AND (rows_rejected IS NULL OR rows_rejected >= 0)
    )
);

-- Rejected rows per run, broken down by reason. ---------------
CREATE TABLE ops.pipeline_rejection (
    run_id UUID    NOT NULL REFERENCES ops.pipeline_run (run_id) ON DELETE CASCADE,
    reason TEXT    NOT NULL,
    n_rows INTEGER NOT NULL,
    CONSTRAINT pipeline_rejection_pk     PRIMARY KEY (run_id, reason),
    CONSTRAINT pipeline_rejection_reason CHECK (reason IN (
        'MISSING_ID', 'DUPLICATE_ID', 'INVALID_DATE',
        'NEGATIVE_COUNT', 'INCONSISTENT_INJURY_TOTAL', 'UNPARSEABLE_ROW'
    )),
    CONSTRAINT pipeline_rejection_rows   CHECK (n_rows > 0)
);

-- Which run is live for each published table. ------------------
-- Only ops.publish() may write here (SECURITY DEFINER).
CREATE TABLE ops.published_run (
    table_name   TEXT PRIMARY KEY,
    run_id       UUID NOT NULL REFERENCES ops.pipeline_run (run_id),
    published_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT published_run_table CHECK (table_name IN (
        'ref.nta', 'ref.h3_cell',
        'hotspots.cell_month_fact', 'hotspots.unlocated_month',
        'hotspots.month_completeness', 'hotspots.cell_gistar',
        'hotspots.cluster', 'hotspots.street_month_fact'
    ))
);

-- Writer-specific grants (beyond schema defaults in V1).
-- published_run is intentionally excluded: only ops.publish() writes it.
GRANT INSERT, UPDATE, SELECT ON ops.source_snapshot    TO citypulse_writer;
GRANT INSERT, UPDATE, SELECT ON ops.pipeline_run       TO citypulse_writer;
GRANT INSERT, SELECT         ON ops.pipeline_rejection TO citypulse_writer;
GRANT SELECT                 ON ops.published_run      TO citypulse_writer;
