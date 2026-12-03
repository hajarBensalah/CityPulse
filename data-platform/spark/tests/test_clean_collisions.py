"""Tests for the collision cleaning logic — small fixtures, no network, no DB."""

from __future__ import annotations

import pytest
from pyspark.sql import SparkSession
from pyspark.sql import functions as F
from pyspark.sql.types import (
    StringType,
    StructField,
    StructType,
)


@pytest.fixture(scope="module")
def spark():
    """Plain SparkSession — cleaning logic doesn't use Sedona spatial functions."""
    session = (
        SparkSession.builder.appName("citypulse-test-clean")
        .master("local[*]")
        .config("spark.driver.memory", "2g")
        .config("spark.sql.session.timeZone", "America/New_York")
        .getOrCreate()
    )
    yield session
    session.stop()


SCHEMA = StructType([
    StructField("crash_date", StringType()),
    StructField("crash_time", StringType()),
    StructField("borough", StringType()),
    StructField("latitude", StringType()),
    StructField("longitude", StringType()),
    StructField("collision_id", StringType()),
    StructField("number_of_persons_injured", StringType()),
    StructField("number_of_persons_killed", StringType()),
    StructField("number_of_pedestrians_injured", StringType()),
    StructField("number_of_pedestrians_killed", StringType()),
    StructField("number_of_cyclist_injured", StringType()),
    StructField("number_of_cyclist_killed", StringType()),
    StructField("number_of_motorist_injured", StringType()),
    StructField("number_of_motorist_killed", StringType()),
    StructField("on_street_name", StringType()),
    StructField("cross_street_name", StringType()),
    StructField("off_street_name", StringType()),
])


def _make_row(
    collision_id="abc123",
    crash_date="12/01/2026",
    crash_time="8:30",
    borough="BROOKLYN",
    latitude="40.6782",
    longitude="-73.9442",
    persons_injured="1",
    persons_killed="0",
    ped_injured="1",
    ped_killed="0",
    cyc_injured="0",
    cyc_killed="0",
    mot_injured="0",
    mot_killed="0",
    on_street=None,
    cross_street=None,
    off_street=None,
):
    return (
        crash_date, crash_time, borough, latitude, longitude, collision_id,
        persons_injured, persons_killed,
        ped_injured, ped_killed, cyc_injured, cyc_killed, mot_injured, mot_killed,
        on_street, cross_street, off_street,
    )


class TestLocationStatus:
    """Null, (0,0), and out-of-bbox rows → UNLOCATED."""

    def test_null_coords_unlocated(self, spark):
        from citypulse_spark.jobs.clean_collisions import (
            _add_location_status,
        )

        row = _make_row(latitude=None, longitude=None)
        df = spark.createDataFrame([row], schema=SCHEMA)
        df = _add_location_status(df)
        status = df.first()["location_status"]
        assert status == "UNLOCATED"

    def test_zero_zero_unlocated(self, spark):
        from citypulse_spark.jobs.clean_collisions import _add_location_status

        row = _make_row(latitude="0.0", longitude="0.0")
        df = spark.createDataFrame([row], schema=SCHEMA)
        df = df.withColumn("latitude", F.col("latitude").cast("double"))
        df = df.withColumn("longitude", F.col("longitude").cast("double"))
        df = _add_location_status(df)
        assert df.first()["location_status"] == "UNLOCATED"

    def test_outside_bbox_unlocated(self, spark):
        from citypulse_spark.jobs.clean_collisions import _add_location_status

        row = _make_row(latitude="41.5", longitude="-74.5")
        df = spark.createDataFrame([row], schema=SCHEMA)
        df = df.withColumn("latitude", F.col("latitude").cast("double"))
        df = df.withColumn("longitude", F.col("longitude").cast("double"))
        df = _add_location_status(df)
        assert df.first()["location_status"] == "UNLOCATED"

    def test_valid_coords_located(self, spark):
        from citypulse_spark.jobs.clean_collisions import _add_location_status

        row = _make_row()
        df = spark.createDataFrame([row], schema=SCHEMA)
        df = df.withColumn("latitude", F.col("latitude").cast("double"))
        df = df.withColumn("longitude", F.col("longitude").cast("double"))
        df = _add_location_status(df)
        assert df.first()["location_status"] == "LOCATED"


class TestDerivedTotals:
    """Subcategory sums become the source of truth for persons_injured/killed."""

    def test_derive_from_subcategories(self, spark):
        from citypulse_spark.jobs.clean_collisions import (
            _cast_counts,
            _derive_injury_totals,
            _rename_injury_columns,
        )

        # persons_injured=5 but subcategories sum to 3
        row = _make_row(
            persons_injured="5", ped_injured="1", cyc_injured="1", mot_injured="1",
            persons_killed="2", ped_killed="0", cyc_killed="0", mot_killed="1",
        )
        df = spark.createDataFrame([row], schema=SCHEMA)
        df = _rename_injury_columns(df)
        df = _cast_counts(df)
        df = _derive_injury_totals(df)

        result = df.first()
        assert result["persons_injured"] == 3
        assert result["persons_killed"] == 1
        assert result["injury_total_corrected"] is True
        assert result["killed_total_corrected"] is True


