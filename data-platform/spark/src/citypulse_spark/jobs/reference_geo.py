"""Load NYC NTA boundaries and the H3 res-9 grid into ref.nta / ref.h3_cell.

Reads the NTA GeoJSON snapshot (found in <lake>/raw/nta/*/ by its checksum in
ops.source_snapshot), cleans the polygons, builds the H3 grid over the padded
NYC bbox and assigns each cell the NTA containing its centroid. Writes
staging.nta + staging.h3_cell and publishes both in ONE ops.publish call.

Usage:
    python -m citypulse_spark.jobs.reference_geo --snapshot-id <uuid>
"""

from __future__ import annotations

import argparse
import glob
import hashlib
import json
import os
import sys
from uuid import UUID

from pyspark.sql import DataFrame, SparkSession
from pyspark.sql import functions as F
from pyspark.sql.window import Window

from citypulse_spark.common.run import PipelineRun, _get_db_conn, pipeline_run
from citypulse_spark.common.session import get_spark, lake_path, write_staging
from citypulse_spark.jobs.clean_collisions import (
    NYC_LAT_MAX,
    NYC_LAT_MIN,
    NYC_LON_MAX,
    NYC_LON_MIN,
)

H3_RESOLUTION = 9
# h3-java bundled in sedona-spark-shaded-4.0_2.13-1.9.1.jar is 4.1.1; bump with Sedona.
GRID_VERSION = "h3-4.1.1/nyc-bbox-v1"
METHOD_VERSION = "reference-geo-v1"
# V8's pad: full cover of the padded bbox ⊇ V8's seeded cells (publish upserts, never deletes)
# and ⊇ every cell touching the contract bbox edges.
GRID_PAD = 0.01
BOROUGHS = ("MANHATTAN", "BROOKLYN", "QUEENS", "BRONX", "STATEN ISLAND")
# GeoJSON property names of NYC DCP 2020 NTAs (dataset 9nt8-h7nd).
PROP_CODE, PROP_NAME, PROP_BORO = "nta2020", "ntaname", "boroname"


