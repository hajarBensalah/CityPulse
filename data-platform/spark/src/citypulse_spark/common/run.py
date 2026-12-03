"""Pipeline run lifecycle: insert RUNNING, collect rejections, finalize on exit."""

from __future__ import annotations

import os
import subprocess
import sys
import traceback
from collections import defaultdict
from contextlib import contextmanager
from importlib.metadata import version as pkg_version
from uuid import UUID, uuid4

import psycopg2


def _get_db_conn():
    return psycopg2.connect(
        host=os.environ.get("PGHOST", "localhost"),
        port=int(os.environ.get("PGPORT", "5433")),
        dbname=os.environ.get("PGDATABASE", "citypulse"),
        user=os.environ.get("PGUSER", "citypulse_writer"),
        password=os.environ["PGPASSWORD"],
    )


def _git_sha() -> str:
    try:
        return (
            subprocess.check_output(
                ["git", "rev-parse", "HEAD"], stderr=subprocess.DEVNULL
            )
            .decode()
            .strip()
        )
    except Exception:
        return "unknown"


class PipelineRun:
    """Tracks a single pipeline run's metadata and rejection counts."""

    def __init__(self, run_id: UUID, conn):
        self.run_id = run_id
        self._conn = conn
        self._rejections: dict[str, int] = defaultdict(int)
        self.rows_read: int | None = None
        self.rows_valid: int | None = None

    def reject(self, reason: str, count: int = 1) -> None:
        self._rejections[reason] += count

    @property
    def rows_rejected(self) -> int:
        return sum(self._rejections.values())

    @property
    def rejections(self) -> dict[str, int]:
        return dict(self._rejections)


@contextmanager
def pipeline_run(
    job: str,
    snapshot_id: str | UUID,
    method_version: str,
    grid_version: str,  # pass reference_geo.GRID_VERSION: the grid in force at run time
    h3_resolution: int = 9,
    publish: tuple[str, ...] = (),
):
    """Context manager that brackets a pipeline run with ops metadata.

    Inserts ops.pipeline_run as RUNNING on entry. On normal exit, writes
    rows_read/valid/rejected and the rejection breakdown. On exception,
    sets status=FAILED with the error message. A run that publishes gets
    SUCCESS from ops.publish(); a run with publish=() (e.g. clean, which only
    writes the lake) is set to SUCCESS here, in the same transaction as its counts.

    Yields a PipelineRun object. The caller must set .rows_read and .rows_valid
    before exiting the block.

    If `publish` names target tables, ops.publish(run_id, publish) runs in the
    same transaction as the counts, so a failed publish marks the run FAILED.
    """
    run_id = uuid4()
    conn = _get_db_conn()
    run = PipelineRun(run_id, conn)

    try:
        with conn.cursor() as cur:
            cur.execute(
                """INSERT INTO ops.pipeline_run
                   (run_id, job, git_sha, spark_version, sedona_version,
                    method_version, grid_version, h3_resolution,
                    snapshot_id, status, started_at)
                   VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, 'RUNNING', now())""",
                (
                    str(run_id),
                    job,
                    _git_sha(),
                    _spark_version(),
                    _sedona_version(),
                    method_version,
                    grid_version,
                    h3_resolution,
                    str(snapshot_id),
                ),
            )
        conn.commit()

        yield run

        # Normal exit — write counts and rejections
        with conn.cursor() as cur:
            cur.execute(
                """UPDATE ops.pipeline_run
                   SET rows_read = %s, rows_valid = %s, rows_rejected = %s
                   WHERE run_id = %s""",
                (run.rows_read, run.rows_valid, run.rows_rejected, str(run_id)),
            )
            for reason, n_rows in run.rejections.items():
                if n_rows > 0:
                    cur.execute(
                        """INSERT INTO ops.pipeline_rejection (run_id, reason, n_rows)
                           VALUES (%s, %s, %s)""",
                        (str(run_id), reason, n_rows),
                    )
            if publish:
                cur.execute("SELECT ops.publish(%s, %s)", (str(run_id), list(publish)))
            else:
                cur.execute(
                    """UPDATE ops.pipeline_run SET status = 'SUCCESS', finished_at = now()
                       WHERE run_id = %s""",
                    (str(run_id),),
                )
        conn.commit()

    except BaseException as exc:  # incl. KeyboardInterrupt: never leave the run RUNNING
        error_msg = f"{type(exc).__name__}: {exc}\n{traceback.format_exc()[-500:]}"
        try:
            conn.rollback()  # a failed statement aborts the txn; the UPDATE needs a fresh one
            with conn.cursor() as cur:
                cur.execute(
                    """UPDATE ops.pipeline_run
                       SET status = 'FAILED', finished_at = now(), error_message = %s
                       WHERE run_id = %s""",
                    (error_msg, str(run_id)),
                )
            conn.commit()
        except Exception as mark_exc:
            # Don't mask the root cause; just say the run row may still read RUNNING.
            print(f"WARN: could not mark run {run_id} FAILED: {mark_exc}", file=sys.stderr)
        raise
    finally:
        conn.close()


def _spark_version() -> str:
    try:
        return pkg_version("pyspark")
    except Exception:
        return "unknown"


def _sedona_version() -> str:
    try:
        return pkg_version("apache-sedona")
    except Exception:
        return "unknown"
