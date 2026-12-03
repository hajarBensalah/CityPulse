"""DB integration test for the JDBC write + publish round-trip.

Marked with @pytest.mark.db so `make test` can skip it without a running DB.
Run with: pytest -v -m db
"""

from __future__ import annotations

import os

import pytest

pytestmark = pytest.mark.db


@pytest.mark.skipif(
    not os.environ.get("PGPASSWORD"),
    reason="PGPASSWORD not set — skip DB tests",
)
def test_db_smoke_roundtrip():
    """Run the full db_smoke job end-to-end (requires running PostGIS + Flyway migrations)."""
    from citypulse_spark.jobs.db_smoke import run

    run()
