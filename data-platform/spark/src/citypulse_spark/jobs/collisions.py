"""Clean collisions → hotspots facts (silver → gold) for UC1.

Reads <lake>/clean/collisions/snapshot=<snapshot_id>/ (week 2) and ref.h3_cell
(JDBC, read only), then builds the five tables of contract hotspots-v1.3:
cell_month_fact, unlocated_month, month_completeness, street_month_fact and
crash_point (one row per LOCATED crash, contract v1.3). Writes them to staging
and publishes all five in ONE ops.publish call.

Every month in the snapshot is emitted whole: ops.publish replaces whole months.
Raw counts only: no weights, no ranking (contract Rule 3).

Usage:
    python -m citypulse_spark.jobs.collisions --snapshot-id <uuid>
"""

from __future__ import annotations

import argparse
import os
import sys
from uuid import UUID

from pyspark.sql import Column, DataFrame, SparkSession
from pyspark.sql import functions as F

from citypulse_spark.common.run import pipeline_run
from citypulse_spark.common.session import get_spark, lake_path, read_table, write_staging
from citypulse_spark.jobs.reference_geo import GRID_VERSION, H3_RESOLUTION

METHOD_VERSION = "collisions-facts-v1"
BASELINE_YEARS = (2023, 2025)  # contract: median of the same calendar month in 2023–2025
INCOMPLETE_RATIO = 0.5
CLASSES = ["n_fatal", "n_injury", "n_no_injury", "n_cyclist_hurt"]
PUBLISH = (
    "hotspots.cell_month_fact",
    "hotspots.unlocated_month",
    "hotspots.month_completeness",
    "hotspots.street_month_fact",
    "hotspots.crash_point",
)
# Per-crash victim breakdown kept on crash_point (contract v1.3).
CRASH_POINT = ["collision_id", "cell_id", "crash_date", "crash_time", "geom", "severity",
               "n_killed", "n_injured", "n_ped_injured", "n_cyc_injured", "n_moto_injured",
               "on_street", "cross_street", "factor_1", "vehicle_type_1"]
# Staging column order per table (run_id appended at write time).
COLUMNS = {
    "cell_month_fact": ["cell_id", "month", *CLASSES],
    "unlocated_month": ["borough", "month", "n_unlocated", "n_total"],
    "month_completeness": ["month", "n_crashes", "baseline_median", "status"],
    "street_month_fact": ["location_key", "month", "location_type", "borough",
                          "on_street_name", "cross_street_name", *CLASSES],
    "crash_point": CRASH_POINT,
}


def prepare(clean: DataFrame, grid: DataFrame) -> DataFrame:
    """One row per crash: month, borough, cell_id (NULL = unlocated), 0/1 class flags,
    plus the per-crash attributes crash_point needs (id, date/time, point, victim
    breakdown, severity label, factor, vehicle)."""
    killed = F.col("persons_killed") > 0
    injured = F.col("persons_injured") > 0
    h3 = F.expr("lower(hex(ST_H3CellIDs(ST_Point(longitude, latitude), 9, false)[0]))")
    in_grid = F.broadcast(grid.select(F.col("cell_id").alias("_h3"), F.lit(True).alias("_in_grid")))
    return (
        clean.withColumn("_h3", F.when(F.col("location_status") == "LOCATED", h3))
        .join(in_grid, "_h3", "left")
        .select(
            "month",
            F.coalesce(F.col("borough"), F.lit("UNKNOWN")).alias("borough"),
            # Contract coverage rule: a cell missing from the grid is unlocated, never dangling.
            F.when(F.col("_in_grid"), F.col("_h3")).alias("cell_id"),
            (F.col("_h3").isNotNull() & F.col("_in_grid").isNull()).alias("off_grid"),
            killed.cast("int").alias("n_fatal"),
            (injured & ~killed).cast("int").alias("n_injury"),
            (~injured & ~killed).cast("int").alias("n_no_injury"),
            ((F.col("cyclist_injured") > 0) | (F.col("cyclist_killed") > 0))
            .cast("int").alias("n_cyclist_hurt"),
            "on_street_name",
            "cross_street_name",
            # ── crash_point attributes (located crashes only; see crash_point()) ──
            # collision_id is TEXT: the source is alphanumeric hex hashes, not numeric
            # (contract nyc-collisions-h9gi "Identity"), so it is never cast to a number.
            F.col("collision_id"),
            F.col("crash_datetime").cast("date").alias("crash_date"),
            F.date_format("crash_datetime", "HH:mm:ss").alias("crash_time"),
            F.col("longitude"), F.col("latitude"),
            F.when(killed, "fatal").when(injured, "injury")
            .otherwise("no_injury").alias("severity"),
            F.coalesce(F.col("persons_killed"), F.lit(0)).cast("int").alias("n_killed"),
            F.coalesce(F.col("persons_injured"), F.lit(0)).cast("int").alias("n_injured"),
            F.coalesce(F.col("pedestrians_injured"), F.lit(0)).cast("int").alias("n_ped_injured"),
            F.coalesce(F.col("cyclist_injured"), F.lit(0)).cast("int").alias("n_cyc_injured"),
            F.coalesce(F.col("motorist_injured"), F.lit(0)).cast("int").alias("n_moto_injured"),
            F.col("contributing_factor_vehicle_1").alias("factor_1"),
            F.col("vehicle_type_code_1").alias("vehicle_type_1"),
        )
    )


