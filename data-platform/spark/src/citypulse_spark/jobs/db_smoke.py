"""Spark ↔ Postgres smoke test: JDBC write to staging + ops.publish round-trip.

Writes 3 synthetic rows to staging.cell_month_fact, creates a pipeline_run,
calls ops.publish, then cleans up. Proves the writer role, JDBC driver,
and publish function all work end-to-end.

Usage:
    python -m citypulse_spark.jobs.db_smoke
"""

from __future__ import annotations

import os
import sys
from datetime import UTC, date, datetime
from uuid import uuid4

import psycopg2
from pyspark.sql import Row

from citypulse_spark.common.session import get_spark

JDBC_URL = "jdbc:postgresql://{host}:{port}/{db}".format(
    host=os.environ.get("PGHOST", "localhost"),
    port=os.environ.get("PGPORT", "5433"),
    db=os.environ.get("PGDATABASE", "citypulse"),
)
JDBC_PROPS = {
    "user": os.environ.get("PGUSER", "citypulse_writer"),
    "password": os.environ.get("PGPASSWORD", ""),
    "driver": "org.postgresql.Driver",
    "stringtype": "unspecified",
}


def _get_db_conn():
    return psycopg2.connect(
        host=os.environ.get("PGHOST", "localhost"),
        port=int(os.environ.get("PGPORT", "5433")),
        dbname=os.environ.get("PGDATABASE", "citypulse"),
        user=os.environ.get("PGUSER", "citypulse_writer"),
        password=os.environ["PGPASSWORD"],
    )


def run() -> None:
    spark = get_spark("citypulse-db-smoke")
    conn = _get_db_conn()
    run_id = str(uuid4())
    snapshot_id = str(uuid4())

    try:
        # 1. Create a fake source snapshot
        with conn.cursor() as cur:
            cur.execute(
                """INSERT INTO ops.source_snapshot
                   (snapshot_id, source, source_uri, format, checksum, retrieved_at, row_count)
                   VALUES (%s, %s, %s, %s, %s, %s, %s)""",
                (
                    snapshot_id,
                    "db-smoke-test",
                    "synthetic://db-smoke",
                    "csv",
                    uuid4().hex * 2,
                    datetime.now(UTC),
                    3,
                ),
            )
        conn.commit()

        # 2. Create pipeline_run as RUNNING
        with conn.cursor() as cur:
            cur.execute(
                """INSERT INTO ops.pipeline_run
                   (run_id, job, git_sha, spark_version, sedona_version,
                    method_version, grid_version, h3_resolution,
                    snapshot_id, status, started_at)
                   VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, 'RUNNING', %s)""",
                (
                    run_id, "collisions", "smoke-test", spark.version,
                    "1.9.1", "db-smoke-v1", "h3-4.1.0/nyc-bbox-v1", 9,
                    snapshot_id, datetime.now(UTC),
                ),
            )
        conn.commit()

        # 3. Write 3 rows to staging.cell_month_fact via JDBC
        rows = [
            Row(
                cell_id="892a100d2cbffff",
                month=date(2026, 1, 1),
                n_fatal=1, n_injury=2, n_no_injury=3, n_cyclist_hurt=0,
                run_id=run_id,
            ),
            Row(
                cell_id="892a100d2cbffff",
                month=date(2026, 2, 1),
                n_fatal=0, n_injury=1, n_no_injury=5, n_cyclist_hurt=1,
                run_id=run_id,
            ),
            Row(
                cell_id="892a100d67bffff",
                month=date(2026, 1, 1),
                n_fatal=0, n_injury=0, n_no_injury=1, n_cyclist_hurt=0,
                run_id=run_id,
            ),
        ]
        df = spark.createDataFrame(rows)
        df.write.jdbc(
            url=JDBC_URL,
            table="staging.cell_month_fact",
            mode="append",
            properties=JDBC_PROPS,
        )
        print("JDBC write to staging.cell_month_fact: OK (3 rows)", file=sys.stderr)

        # 4. Set run counts (no rejections)
        with conn.cursor() as cur:
            cur.execute(
                """UPDATE ops.pipeline_run
                   SET rows_read = 3, rows_valid = 3, rows_rejected = 0
                   WHERE run_id = %s""",
                (run_id,),
            )
        conn.commit()

        # 5. Call ops.publish
        with conn.cursor() as cur:
            cur.execute(
                "SELECT ops.publish(%s, %s)",
                (run_id, ["hotspots.cell_month_fact"]),
            )
        conn.commit()
        print("ops.publish: OK", file=sys.stderr)

        # 6. Verify data landed
        with conn.cursor() as cur:
            cur.execute(
                "SELECT count(*) FROM hotspots.cell_month_fact WHERE run_id = %s",
                (run_id,),
            )
            count = cur.fetchone()[0]
            assert count == 3, f"Expected 3 rows in hotspots.cell_month_fact, got {count}"

            cur.execute(
                "SELECT status FROM ops.pipeline_run WHERE run_id = %s",
                (run_id,),
            )
            status = cur.fetchone()[0]
            assert status == "SUCCESS", f"Expected SUCCESS, got {status}"

        print("Verification: 3 rows in hotspots.cell_month_fact, status=SUCCESS", file=sys.stderr)
        print("DB smoke test PASSED.", file=sys.stderr)

    finally:
        # Cleanup: rollback any failed transaction first, then remove test data
        conn.rollback()
        with conn.cursor() as cur:
            cur.execute(
                "DELETE FROM staging.cell_month_fact WHERE run_id = %s", (run_id,)
            )
            cur.execute(
                "DELETE FROM hotspots.cell_month_fact WHERE run_id = %s", (run_id,)
            )
            cur.execute(
                "DELETE FROM ops.published_run WHERE run_id = %s", (run_id,)
            )
            cur.execute(
                "DELETE FROM ops.pipeline_run WHERE run_id = %s", (run_id,)
            )
            cur.execute(
                "DELETE FROM ops.source_snapshot WHERE snapshot_id = %s", (snapshot_id,)
            )
        conn.commit()
        conn.close()
        spark.stop()
        print("Cleanup: removed smoke test data.", file=sys.stderr)


if __name__ == "__main__":
    run()