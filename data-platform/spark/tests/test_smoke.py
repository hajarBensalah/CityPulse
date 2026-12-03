"""Tests for the smoke job logic: H3 cell assignment and near-point grouping."""

import os

import pytest
from pyspark.sql import SparkSession
from pyspark.sql import functions as F
from pyspark.sql.types import DoubleType, StringType, StructField, StructType
from sedona.spark import SedonaContext

pytestmark = pytest.mark.sedona


@pytest.fixture(scope="module")
def spark():
    """Module-scoped Sedona-enabled SparkSession for tests."""
    jars_dir = os.environ.get("SEDONA_JARS_DIR", "/app/jars")
    sedona_jar = os.path.join(jars_dir, "sedona-spark-shaded-4.0_2.13-1.9.1.jar")
    geotools_jar = os.path.join(jars_dir, "geotools-wrapper-1.9.1-33.5.jar")

    builder = (
        SparkSession.builder.appName("citypulse-test")
        .master("local[*]")
        .config("spark.driver.memory", "2g")
        .config("spark.jars", f"{sedona_jar},{geotools_jar}")
        .config("spark.serializer", "org.apache.spark.serializer.KryoSerializer")
        .config("spark.kryo.registrator", "org.apache.sedona.core.serde.SedonaKryoRegistrator")
    )
    session = SedonaContext.create(builder.getOrCreate())
    yield session
    session.stop()


POINTS = [
    ("Times Square", 40.7580, -73.9855),
    ("Central Park", 40.7829, -73.9654),
    ("Brooklyn Bridge", 40.7061, -73.9969),
    ("Statue of Liberty", 40.6892, -74.0445),
    ("JFK Airport", 40.6413, -73.7781),
    ("Yankee Stadium", 40.8296, -73.9262),
    ("Coney Island", 40.5749, -73.9859),
    ("Wall Street", 40.7074, -74.0113),
    ("Null Island", 0.0, 0.0),
    ("Missing coords", None, None),
]


def _build_h3_df(spark):
    schema = StructType(
        [
            StructField("name", StringType()),
            StructField("lat", DoubleType()),
            StructField("lon", DoubleType()),
        ]
    )
    df = spark.createDataFrame(POINTS, schema=schema)
    has_coords = F.col("lat").isNotNull() & F.col("lon").isNotNull()
    is_zero_island = (F.col("lat") == 0.0) & (F.col("lon") == 0.0)
    df = df.withColumn(
        "geom",
        F.when(has_coords & ~is_zero_island, F.expr("ST_Point(lon, lat)")),
    )
    df = df.withColumn(
        "h3_cell_id",
        F.when(
            F.col("geom").isNotNull(),
            F.expr("ST_H3CellIDs(geom, 9, false)[0]"),
        ),
    )
    return df


def test_valid_points_get_h3_cell(spark):
    """8 valid NYC points should get a non-null H3 cell; (0,0) and nulls should not."""
    df = _build_h3_df(spark)
    non_null_count = df.filter(F.col("h3_cell_id").isNotNull()).count()
    assert non_null_count == 8


def test_null_coords_get_null_cell(spark):
    """The row with None lat/lon should get a null H3 cell."""
    df = _build_h3_df(spark)
    missing = df.filter(F.col("name") == "Missing coords").first()
    assert missing["h3_cell_id"] is None


def test_nearby_points_same_cell(spark):
    """Two points ~20m apart should land in the same H3 resolution-9 cell.

    H3 res-9 cells have an edge length of ~174m, so 20m apart is well within one cell.
    Using two points near Times Square offset by ~20m in latitude.
    """
    schema = StructType(
        [
            StructField("name", StringType()),
            StructField("lat", DoubleType()),
            StructField("lon", DoubleType()),
        ]
    )
    # ~20m apart in latitude (0.00018 degrees ≈ 20m)
    nearby = [
        ("A", 40.75800, -73.98550),
        ("B", 40.75818, -73.98550),
    ]
    df = spark.createDataFrame(nearby, schema=schema)
    df = df.withColumn("geom", F.expr("ST_Point(lon, lat)"))
    df = df.withColumn("h3_cell_id", F.expr("ST_H3CellIDs(geom, 9, false)[0]"))

    cells = [row["h3_cell_id"] for row in df.collect()]
    assert cells[0] is not None
    assert cells[0] == cells[1], f"Expected same cell, got {cells[0]} and {cells[1]}"
