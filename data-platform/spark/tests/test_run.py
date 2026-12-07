"""Tests for the pipeline_run context manager: mocked DB, plus one `db` test on PostGIS."""

from __future__ import annotations

import os
from unittest.mock import MagicMock, patch
from uuid import uuid4

import pytest

from citypulse_spark.jobs.reference_geo import GRID_VERSION


def _mock_conn():
    conn = MagicMock()
    cursor = MagicMock()
    conn.cursor.return_value.__enter__ = MagicMock(return_value=cursor)
    conn.cursor.return_value.__exit__ = MagicMock(return_value=False)
    return conn, cursor


class TestPipelineRunFailed:
    """An exception inside pipeline_run should set status=FAILED with error_message."""

    def test_exception_sets_failed(self):
        mock_conn, mock_cursor = _mock_conn()

        with patch(
            "citypulse_spark.common.run._get_db_conn", return_value=mock_conn
        ), patch(
            "citypulse_spark.common.run._git_sha", return_value="abc123"
        ), pytest.raises(ValueError, match="boom"):
            from citypulse_spark.common.run import pipeline_run

            with pipeline_run(
                job="test-job",
                snapshot_id="00000000-0000-0000-0000-000000000000",
                method_version="test-v1",
                grid_version=GRID_VERSION,
            ):
                raise ValueError("boom")

        # The FAILED update should have been called
        update_calls = [
            c for c in mock_cursor.execute.call_args_list
            if "FAILED" in str(c)
        ]
        assert len(update_calls) == 1, "Expected one FAILED update call"
        args = update_calls[0]
        assert "FAILED" in str(args)
        assert "boom" in str(args)
        # The aborted txn must be rolled back before the FAILED update runs
        assert mock_conn.rollback.called


class TestPipelineRunNormal:
    """Normal exit writes counts and rejections."""

    def test_normal_exit_writes_counts(self):
        mock_conn, mock_cursor = _mock_conn()

        with patch(
            "citypulse_spark.common.run._get_db_conn", return_value=mock_conn
        ), patch(
            "citypulse_spark.common.run._git_sha", return_value="abc123"
        ):
            from citypulse_spark.common.run import pipeline_run

            with pipeline_run(
                job="test-job",
                snapshot_id="00000000-0000-0000-0000-000000000000",
                method_version="test-v1",
                grid_version=GRID_VERSION,
            ) as run:
                run.rows_read = 100
                run.rows_valid = 95
                run.reject("DUPLICATE_ID", 3)
                run.reject("INVALID_DATE", 2)

        assert run.rows_rejected == 5

        # Check that counts were written
        update_calls = [
            c for c in mock_cursor.execute.call_args_list
            if "rows_read" in str(c) and "rows_valid" in str(c)
        ]
        assert len(update_calls) >= 1

        # Check rejection inserts
        rejection_calls = [
            c for c in mock_cursor.execute.call_args_list
            if "pipeline_rejection" in str(c) and "INSERT" in str(c)
        ]
        assert len(rejection_calls) == 2


class TestPipelineRunRejections:
    """Rejection tracking accumulates correctly."""

    def test_rejection_accumulation(self):
        mock_conn, mock_cursor = _mock_conn()

        with patch(
            "citypulse_spark.common.run._get_db_conn", return_value=mock_conn
        ), patch(
            "citypulse_spark.common.run._git_sha", return_value="abc123"
        ):
            from citypulse_spark.common.run import pipeline_run

            with pipeline_run(
                job="test-job",
                snapshot_id="00000000-0000-0000-0000-000000000000",
                method_version="test-v1",
                grid_version=GRID_VERSION,
            ) as run:
                run.reject("DUPLICATE_ID", 5)
                run.reject("DUPLICATE_ID", 3)
                run.reject("NEGATIVE_COUNT", 1)
                run.rows_read = 100
                run.rows_valid = 91

        assert run.rejections == {"DUPLICATE_ID": 8, "NEGATIVE_COUNT": 1}
        assert run.rows_rejected == 9


def _sql(mock_cursor):
    return [str(c) for c in mock_cursor.execute.call_args_list]


class TestPipelineRunFinalStatus:
    """publish=() ends SUCCESS without ops.publish; with tables, ops.publish sets SUCCESS."""

    def _run(self, publish):
        mock_conn, mock_cursor = _mock_conn()
        with patch(
            "citypulse_spark.common.run._get_db_conn", return_value=mock_conn
        ), patch("citypulse_spark.common.run._git_sha", return_value="abc123"):
            from citypulse_spark.common.run import pipeline_run

            with pipeline_run(job="test-job", snapshot_id="00000000-0000-0000-0000-000000000000",
                              method_version="test-v1", grid_version=GRID_VERSION,
                              publish=publish) as run:
                run.rows_read = run.rows_valid = 1
        return _sql(mock_cursor)

    def test_no_publish_sets_success_itself(self):
        sql = self._run(())
        assert not [s for s in sql if "ops.publish" in s]
        assert len([s for s in sql if "SUCCESS" in s]) == 1

    def test_publish_leaves_success_to_ops_publish(self):
        sql = self._run(("ref.nta",))
        assert len([s for s in sql if "ops.publish" in s]) == 1
        assert not [s for s in sql if "SUCCESS" in s]


needs_db = pytest.mark.skipif(not os.environ.get("PGPASSWORD"), reason="PGPASSWORD not set")


class _OneTxn:
    """Real connection whose commit/close do nothing, so the test can roll it all back
    (the writer role has no DELETE on ops.*)."""

    def __init__(self, conn):
        self._conn = conn

    def commit(self):
        pass

    def close(self):
        pass

    def __getattr__(self, name):
        return getattr(self._conn, name)


@pytest.mark.db
@needs_db
def test_run_without_publish_ends_success_in_db():
    from citypulse_spark.common.run import _get_db_conn, pipeline_run

    real = _get_db_conn()
    snapshot_id = str(uuid4())
    try:
        with real.cursor() as cur:
            cur.execute(
                """INSERT INTO ops.source_snapshot
                   (snapshot_id, source, source_uri, format, checksum, retrieved_at, row_count)
                   VALUES (%s, 'test-run', 'synthetic://test-run', 'csv', %s, now(), 3)""",
                (snapshot_id, uuid4().hex * 2),
            )
        with patch("citypulse_spark.common.run._get_db_conn", return_value=_OneTxn(real)):
            with pipeline_run(job="test-run", snapshot_id=snapshot_id, method_version="test-v1",
                              grid_version=GRID_VERSION) as run:
                run.rows_read, run.rows_valid = 3, 2
                run.reject("DUPLICATE_ID", 1)
        with real.cursor() as cur:
            cur.execute(
                """SELECT status, finished_at IS NOT NULL, rows_rejected,
                          (SELECT sum(n_rows) FROM ops.pipeline_rejection WHERE run_id = %s)
                   FROM ops.pipeline_run WHERE run_id = %s""",
                (str(run.run_id), str(run.run_id)),
            )
            assert cur.fetchone() == ("SUCCESS", True, 1, 1)
    finally:
        real.rollback()
        real.close()
