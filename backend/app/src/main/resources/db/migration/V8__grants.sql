-- =============================================================
-- V8: Explicit grants for citypulse_writer and citypulse_reader.
--
-- Belt-and-suspenders: ALTER DEFAULT PRIVILEGES in V1 covers
-- objects created after that statement.  This file explicitly
-- grants on existing tables in case the execution order created
-- objects before the default-privilege rules took effect, and
-- also adds grants for sequences and functions.
-- =============================================================

-- ── Reader: SELECT on all tables in serving schemas ─────────────
GRANT SELECT ON ALL TABLES IN SCHEMA ref      TO citypulse_reader;
GRANT SELECT ON ALL TABLES IN SCHEMA ops      TO citypulse_reader;
GRANT SELECT ON ALL TABLES IN SCHEMA hotspots TO citypulse_reader;

-- ── Writer: SELECT on ref and hotspots (direct writes via staging/publish) ──
GRANT SELECT ON ALL TABLES IN SCHEMA ref      TO citypulse_writer;
GRANT SELECT ON ALL TABLES IN SCHEMA hotspots TO citypulse_writer;

-- Writer: full DML on staging (re-stated explicitly)
GRANT SELECT, INSERT, UPDATE, DELETE, TRUNCATE
    ON ALL TABLES IN SCHEMA staging TO citypulse_writer;

-- Writer: ops table grants (re-stated from V3 for clarity)
GRANT INSERT, UPDATE, SELECT ON ops.source_snapshot    TO citypulse_writer;
GRANT INSERT, UPDATE, SELECT ON ops.pipeline_run       TO citypulse_writer;
GRANT INSERT,          SELECT ON ops.pipeline_rejection TO citypulse_writer;
GRANT                  SELECT ON ops.published_run      TO citypulse_writer;
-- ops.publish EXECUTE is in V7; listed here for reference:
-- GRANT EXECUTE ON FUNCTION ops.publish(UUID, TEXT[]) TO citypulse_writer;

-- ── Sequences (none in hotspots-v1; covers future additions) ────
GRANT USAGE ON ALL SEQUENCES IN SCHEMA ref      TO citypulse_reader, citypulse_writer;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA ops      TO citypulse_reader, citypulse_writer;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA hotspots TO citypulse_reader, citypulse_writer;

-- ── Default privileges for future schemas ───────────────────────
-- Pre-authorise future use-case schemas (complaints, cyclist_risk)
-- so that adding them does not require a separate grant migration.
ALTER DEFAULT PRIVILEGES IN SCHEMA ref
    GRANT SELECT ON TABLES TO citypulse_reader, citypulse_writer;

ALTER DEFAULT PRIVILEGES IN SCHEMA hotspots
    GRANT SELECT ON TABLES TO citypulse_reader, citypulse_writer;

ALTER DEFAULT PRIVILEGES IN SCHEMA ops
    GRANT SELECT ON TABLES TO citypulse_reader;

ALTER DEFAULT PRIVILEGES IN SCHEMA staging
    GRANT SELECT, INSERT, UPDATE, DELETE, TRUNCATE ON TABLES TO citypulse_writer;

ALTER DEFAULT PRIVILEGES IN SCHEMA ref
    GRANT USAGE ON SEQUENCES TO citypulse_reader, citypulse_writer;
ALTER DEFAULT PRIVILEGES IN SCHEMA ops
    GRANT USAGE ON SEQUENCES TO citypulse_reader, citypulse_writer;
ALTER DEFAULT PRIVILEGES IN SCHEMA hotspots
    GRANT USAGE ON SEQUENCES TO citypulse_reader, citypulse_writer;
