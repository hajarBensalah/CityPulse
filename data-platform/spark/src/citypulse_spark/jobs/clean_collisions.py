"""Clean Motor Vehicle Collisions: raw CSV → validated Parquet (bronze → silver).

Reads from lake/raw/collisions/<date>/crashes.csv, applies the source contract
rules, and writes to lake/clean/collisions/snapshot=<snapshot_id>/ partitioned
by year. Records lineage via pipeline_run.

Usage:
    python -m citypulse_spark.jobs.clean_collisions \
        --snapshot-id <uuid> --raw-path lake/raw/collisions/2026-12-01
"""

from __future__ import annotations

import argparse
import os
import sys

from pyspark.sql import DataFrame, SparkSession
from pyspark.sql import functions as F
from pyspark.sql.types import IntegerType

from citypulse_spark.common.run import pipeline_run
from citypulse_spark.common.session import get_spark

LAKE_ROOT = os.environ.get("CITYPULSE_LAKE_ROOT", "../lake")

NYC_LAT_MIN, NYC_LAT_MAX = 40.49, 40.92
NYC_LON_MIN, NYC_LON_MAX = -74.27, -73.68

SODA_VEHICLE_RENAMES = {
    "vehicle_type_code1": "vehicle_type_code_1",
    "vehicle_type_code2": "vehicle_type_code_2",
}

RAW_INJURY_RENAMES = {
    "number_of_persons_injured": "persons_injured_raw",
    "number_of_persons_killed": "persons_killed_raw",
    "number_of_pedestrians_injured": "pedestrians_injured",
    "number_of_pedestrians_killed": "pedestrians_killed",
    "number_of_cyclist_injured": "cyclist_injured",
    "number_of_cyclist_killed": "cyclist_killed",
    "number_of_motorist_injured": "motorist_injured",
    "number_of_motorist_killed": "motorist_killed",
}

COUNT_COLUMNS = [
    "pedestrians_injured", "pedestrians_killed",
    "cyclist_injured", "cyclist_killed",
    "motorist_injured", "motorist_killed",
]


def _snake_case_columns(df: DataFrame) -> DataFrame:
    for col in df.columns:
        snake = col.lower().replace(" ", "_")
        if snake != col:
            df = df.withColumnRenamed(col, snake)
    return df


def _apply_vehicle_code_renames(df: DataFrame) -> DataFrame:
    for old, new in SODA_VEHICLE_RENAMES.items():
        if old in df.columns and new not in df.columns:
            df = df.withColumnRenamed(old, new)
    return df


def _rename_injury_columns(df: DataFrame) -> DataFrame:
    for old, new in RAW_INJURY_RENAMES.items():
        if old in df.columns:
            df = df.withColumnRenamed(old, new)
    return df


def _cast_counts(df: DataFrame) -> DataFrame:
    for col_name in COUNT_COLUMNS + ["persons_injured_raw", "persons_killed_raw"]:
        if col_name in df.columns:
            df = df.withColumn(col_name, F.col(col_name).cast(IntegerType()))
    return df


def _parse_datetime(df: DataFrame) -> DataFrame:
    return df.withColumn(
        "crash_datetime",
        F.to_timestamp(
            F.concat_ws(" ", F.col("crash_date"), F.col("crash_time")),
            "MM/dd/yyyy H:mm",
        ),
    ).withColumn(
        "crash_datetime_alt",
        F.to_timestamp(
            F.concat_ws(" ", F.col("crash_date"), F.col("crash_time")),
            "yyyy-MM-dd H:mm",
        ),
    ).withColumn(
        "crash_datetime",
        F.coalesce(F.col("crash_datetime"), F.col("crash_datetime_alt")),
    ).drop("crash_datetime_alt").withColumn(
        "month", F.trunc(F.col("crash_datetime"), "month").cast("date"),
    ).withColumn(
        "year", F.year(F.col("crash_datetime")),
    )


def _derive_injury_totals(df: DataFrame) -> DataFrame:
    return df.withColumn(
        "persons_injured",
        F.col("pedestrians_injured") + F.col("cyclist_injured") + F.col("motorist_injured"),
    ).withColumn(
        "persons_killed",
        F.col("pedestrians_killed") + F.col("cyclist_killed") + F.col("motorist_killed"),
    ).withColumn(
        "injury_total_corrected",
        F.when(
            F.col("persons_injured") != F.coalesce(F.col("persons_injured_raw"), F.lit(-1)),
            F.lit(True),
        ).otherwise(F.lit(False)),
    ).withColumn(
        "killed_total_corrected",
        F.when(
            F.col("persons_killed") != F.coalesce(F.col("persons_killed_raw"), F.lit(-1)),
            F.lit(True),
        ).otherwise(F.lit(False)),
    )