def crash_point(crashes: DataFrame) -> DataFrame:
    """One row per LOCATED crash (cell_id not NULL). geom = hex EWKB of the point
    (stringtype=unspecified lets Postgres cast it to geometry). Per cell/month the
    row count equals the cell_month_fact class totals (each crash is one severity)."""
    geom = F.expr(
        "hex(ST_AsEWKB(ST_SetSRID(ST_Point(longitude, latitude), 4326)))"
    ).alias("geom")
    return (
        crashes.filter(F.col("cell_id").isNotNull())
        .select(
            "collision_id", "cell_id", "crash_date", "crash_time", geom, "severity",
            "n_killed", "n_injured", "n_ped_injured", "n_cyc_injured", "n_moto_injured",
            F.col("on_street_name").alias("on_street"),
            F.col("cross_street_name").alias("cross_street"),
            "factor_1", "vehicle_type_1",
        )
    )


def _sums(cols=CLASSES) -> list[Column]:
    return [F.sum(c).cast("int").alias(c) for c in cols]


def _has_street() -> Column:
    return F.col("on_street_name").isNotNull() & (F.col("on_street_name") != "")


def month_completeness(crashes: DataFrame) -> DataFrame:
    monthly = (crashes.groupBy("month").agg(F.count("*").cast("int").alias("n_crashes"))
               .withColumn("cal", F.month("month")))
    lo, hi = BASELINE_YEARS
    baseline = (monthly.filter(F.year("month").between(lo, hi))
                .groupBy("cal").agg(F.median("n_crashes").alias("b")))
    # Every month, pre-2023 included, is compared with its calendar month's 2023–2025 median.
    b = F.when(F.col("b").isNull(), F.raise_error(F.concat(
        F.lit("no 2023-2025 baseline for calendar month "), F.col("cal").cast("string"),
    ))).otherwise(F.col("b")).cast("decimal(10,1)")
    return (
        monthly.join(baseline, "cal", "left")
        .withColumn("baseline_median", b)
        .withColumn("status", F.when(
            F.col("n_crashes") < F.col("baseline_median") * INCOMPLETE_RATIO, "INCOMPLETE_MONTH",
        ).otherwise("COMPLETE"))
        .select(*COLUMNS["month_completeness"])
    )


def street_month_fact(crashes: DataFrame) -> DataFrame:
    """Crashes without on_street_name are excluded (counted by run_job)."""
    cross = F.upper(F.nullif(F.col("cross_street_name"), F.lit("")))
    df = (
        crashes.filter(_has_street())
        .select("month", "borough", F.upper("on_street_name").alias("on_street_name"),
                cross.alias("cross_street_name"), *CLASSES)
        .withColumn("location_type", F.when(F.col("cross_street_name").isNotNull(), "INTERSECTION")
                    .otherwise("MIDBLOCK"))
    )
    # Contract: sha256 of '<type>|<borough>|<ON>|<CROSS or "">', UTF-8, first 16 lowercase hex.
    key = F.substring(F.sha2(F.concat_ws(
        "|", "location_type", "borough", "on_street_name",
        F.coalesce(F.col("cross_street_name"), F.lit("")),
    ), 256), 1, 16)
    return (
        df.withColumn("location_key", key)
        .groupBy(*COLUMNS["street_month_fact"][:6]).agg(*_sums())
        .select(*COLUMNS["street_month_fact"])
    )


