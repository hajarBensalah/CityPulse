"""Spark ↔ Postgres smoke test: JDBC write to staging + ops.publish round-trip.

Writes 3 synthetic rows to staging.cell_month_fact, creates a source_snapshot
and pipeline_run, calls ops.publish and checks the result. Proves the writer
role, JDBC driver and publish function all work end-to-end.

Everything except the Spark staging write happens in ONE psycopg2 transaction
that is always rolled back: publish's month-replace, ops.published_run and the
run/snapshot rows vanish, so real published data is never touched and the
writer role needs no DELETE on hotspots.* or ops.*. Only the committed staging
rows are deleted afterwards (writer owns DELETE on staging.*).

Needs ref.h3_cell populated: run `make reference-geo SNAPSHOT_ID=<nta snapshot>` first
(the reference_geo job owns the grid; migrations no longer seed it).

Usage:
    python -m citypulse_spark.jobs.db_smoke
"""

from __future__ import annotations

import sys
from datetime import date
from uuid import uuid4

from pyspark.sql import Row

from citypulse_spark.common.run import _get_db_conn
from citypulse_spark.common.session import get_spark, write_staging
from citypulse_spark.jobs.reference_geo import GRID_VERSION


def run() -> None:
    conn = _get_db_conn()
    run_id = str(uuid4())
    snapshot_id = str(uuid4())

    with conn.cursor() as cur:
        cur.execute("SELECT cell_id FROM ref.h3_cell ORDER BY cell_id LIMIT 2")
        cells = [r[0] for r in cur.fetchall()]
    if len(cells) < 2:
        conn.close()
        raise SystemExit("ref.h3_cell is empty: run `make reference-geo SNAPSHOT_ID=<uuid>` first.")

    spark = get_spark("citypulse-db-smoke")
    try:
        # now() everywhere: publish stamps finished_at with now() (txn start), so a
        # client-clock started_at would break pipeline_run_fin_order.
        with conn.cursor() as cur:
            cur.execute(
                """INSERT INTO ops.source_snapshot
                   (snapshot_id, source, source_uri, format, checksum, retrieved_at, row_count)
                   VALUES (%s, 'db-smoke-test', 'synthetic://db-smoke', 'csv', %s, now(), 3)""",
                (snapshot_id, uuid4().hex * 2),
            )
            cur.execute(
                """INSERT INTO ops.pipeline_run
                   (run_id, job, git_sha, spark_version, sedona_version,
                    method_version, grid_version, h3_resolution,
                    snapshot_id, status, started_at)
                   VALUES (%s, 'collisions', 'smoke-test', %s, '1.9.1', 'db-smoke-v1',
                           %s, 9, %s, 'RUNNING', now())""",
                (run_id, spark.version, GRID_VERSION, snapshot_id),
            )

        # Separate (Spark) connection, committed: staging has no FKs, so it
        # doesn't need the still-uncommitted run row above.
        rows = [
            Row(cell_id=cells[0], month=date(2026, 1, 1),
                n_fatal=1, n_injury=2, n_no_injury=3, n_cyclist_hurt=0, run_id=run_id),
            Row(cell_id=cells[0], month=date(2026, 2, 1),
                n_fatal=0, n_injury=1, n_no_injury=5, n_cyclist_hurt=1, run_id=run_id),
            Row(cell_id=cells[1], month=date(2026, 1, 1),
                n_fatal=0, n_injury=0, n_no_injury=1, n_cyclist_hurt=0, run_id=run_id),
        ]
        write_staging(spark.createDataFrame(rows), "cell_month_fact")
        print("JDBC write to staging.cell_month_fact: OK (3 rows)", file=sys.stderr)

        with conn.cursor() as cur:
            cur.execute(
                """UPDATE ops.pipeline_run
                   SET rows_read = 3, rows_valid = 3, rows_rejected = 0
                   WHERE run_id = %s""",
                (run_id,),
            )
            cur.execute("SELECT ops.publish(%s, %s)", (run_id, ["hotspots.cell_month_fact"]))
            print("ops.publish: OK", file=sys.stderr)

            cur.execute(
                "SELECT count(*) FROM hotspots.cell_month_fact WHERE run_id = %s", (run_id,)
            )
            count = cur.fetchone()[0]
            cur.execute("SELECT status FROM ops.pipeline_run WHERE run_id = %s", (run_id,))
            status = cur.fetchone()[0]
        if count != 3:
            raise RuntimeError(f"Expected 3 rows in hotspots.cell_month_fact, got {count}")
        if status != "SUCCESS":
            raise RuntimeError(f"Expected SUCCESS, got {status}")

        print("Verification: 3 rows in hotspots.cell_month_fact, status=SUCCESS", file=sys.stderr)
        print("DB smoke test PASSED.", file=sys.stderr)

    finally:
        # Undo publish + ops rows; also clears any aborted-transaction state.
        conn.rollback()
        try:
            with conn.cursor() as cur:
                cur.execute("DELETE FROM staging.cell_month_fact WHERE run_id = %s", (run_id,))
            conn.commit()
            print("Cleanup: rolled back publish, removed staging rows.", file=sys.stderr)
        except Exception as exc:
            # Don't let cleanup mask the real failure.
            print(f"WARN: staging cleanup failed for run {run_id}: {exc}", file=sys.stderr)
        finally:
            conn.close()
            spark.stop()


if __name__ == "__main__":
    run()