def _add_location_status(df: DataFrame) -> DataFrame:
    is_null = F.col("latitude").isNull() | F.col("longitude").isNull()
    is_zero = (F.col("latitude") == 0.0) & (F.col("longitude") == 0.0)
    in_bbox = (
        F.col("latitude").between(NYC_LAT_MIN, NYC_LAT_MAX)
        & F.col("longitude").between(NYC_LON_MIN, NYC_LON_MAX)
    )
    return df.withColumn(
        "location_status",
        F.when(is_null | is_zero | ~in_bbox, F.lit("UNLOCATED")).otherwise(F.lit("LOCATED")),
    )


def _normalize_borough(df: DataFrame) -> DataFrame:
    return df.withColumn(
        "borough",
        F.when(
            F.trim(F.col("borough")).isNull() | (F.trim(F.col("borough")) == F.lit("")),
            F.lit("UNKNOWN"),
        ).otherwise(F.upper(F.trim(F.col("borough")))),
    )


def _normalize_street(col_name: str):
    return F.when(
        F.col(col_name).isNotNull(),
        F.upper(F.trim(F.regexp_replace(F.col(col_name), r"\s+", " "))),
    )


def _normalize_streets(df: DataFrame) -> DataFrame:
    for col_name in ["on_street_name", "cross_street_name", "off_street_name"]:
        if col_name in df.columns:
            df = df.withColumn(col_name, _normalize_street(col_name))
    return df


def clean(spark: SparkSession, raw_path: str, snapshot_id: str) -> None:
    run_ctx = pipeline_run(
        job="collisions",
        snapshot_id=snapshot_id,
        method_version="collisions-clean-v1",
    )

    with run_ctx as run:
        csv_file = os.path.join(raw_path, "crashes.csv")
        df = spark.read.option("header", "true").option("inferSchema", "false").csv(csv_file)

        df = _snake_case_columns(df)
        df = _apply_vehicle_code_renames(df)
        df = _rename_injury_columns(df)
        df = _cast_counts(df)
        df.cache()

        total_rows = df.count()
        run.rows_read = total_rows

        # --- Rejections ---

        # 1. UNPARSEABLE_DATE
        df = _parse_datetime(df)
        unparseable = df.filter(F.col("crash_datetime").isNull())
        n_unparseable = unparseable.count()
        if n_unparseable > 0:
            run.reject("UNPARSEABLE_DATE", n_unparseable)
        df = df.filter(F.col("crash_datetime").isNotNull())

        # 2. NEGATIVE_COUNT
        negative_cond = F.lit(False)
        for col_name in COUNT_COLUMNS:
            negative_cond = negative_cond | (F.col(col_name) < 0)
        negatives = df.filter(negative_cond)
        n_negatives = negatives.count()
        if n_negatives > 0:
            run.reject("NEGATIVE_COUNT", n_negatives)
        df = df.filter(~negative_cond)

        # 3. DUPLICATE_ID
        window = __import__("pyspark.sql.window", fromlist=["Window"]).Window
        w = window.partitionBy("collision_id").orderBy("crash_datetime")
        df = df.withColumn("_row_num", F.row_number().over(w))
        n_dupes = df.filter(F.col("_row_num") > 1).count()
        if n_dupes > 0:
            run.reject("DUPLICATE_ID", n_dupes)
        df = df.filter(F.col("_row_num") == 1).drop("_row_num")

        # --- Derivations ---
        df = _derive_injury_totals(df)
        df = _add_location_status(df)
        df = _normalize_borough(df)
        df = _normalize_streets(df)

        # Cast latitude/longitude to double
        df = df.withColumn("latitude", F.col("latitude").cast("double"))
        df = df.withColumn("longitude", F.col("longitude").cast("double"))

        valid_count = df.count()
        run.rows_valid = valid_count

        # --- Write Parquet ---
        output_path = os.path.join(LAKE_ROOT, "clean", "collisions", f"snapshot={snapshot_id}")
        df.write.mode("overwrite").partitionBy("year").parquet(output_path)

        corrected_injured = df.filter(F.col("injury_total_corrected")).count()
        corrected_killed = df.filter(F.col("killed_total_corrected")).count()
        located = df.filter(F.col("location_status") == "LOCATED").count()
        unlocated = df.filter(F.col("location_status") == "UNLOCATED").count()

        print(
            f"Clean complete: {valid_count:,} valid rows "
            f"({located:,} located, {unlocated:,} unlocated), "
            f"{run.rows_rejected} rejected, "
            f"{corrected_injured} injury totals corrected, "
            f"{corrected_killed} killed totals corrected.",
            file=sys.stderr,
        )


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--snapshot-id", required=True, help="UUID from ops.source_snapshot")
    parser.add_argument("--raw-path", required=True, help="Path to lake/raw/collisions/<date>")
    args = parser.parse_args()

    spark = get_spark("citypulse-clean-collisions")
    try:
        clean(spark, args.raw_path, args.snapshot_id)
    finally:
        spark.stop()


if __name__ == "__main__":
    main()
