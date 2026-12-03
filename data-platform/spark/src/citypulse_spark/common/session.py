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


LAKE_ROOT = os.environ.get("CITYPULSE_LAKE_ROOT", "../lake")


def lake_path(path: str) -> str:
    """Resolve a lake path the same way on the host and in containers.

    Absolute paths are kept. Relative ones are taken from the lake root, with any
    leading "lake/", "../lake/" or "data-platform/lake/" stripped, so
    "lake/raw/x", "raw/x" and "/lake/raw/x" all point at the same place.
    """
    if os.path.isabs(path):
        return path
    _, sep, rest = path.partition("lake/")
    return os.path.join(LAKE_ROOT, rest if sep else path)


def _jdbc() -> tuple[str, dict]:
    url = "jdbc:postgresql://{}:{}/{}".format(
        os.environ.get("PGHOST", "localhost"),
        os.environ.get("PGPORT", "5433"),
        os.environ.get("PGDATABASE", "citypulse"),
    )
    return url, {
        "user": os.environ["PGUSER"],
        "password": os.environ["PGPASSWORD"],
        "driver": "org.postgresql.Driver",
        # Bind strings as untyped so Postgres casts them to uuid/date/enum columns.
        "stringtype": "unspecified",
    }


def read_table(spark, table: str):
    """Read a table over JDBC as the writer role (SELECT only on ref.* / hotspots.*)."""
    url, props = _jdbc()
    return spark.read.jdbc(url=url, table=table, properties=props)


def write_staging(df, table: str) -> None:
    """Append df to staging.<table> over JDBC as the writer role (the only JDBC write path)."""
    url, props = _jdbc()
    df.write.jdbc(url=url, table=f"staging.{table}", mode="append", properties=props)
