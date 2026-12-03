"""Shared SparkSession factory with Sedona and H3 support."""

import os

from pyspark.sql import SparkSession
from sedona.spark import SedonaContext


def get_spark(app_name: str = "citypulse") -> SparkSession:
    """Build a local SparkSession with Sedona registered.

    Jars are loaded from /app/jars inside the Docker image.
    For local development, set SEDONA_JARS_DIR to the directory
    containing the Sedona and GeoTools jars.
    """
    jars_dir = os.environ.get("SEDONA_JARS_DIR", "/app/jars")
    sedona_jar = os.path.join(jars_dir, "sedona-spark-shaded-4.0_2.13-1.9.1.jar")
    geotools_jar = os.path.join(jars_dir, "geotools-wrapper-1.9.1-33.5.jar")
    pg_jdbc_jar = os.path.join(jars_dir, "postgresql-42.7.4.jar")

    jars = [sedona_jar, geotools_jar]
    if os.path.isfile(pg_jdbc_jar):
        jars.append(pg_jdbc_jar)

    builder = (
        SparkSession.builder.appName(app_name)
        .master("local[*]")
        .config("spark.driver.memory", "4g")
        .config("spark.sql.session.timeZone", "America/New_York")
        .config("spark.jars", ",".join(jars))
        .config("spark.serializer", "org.apache.spark.serializer.KryoSerializer")
        .config("spark.kryo.registrator", "org.apache.sedona.core.serde.SedonaKryoRegistrator")
    )

    spark = builder.getOrCreate()
    return SedonaContext.create(spark)
