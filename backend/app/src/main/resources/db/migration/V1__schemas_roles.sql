-- =============================================================
-- V1: Extensions, schemas, group roles, and default privileges.
-- Flyway runs as the POSTGRES_USER which is a superuser, so
-- CREATE EXTENSION succeeds without additional grants.
-- =============================================================

-- Extensions -------------------------------------------------------
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS postgis_raster;  -- required by h3_postgis
CREATE EXTENSION IF NOT EXISTS h3;
CREATE EXTENSION IF NOT EXISTS h3_postgis;  -- requires postgis, postgis_raster, and h3
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Schemas ----------------------------------------------------------
CREATE SCHEMA IF NOT EXISTS ref;
CREATE SCHEMA IF NOT EXISTS ops;
CREATE SCHEMA IF NOT EXISTS staging;
CREATE SCHEMA IF NOT EXISTS hotspots;

-- Group roles (NOLOGIN).
-- Login users are created per-environment outside migrations.
-- Writer: Spark jobs and ingestion scripts.
-- Reader: Spring Boot backend.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'citypulse_writer') THEN
        CREATE ROLE citypulse_writer NOLOGIN;
    END IF;
END
$$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'citypulse_reader') THEN
        CREATE ROLE citypulse_reader NOLOGIN;
    END IF;
END
$$;

-- Schema-level USAGE -------------------------------------------
GRANT USAGE ON SCHEMA ref      TO citypulse_reader, citypulse_writer;
GRANT USAGE ON SCHEMA ops      TO citypulse_reader, citypulse_writer;
GRANT USAGE ON SCHEMA hotspots TO citypulse_reader, citypulse_writer;
GRANT USAGE ON SCHEMA staging  TO citypulse_writer;

-- Default privileges on future tables (applied to objects
-- created by the current owner going forward).
ALTER DEFAULT PRIVILEGES IN SCHEMA ref
    GRANT SELECT ON TABLES TO citypulse_reader, citypulse_writer;

ALTER DEFAULT PRIVILEGES IN SCHEMA hotspots
    GRANT SELECT ON TABLES TO citypulse_reader, citypulse_writer;

ALTER DEFAULT PRIVILEGES IN SCHEMA ops
    GRANT SELECT ON TABLES TO citypulse_reader;

-- ops writer-specific grants are added explicitly in V3.
ALTER DEFAULT PRIVILEGES IN SCHEMA staging
    GRANT SELECT, INSERT, UPDATE, DELETE, TRUNCATE ON TABLES TO citypulse_writer;
