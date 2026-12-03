"""Smoke test job: build geometries and compute H3 cells for 10 hard-coded NYC points."""

from pyspark.sql import functions as F
from pyspark.sql.types import DoubleType, StringType, StructField, StructType

from citypulse_spark.common.session import get_spark

NYC_POINTS = [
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


def run() -> None:
    spark = get_spark("citypulse-smoke")

    schema = StructType(
        [
            StructField("name", StringType()),
            StructField("lat", DoubleType()),
            StructField("lon", DoubleType()),
        ]
    )
    df = spark.createDataFrame(NYC_POINTS, schema=schema)

    # ST_Point takes (x=lon, y=lat)
    # Treat (0, 0) as missing — it means "no coordinates" in NYC open data
    has_coords = F.col("lat").isNotNull() & F.col("lon").isNotNull()
    is_zero_island = (F.col("lat") == 0.0) & (F.col("lon") == 0.0)
    df = df.withColumn(
        "geom",
        F.when(has_coords & ~is_zero_island, F.expr("ST_Point(lon, lat)")),
    )

    # H3 resolution 9 cell — ST_H3CellIDs returns Array<Long>, take the first element
    df = df.withColumn(
        "h3_cell_id",
        F.when(
            F.col("geom").isNotNull(),
            F.expr("ST_H3CellIDs(geom, 9, false)[0]"),
        ),
    )

    # Convert Long to hex string; ref.h3_cell requires lowercase ('^[0-9a-f]{15}$')
    df = df.withColumn(
        "h3_hex",
        F.when(F.col("h3_cell_id").isNotNull(), F.lower(F.hex(F.col("h3_cell_id")))),
    )

    df.select("name", "lat", "lon", "h3_cell_id", "h3_hex").show(truncate=False)

    from importlib.metadata import version as pkg_version

    print(f"Spark version:  {spark.version}")
    print(f"Sedona version: {pkg_version('apache-sedona')}")
    print(f"Java version:   {spark._jvm.System.getProperty('java.version')}")

    spark.stop()


if __name__ == "__main__":
    run()
