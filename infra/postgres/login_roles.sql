-- Idempotent per-environment login users (contract: never in a migration).
-- Run after `make migrate` (needs the citypulse_writer/reader group roles):
--   make db-roles
-- psql variables: writer, writer_pw, reader, reader_pw.
\set ON_ERROR_STOP on

SELECT format('CREATE ROLE %I LOGIN', :'writer')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'writer') \gexec
ALTER ROLE :"writer" LOGIN PASSWORD :'writer_pw';
GRANT citypulse_writer TO :"writer";

SELECT format('CREATE ROLE %I LOGIN', :'reader')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'reader') \gexec
ALTER ROLE :"reader" LOGIN PASSWORD :'reader_pw';
GRANT citypulse_reader TO :"reader";
