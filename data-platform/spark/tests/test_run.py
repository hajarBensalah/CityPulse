"""Tests for the pipeline_run context manager — mocked DB, no network."""

from __future__ import annotations

from unittest.mock import MagicMock, patch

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
