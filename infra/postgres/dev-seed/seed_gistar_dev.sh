#!/usr/bin/env bash
# Seed the local dev database with the realistic Gi* fixture
# (hotspots.cell_gistar + hotspots.cluster) so the frontend has hotspot/cluster
# data to render while Spark's gistar/cluster jobs do not exist yet.
#
# It applies the SAME SQL the integration tests use
# (backend/app/src/test/resources/fixtures/hotspots_gistar_realistic.sql),
# published through ops.publish, so dev and test see identical data.
#
# Idempotent: it first removes the fixture's own fixed run_ids, then re-applies.
# It only ever touches the fixture's cell_gistar/cluster/run rows; real
# reference and collisions data are left untouched (ref inserts are ON CONFLICT
# DO NOTHING).
#
# Usage (from anywhere):
#   infra/postgres/dev-seed/seed_gistar_dev.sh
#   CONTAINER=citypulse-postgis infra/postgres/dev-seed/seed_gistar_dev.sh
#
# Reads POSTGRES_USER / POSTGRES_PASSWORD / POSTGRES_DB from the repo-root .env.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
FIXTURE="$REPO_ROOT/backend/app/src/test/resources/fixtures/hotspots_gistar_realistic.sql"
CONTAINER="${CONTAINER:-citypulse-postgis}"

# shellcheck disable=SC1091
set -a; . "$REPO_ROOT/.env"; set +a
DB="${POSTGRES_DB:-citypulse}"
USER="${POSTGRES_USER:-citypulse}"

psql() { docker exec -i -e PGPASSWORD="$POSTGRES_PASSWORD" "$CONTAINER" \
           psql -U "$USER" -d "$DB" -v ON_ERROR_STOP=1 "$@"; }

echo "Removing any previous Gi* seed (idempotent) ..."
psql -q <<'SQL'
DELETE FROM ops.published_run  WHERE run_id      IN ('b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1','b2b2b2b2-b2b2-b2b2-b2b2-b2b2b2b2b2b2');
DELETE FROM hotspots.cell_gistar WHERE run_id    IN ('b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1','b2b2b2b2-b2b2-b2b2-b2b2-b2b2b2b2b2b2');
DELETE FROM hotspots.cluster     WHERE run_id    IN ('b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1','b2b2b2b2-b2b2-b2b2-b2b2-b2b2b2b2b2b2');
DELETE FROM staging.cell_gistar  WHERE run_id    IN ('b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1','b2b2b2b2-b2b2-b2b2-b2b2-b2b2b2b2b2b2');
DELETE FROM staging.cluster      WHERE run_id    IN ('b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1','b2b2b2b2-b2b2-b2b2-b2b2-b2b2b2b2b2b2');
DELETE FROM ops.pipeline_run   WHERE run_id      IN ('b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1','b2b2b2b2-b2b2-b2b2-b2b2-b2b2b2b2b2b2');
DELETE FROM ops.source_snapshot WHERE snapshot_id IN ('b0b0b0b0-b0b0-b0b0-b0b0-b0b0b0b0b0b0','b3b3b3b3-b3b3-b3b3-b3b3-b3b3b3b3b3b3');
SQL

echo "Applying $FIXTURE ..."
psql -q < "$FIXTURE"

# A real gistar run reuses the collisions snapshot it read (contract: derived
# jobs share the collisions run's snapshot). On a dev DB that already has
# collisions published, repoint the seed's run at that snapshot and drop the
# fixture's placeholder, so /platform/freshness keeps the true collisions
# data_as_of instead of the fixture's. No-op if collisions is not published.
echo "Repointing the seed run at the live collisions snapshot (if any) ..."
psql -q <<'SQL'
DO $$
DECLARE coll_snap uuid;
BEGIN
  SELECT pr.snapshot_id INTO coll_snap
  FROM ops.published_run pub JOIN ops.pipeline_run pr ON pr.run_id = pub.run_id
  WHERE pub.table_name = 'hotspots.cell_month_fact';
  IF coll_snap IS NOT NULL THEN
    UPDATE ops.pipeline_run SET snapshot_id = coll_snap
      WHERE run_id IN ('b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1','b2b2b2b2-b2b2-b2b2-b2b2-b2b2b2b2b2b2');
    DELETE FROM ops.source_snapshot
      WHERE snapshot_id IN ('b0b0b0b0-b0b0-b0b0-b0b0-b0b0b0b0b0b0','b3b3b3b3-b3b3-b3b3-b3b3-b3b3b3b3b3b3');
  END IF;
END $$;
SQL

echo "Done. Published Gi* seed:"
psql -c "SELECT time_window, variable, count(*) AS cells
         FROM hotspots.cell_gistar GROUP BY 1,2 ORDER BY 1,2;" \
     -c "SELECT time_window, variable, cluster_id, n_cells
         FROM hotspots.cluster ORDER BY 1,2;"