def build_facts(crashes: DataFrame) -> dict[str, DataFrame]:
    return {
        "cell_month_fact": crashes.filter(F.col("cell_id").isNotNull())
        .groupBy("cell_id", "month").agg(*_sums()),
        "unlocated_month": crashes.groupBy("borough", "month").agg(
            F.sum(F.col("cell_id").isNull().cast("int")).cast("int").alias("n_unlocated"),
            F.count("*").cast("int").alias("n_total"),
        ),
        "month_completeness": month_completeness(crashes),
        "street_month_fact": street_month_fact(crashes),
        "crash_point": crash_point(crashes),
    }


def reconcile(crashes: DataFrame, facts: dict[str, DataFrame]) -> None:
    """Raise unless, per month: located classes + unlocated = clean rows = n_total = n_crashes."""
    def by_month(df, value):
        return {r.month: r.v for r in df.groupBy("month").agg(F.sum(value).alias("v")).collect()}

    cmf, um = facts["cell_month_fact"], facts["unlocated_month"]
    clean = by_month(crashes, F.lit(1))
    located = by_month(cmf, F.col("n_fatal") + F.col("n_injury") + F.col("n_no_injury"))
    unlocated = by_month(um, F.col("n_unlocated"))
    totals = by_month(um, F.col("n_total"))
    crashes_mc = {r.month: r.n_crashes for r in facts["month_completeness"].collect()}

    bad = sorted(
        str(m) for m in clean.keys() | located.keys() | totals.keys() | crashes_mc.keys()
        if not (located.get(m, 0) + unlocated.get(m, 0) == clean.get(m)
                == totals.get(m) == crashes_mc.get(m))
    )
    if bad:
        raise ValueError(f"reconciliation failed for {len(bad)} month(s): {bad[:12]}")
    if cmf.filter(F.col("n_fatal") + F.col("n_injury") + F.col("n_no_injury") <= 0).count():
        raise ValueError("cell_month_fact has a row with no crash")
    if um.filter(F.col("n_unlocated") > F.col("n_total")).count():
        raise ValueError("unlocated_month has n_unlocated > n_total")


def run_job(spark: SparkSession, snapshot_id: str) -> UUID:
    # Preconditions before pipeline_run, so a bad id or grid leaves no FAILED run.
    path = lake_path(f"clean/collisions/snapshot={snapshot_id}")
    if not os.path.isdir(path):
        raise SystemExit(f"Clean snapshot not found: {path} (run `make clean` first)")
    grid = read_table(spark, "ref.h3_cell").select("cell_id", "grid_version").cache()
    stale = grid.filter(F.col("grid_version") != GRID_VERSION).count()
    if grid.count() == 0 or stale:
        raise SystemExit(f"ref.h3_cell is empty or has {stale} cells not on {GRID_VERSION}: "
                         "run `make reference-geo` first")

    with pipeline_run(
        job="collisions",
        snapshot_id=snapshot_id,
        method_version=METHOD_VERSION,
        grid_version=GRID_VERSION,
        h3_resolution=H3_RESOLUTION,
        publish=PUBLISH,
    ) as run:
        crashes = prepare(spark.read.parquet(path), grid).cache()
        run.rows_read = run.rows_valid = crashes.count()  # clean already dropped rejections
        facts = {name: df.cache() for name, df in build_facts(crashes).items()}
        reconcile(crashes, facts)

        run_id = F.lit(str(run.run_id)).alias("run_id")
        for name, df in facts.items():
            write_staging(df.select(*COLUMNS[name], run_id), name)

        n_unlocated = crashes.filter(F.col("cell_id").isNull()).count()
        n_off_grid = crashes.filter("off_grid").count()
        n_no_street = crashes.filter(~_has_street()).count()
        incomplete = [str(r.month) for r in facts["month_completeness"]
                      .filter(F.col("status") == "INCOMPLETE_MONTH").orderBy("month").collect()]
        sizes = ", ".join(f"{n} {df.count():,}" for n, df in facts.items())
        print(
            f"collisions: {run.rows_read:,} crashes, {n_unlocated:,} unlocated "
            f"({100 * n_unlocated / run.rows_read:.2f}%, {n_off_grid:,} off-grid), "
            f"{n_no_street:,} without on_street_name (not in street_month_fact); "
            f"rows: {sizes}; incomplete months: {incomplete or 'none'}; "
            f"grid {GRID_VERSION}, run {run.run_id}",
            file=sys.stderr,
        )
    return run.run_id


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--snapshot-id", required=True, type=UUID,
                        help="collisions snapshot UUID (lake/clean/collisions/snapshot=<uuid>)")
    args = parser.parse_args()

    spark = get_spark("citypulse-collisions")
    try:
        run_job(spark, str(args.snapshot_id))
    finally:
        spark.stop()


if __name__ == "__main__":
    main()
