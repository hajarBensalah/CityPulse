"""Tests for the ingestion module — no network, no real DB."""

from __future__ import annotations

import csv
import hashlib
import json
import os
from pathlib import Path
from unittest.mock import MagicMock, patch

import pytest


@pytest.fixture
def sample_csv(tmp_path):
    """Write a small CSV that mimics the collisions format."""
    csv_path = tmp_path / "crashes.csv"
    rows = [
        {
            "CRASH DATE": "12/01/2026",
            "CRASH TIME": "8:30",
            "BOROUGH": "BROOKLYN",
            "LATITUDE": "40.6782",
            "LONGITUDE": "-73.9442",
            "COLLISION_ID": "abc123",
        },
        {
            "CRASH DATE": "11/15/2026",
            "CRASH TIME": "14:00",
            "BOROUGH": "MANHATTAN",
            "LATITUDE": "40.7580",
            "LONGITUDE": "-73.9855",
            "COLLISION_ID": "def456",
        },
    ]
    with open(csv_path, "w", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        writer.writeheader()
        writer.writerows(rows)
    return csv_path


def _sha256(path: Path) -> str:
    sha = hashlib.sha256()
    with open(path, "rb") as f:
        while chunk := f.read(1 << 20):
            sha.update(chunk)
    return sha.hexdigest()


class TestDuplicateChecksum:
    """If (source, checksum) already exists, _register_snapshot returns the existing id."""

    def test_duplicate_returns_existing_id(self, sample_csv):
        checksum = _sha256(sample_csv)

        mock_conn = MagicMock()
        mock_cursor = MagicMock()
        mock_conn.cursor.return_value.__enter__ = MagicMock(return_value=mock_cursor)
        mock_conn.cursor.return_value.__exit__ = MagicMock(return_value=False)
        # INSERT ... ON CONFLICT DO NOTHING returns nothing; the SELECT finds the old row
        mock_cursor.fetchone.side_effect = [None, ("existing-uuid",)]

        with patch(
            "citypulse_ingestion.ingest._get_db_conn", return_value=mock_conn
        ):
            from citypulse_ingestion.ingest import _register_snapshot

            result = _register_snapshot(
                source="test",
                checksum=checksum,
                source_uri="test://",
                fmt="csv",
                row_count=2,
                data_as_of=None,
            )
            assert result == ("existing-uuid", False)

    def test_new_checksum_returns_id(self, sample_csv):
        checksum = _sha256(sample_csv)

        mock_conn = MagicMock()
        mock_cursor = MagicMock()
        mock_conn.cursor.return_value.__enter__ = MagicMock(return_value=mock_cursor)
        mock_conn.cursor.return_value.__exit__ = MagicMock(return_value=False)
        mock_cursor.fetchone.return_value = ("new-uuid",)

        with patch(
            "citypulse_ingestion.ingest._get_db_conn", return_value=mock_conn
        ):
            from citypulse_ingestion.ingest import _register_snapshot

            result = _register_snapshot(
                source="test",
                checksum=checksum,
                source_uri="test://",
                fmt="csv",
                row_count=2,
                data_as_of=None,
            )
            assert result == ("new-uuid", True)
            assert mock_cursor.execute.call_count == 1


class TestPartialDownload:
    """A failed download should leave no file at the final path."""

    def test_failed_csv_download_no_residual(self, tmp_path):
        final_path = tmp_path / "raw" / "collisions" / "2026-01-01" / "crashes.csv"

        with patch(
            "citypulse_ingestion.ingest._download_url",
            side_effect=ConnectionError("dropped"),
        ), patch(
            "citypulse_ingestion.ingest.LAKE_ROOT", tmp_path
        ), pytest.raises(ConnectionError):
            from citypulse_ingestion.ingest import ingest_collisions

            os.environ["PGPASSWORD"] = "test"
            ingest_collisions("csv")

        assert not final_path.exists()
        # Also ensure no temp files left behind
        parent = final_path.parent
        if parent.exists():
            leftovers = list(parent.glob(".*"))
            assert len(leftovers) == 0, f"Temp files left: {leftovers}"


class TestCsvRowCount:
    def test_counts_data_rows_only(self, sample_csv):
        from citypulse_ingestion.ingest import _count_csv_rows

        assert _count_csv_rows(sample_csv) == 2


class TestMaxCrashDate:
    def test_finds_max_date(self, sample_csv):
        from datetime import date

        from citypulse_ingestion.ingest import _max_crash_date_csv

        assert _max_crash_date_csv(sample_csv) == date(2026, 12, 1)

    def test_soda_iso_timestamp(self, tmp_path):
        from datetime import date

        from citypulse_ingestion.ingest import _max_crash_date_csv

        path = tmp_path / "crashes.csv"
        path.write_text("crash_date\n2021-09-11T00:00:00.000\n2022-03-26T00:00:00.000\n")
        assert _max_crash_date_csv(path) == date(2022, 3, 26)


class TestGeojsonFeatureCount:
    def test_counts_features(self, tmp_path):
        geojson_path = tmp_path / "test.geojson"
        data = {
            "type": "FeatureCollection",
            "features": [
                {"type": "Feature", "properties": {"name": "A"}, "geometry": None},
                {"type": "Feature", "properties": {"name": "B"}, "geometry": None},
            ],
        }
        geojson_path.write_text(json.dumps(data))

        from citypulse_ingestion.ingest import _count_geojson_features

        assert _count_geojson_features(geojson_path) == 2