class TestNullBorough:
    """Null or empty borough → 'UNKNOWN'."""

    def test_null_to_unknown(self, spark):
        from citypulse_spark.jobs.clean_collisions import _normalize_borough

        row = _make_row(borough=None)
        df = spark.createDataFrame([row], schema=SCHEMA)
        df = _normalize_borough(df)
        assert df.first()["borough"] == "UNKNOWN"

    def test_empty_to_unknown(self, spark):
        from citypulse_spark.jobs.clean_collisions import _normalize_borough

        row = _make_row(borough="  ")
        df = spark.createDataFrame([row], schema=SCHEMA)
        df = _normalize_borough(df)
        assert df.first()["borough"] == "UNKNOWN"

    def test_valid_borough_uppercased(self, spark):
        from citypulse_spark.jobs.clean_collisions import _normalize_borough

        row = _make_row(borough=" brooklyn ")
        df = spark.createDataFrame([row], schema=SCHEMA)
        df = _normalize_borough(df)
        assert df.first()["borough"] == "BROOKLYN"


class TestDuplicateRejection:
    """Duplicate collision_id rows are rejected (keep first by crash_datetime)."""

    def test_duplicate_id_rejected(self, spark):
        from citypulse_spark.jobs.clean_collisions import _parse_datetime

        rows = [
            _make_row(collision_id="dupe1", crash_date="12/01/2026", crash_time="8:00"),
            _make_row(collision_id="dupe1", crash_date="12/01/2026", crash_time="9:00"),
            _make_row(collision_id="unique1", crash_date="12/01/2026", crash_time="10:00"),
        ]
        df = spark.createDataFrame(rows, schema=SCHEMA)
        df = _parse_datetime(df)

        from pyspark.sql import Window

        w = Window.partitionBy("collision_id").orderBy("crash_datetime")
        df = df.withColumn("_row_num", F.row_number().over(w))
        n_dupes = df.filter(F.col("_row_num") > 1).count()
        df = df.filter(F.col("_row_num") == 1).drop("_row_num")

        assert n_dupes == 1
        assert df.count() == 2


class TestOutputIdempotency:
    """Running the same clean twice with overwrite mode produces identical output."""

    def test_idempotent_parquet(self, spark, tmp_path):
        from citypulse_spark.jobs.clean_collisions import (
            _add_location_status,
            _cast_counts,
            _derive_injury_totals,
            _normalize_borough,
            _normalize_streets,
            _parse_datetime,
            _rename_injury_columns,
        )

        rows = [
            _make_row(collision_id="id1", crash_date="12/01/2026"),
            _make_row(collision_id="id2", crash_date="11/15/2026"),
        ]
        output_path = str(tmp_path / "clean" / "collisions" / "snapshot=test")

        for _ in range(2):
            df = spark.createDataFrame(rows, schema=SCHEMA)
            df = _rename_injury_columns(df)
            df = _cast_counts(df)
            df = _parse_datetime(df)
            df = df.filter(F.col("crash_datetime").isNotNull())
            df = _derive_injury_totals(df)
            df = _add_location_status(df)
            df = _normalize_borough(df)
            df = _normalize_streets(df)
            df = df.withColumn("latitude", F.col("latitude").cast("double"))
            df = df.withColumn("longitude", F.col("longitude").cast("double"))
            df = df.withColumn("year", F.year(F.col("crash_datetime")))
            df.write.mode("overwrite").partitionBy("year").parquet(output_path)

        result = spark.read.parquet(output_path)
        assert result.count() == 2


class TestCrossOffSwap:
    """NYC's export has CROSS and OFF STREET NAME swapped; clean swaps them back."""

    def test_off_becomes_cross_and_cross_becomes_off(self, spark):
        from citypulse_spark.jobs.clean_collisions import _swap_cross_off

        rows = [_make_row(on_street="BOLTON AVENUE", off_street="SOUND VIEW AVENUE"),
                _make_row(cross_street="2900 SOUTHERN BOULEVARD")]
        out = _swap_cross_off(spark.createDataFrame(rows, schema=SCHEMA)).collect()
        cols = ("on_street_name", "cross_street_name", "off_street_name")
        assert [tuple(r[c] for c in cols) for r in out] == [
            ("BOLTON AVENUE", "SOUND VIEW AVENUE", None),
            (None, None, "2900 SOUTHERN BOULEVARD"),
        ]

    def test_on_and_raw_cross_together_fails(self, spark):
        from citypulse_spark.jobs.clean_collisions import _swap_cross_off

        rows = [_make_row(on_street="BOLTON AVENUE", cross_street="SOUND VIEW AVENUE")]
        with pytest.raises(ValueError, match="CROSS/OFF swap"):
            _swap_cross_off(spark.createDataFrame(rows, schema=SCHEMA))


class TestSodaDates:
    """SODA exports crash_date as an ISO timestamp; it must parse like the CSV format."""

    def test_iso_timestamp_date_parses(self, spark):
        from citypulse_spark.jobs.clean_collisions import _parse_datetime

        rows = [_make_row(crash_date="2021-09-11T00:00:00.000", crash_time="2:39")]
        df = _parse_datetime(spark.createDataFrame(rows, schema=SCHEMA))
        got = df.select(F.date_format("crash_datetime", "yyyy-MM-dd HH:mm")).first()[0]
        assert got == "2021-09-11 02:39"


class TestLakePath:
    def test_relative_forms_resolve_under_lake_root(self, monkeypatch):
        from citypulse_spark.common import session

        monkeypatch.setattr(session, "LAKE_ROOT", "/lake")
        for p in ["raw/c/d", "lake/raw/c/d", "../lake/raw/c/d", "data-platform/lake/raw/c/d"]:
            assert session.lake_path(p) == "/lake/raw/c/d"
        assert session.lake_path("/elsewhere/raw") == "/elsewhere/raw"
