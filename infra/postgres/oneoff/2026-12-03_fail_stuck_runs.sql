-- One-off (2026-12-03), NOT a migration: close runs left RUNNING by a bug.
--
-- Bug: pipeline_run(publish=()) wrote counts but never set a final status
-- (only ops.publish set SUCCESS), so every clean_collisions run stayed RUNNING.
-- Fixed in common/run.py on feature/data-week4-collisions-job. Two db-smoke-v1
-- runs from an older smoke version (committed run row, no rollback) are stuck too.
--
-- Marks them FAILED (not SUCCESS: nothing validated them at the time) with a note.
-- Filters: those method_versions only, still RUNNING, started > 15 min ago
-- (a live clean run takes ~5 min, so it is never touched). Safe to re-run.
--
-- Dry run (default, rolls back) / apply, from data-platform/:
--   set -a; . ../.env; set +a
--   docker compose -f ../docker-compose.yml exec -T postgis \
--     psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" [-v apply=1] \
--     < ../infra/postgres/oneoff/2026-12-03_fail_stuck_runs.sql

BEGIN;

UPDATE ops.pipeline_run
SET    status        = 'FAILED',
       finished_at   = now(),
       error_message = 'one-off 2026-12-03: never finalized (pipeline_run without publish '
                       'left runs RUNNING; fixed in run.py). Marked FAILED by '
                       'infra/postgres/oneoff/2026-12-03_fail_stuck_runs.sql; '
                       'lake output, if any, was written but never validated by a final status.'
WHERE  status = 'RUNNING'
  AND  method_version IN ('collisions-clean-v1', 'collisions-clean-v2', 'db-smoke-v1')
  AND  started_at < now() - interval '15 minutes'
RETURNING run_id, job, method_version, started_at;

\if :{?apply}
COMMIT;
\echo 'applied'
\else
ROLLBACK;
\echo 'dry run: rolled back (pass -v apply=1 to commit)'
\endif