def _sha256(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def resolve_snapshot(snapshot_id: str) -> str:
    """Return the lake path of the NTA GeoJSON whose sha256 matches the snapshot."""
    conn = _get_db_conn()
    try:
        with conn.cursor() as cur:
            cur.execute(
                "SELECT source, format, checksum FROM ops.source_snapshot WHERE snapshot_id = %s",
                (snapshot_id,),
            )
            row = cur.fetchone()
    finally:
        conn.close()
    if row is None:
        raise SystemExit(f"snapshot {snapshot_id} not found in ops.source_snapshot")
    source, fmt, checksum = row
    if not source.startswith("nyc-nta-") or fmt != "geojson":
        raise SystemExit(f"snapshot {snapshot_id} is {source}/{fmt}, not an NTA GeoJSON")
    for manifest in sorted(glob.glob(os.path.join(lake_path("raw/nta"), "*", "manifest.json"))):
        with open(manifest) as f:
            if json.load(f).get("sha256") != checksum:
                continue
        path = os.path.join(os.path.dirname(manifest), "nta.geojson")
        if os.path.isfile(path) and _sha256(path) == checksum:
            return path
    raise SystemExit(f"no raw/nta/*/nta.geojson with sha256={checksum}: re-run `make ingest-nta`")


def features_df(spark: SparkSession, features: list[dict]) -> DataFrame:
    rows = []
    for feat in features:
        props = feat.get("properties") or {}
        geom = feat.get("geometry")
        rows.append((
            props.get(PROP_CODE), props.get(PROP_NAME), props.get(PROP_BORO),
            json.dumps(geom) if geom else None,
        ))
    return spark.createDataFrame(
        rows, "nta_code string, nta_name string, boro_name string, geojson string"
    )


def _reject(run: PipelineRun, df: DataFrame, cond, reason: str) -> DataFrame:
    """Count rows where cond (must be null-safe) holds, record them, and drop them."""
    n = df.filter(cond).count()
    if n:
        run.reject(reason, n)
    return df.filter(~cond)


def build_nta(df: DataFrame, run: PipelineRun) -> DataFrame:
    """Raw features → (nta_code, nta_name, borough, geom MultiPolygon/4326). Sets row counts."""
    run.rows_read = df.count()
    df = df.withColumn("nta_code", F.trim("nta_code")).withColumn("nta_name", F.trim("nta_name"))
    df = _reject(run, df, F.coalesce(F.col("nta_code") == "", F.lit(True)), "MISSING_ID")

    df = df.withColumn("borough", F.upper(F.trim("boro_name"))).withColumn(
        "geom",
        F.when(
            F.col("geojson").isNotNull(),
            F.expr(
                "ST_SetSRID(ST_Multi(ST_CollectionExtract("
                "ST_MakeValid(ST_GeomFromGeoJSON(geojson)), 3)), 4326)"
            ),
        ),
    )
    # The rejection CHECK has no borough/geometry code: UNPARSEABLE_ROW is the closest fit.
    bad = F.coalesce(~F.col("borough").isin(*BOROUGHS), F.lit(True)) | F.coalesce(
        F.expr("ST_IsEmpty(geom)"), F.lit(True)
    )
    df = _reject(run, df, bad, "UNPARSEABLE_ROW")

    w = Window.partitionBy("nta_code").orderBy("nta_name", "geojson")
    df = df.withColumn("_rn", F.row_number().over(w))
    df = _reject(run, df, F.col("_rn") > 1, "DUPLICATE_ID")

    out = df.select("nta_code", "nta_name", "borough", "geom")
    run.rows_valid = out.count()
    return out


def build_grid(spark: SparkSession) -> DataFrame:
    """Every res-9 cell intersecting the padded NYC bbox: (cell_id, resolution, geom)."""
    env = (
        f"ST_PolygonFromEnvelope({NYC_LON_MIN - GRID_PAD}, {NYC_LAT_MIN - GRID_PAD}, "
        f"{NYC_LON_MAX + GRID_PAD}, {NYC_LAT_MAX + GRID_PAD})"
    )
    return (
        spark.range(1)
        .select(F.explode(F.expr(f"ST_H3CellIDs({env}, {H3_RESOLUTION}, true)")).alias("h3"))
        .distinct()
        .select(
            F.lower(F.hex("h3")).alias("cell_id"),
            F.lit(H3_RESOLUTION).cast("smallint").alias("resolution"),
            F.expr("ST_SetSRID(ST_H3ToGeom(array(h3))[0], 4326)").alias("geom"),
        )
    )


def assign_nta(cells: DataFrame, nta: DataFrame) -> DataFrame:
    """Add nta_code/borough from the NTA containing each cell centroid (ties → lowest code)."""
    hits = (
        cells.select("cell_id", F.expr("ST_Centroid(geom)").alias("centroid"))
        .join(
            F.broadcast(nta.select("nta_code", "borough", F.col("geom").alias("nta_geom"))),
            F.expr("ST_Intersects(nta_geom, centroid)"),
        )
        .select("cell_id", "nta_code", "borough")
    ).cache()
    n_ties = hits.groupBy("cell_id").count().filter("count > 1").count()
    print(f"NTA assignment: {n_ties} cells matched >1 NTA (lowest nta_code kept)", file=sys.stderr)
    w = Window.partitionBy("cell_id").orderBy("nta_code")
    best = (
        hits.withColumn("_rn", F.row_number().over(w))
        .filter("_rn = 1")
        .drop("_rn")
    )
    return cells.join(best, "cell_id", "left")


def _ewkb(col: str):
    # Hex EWKB is lossless; stringtype=unspecified lets Postgres cast it to geometry.
    return F.expr(f"hex(ST_AsEWKB({col}))").alias(col)


def run_job(spark: SparkSession, snapshot_id: str) -> UUID:
    path = resolve_snapshot(snapshot_id)  # before pipeline_run: a bad id leaves no FAILED run
    with open(path) as f:
        features = json.load(f)["features"]

    with pipeline_run(
        job="reference_geo",
        snapshot_id=snapshot_id,
        method_version=METHOD_VERSION,
        grid_version=GRID_VERSION,
        h3_resolution=H3_RESOLUTION,
        publish=("ref.nta", "ref.h3_cell"),
    ) as run:
        nta = build_nta(features_df(spark, features), run).cache()
        cells = assign_nta(build_grid(spark), nta).cache()
        run_id = F.lit(str(run.run_id)).alias("run_id")

        write_staging(nta.select("nta_code", "nta_name", "borough", _ewkb("geom"), run_id), "nta")
        write_staging(
            cells.select(
                "cell_id", "resolution", _ewkb("geom"), "nta_code", "borough",
                F.lit(GRID_VERSION).alias("grid_version"), run_id,
            ),
            "h3_cell",
        )

        n_cells = cells.count()
        n_with = cells.filter(F.col("nta_code").isNotNull()).count()
        print(
            f"reference_geo: {run.rows_valid} NTAs ({run.rows_rejected} rejected), "
            f"{n_cells:,} cells, {n_with:,} with NTA ({100 * n_with / n_cells:.1f}%), "
            f"grid {GRID_VERSION}, run {run.run_id}",
            file=sys.stderr,
        )
    return run.run_id


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--snapshot-id", required=True, type=UUID,
                        help="NTA snapshot UUID from ops.source_snapshot (make ingest-nta)")
    args = parser.parse_args()

    spark = get_spark("citypulse-reference-geo")
    try:
        run_job(spark, str(args.snapshot_id))
    finally:
        spark.stop()


if __name__ == "__main__":
    main()
