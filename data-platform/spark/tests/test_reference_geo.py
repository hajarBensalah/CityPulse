"""Tests for reference_geo: NTA cleaning, H3 grid, centroid assignment, and the DB load.

Unit tests are marked `sedona` (need the jars, no DB): `make test-sedona`.
DB tests are marked `db` (need PostGIS + an NTA snapshot + the week-2 clean
collisions in the lake): `make test-db`.
"""

from __future__ import annotations

import glob
import os
import re
from uuid import uuid4

import pytest
from pyspark.sql import functions as F

from citypulse_spark.common.run import PipelineRun
from citypulse_spark.jobs.clean_collisions import (
    NYC_LAT_MAX,
    NYC_LAT_MIN,
    NYC_LON_MAX,
    NYC_LON_MIN,
)
from citypulse_spark.jobs.reference_geo import (
    GRID_VERSION,
    assign_nta,
    build_grid,
    build_nta,
    features_df,
)


@pytest.fixture(scope="module")
def spark():
    from citypulse_spark.common.session import get_spark

    session = get_spark("citypulse-test-reference-geo")
    yield session
    session.stop()


@pytest.fixture(scope="module")
def grid(spark):
    return build_grid(spark).cache()


def _square(x0, y0, x1, y1):
    return {"type": "Polygon", "coordinates": [[[x0, y0], [x1, y0], [x1, y1], [x0, y1], [x0, y0]]]}


def _feat(code, name, boro, geom):
    return {"properties": {"nta2020": code, "ntaname": name, "boroname": boro}, "geometry": geom}


# Two adjacent ~0.01° squares in lower Manhattan / Brooklyn.
A = _square(-74.00, 40.70, -73.99, 40.71)
B = _square(-73.99, 40.70, -73.98, 40.71)
GOOD = [_feat("BK0001", "Alpha", "Brooklyn", A), _feat("MN0001", "Beta", " manhattan ", B)]


def _cells_of(spark, points):
    df = spark.createDataFrame(points, "lon double, lat double")
    return [
        r[0]
        for r in df.select(F.expr("lower(hex(ST_H3CellIDs(ST_Point(lon, lat), 9, false)[0]))"))
        .collect()
    ]


@pytest.mark.sedona
class TestBuildNta:
    def test_bad_rows_rejected_by_reason(self, spark):
        bad = [
            _feat(None, "No code", "Queens", A),
            _feat("  ", "Blank code", "Queens", A),
            _feat("XX0001", "Jersey", "Hudson", A),
            _feat("XX0002", "No geom", "Bronx", None),
            _feat("XX0003", "Point", "Bronx", {"type": "Point", "coordinates": [-73.9, 40.8]}),
            _feat("BK0001", "Alpha", "Brooklyn", A),  # duplicate code
        ]
        run = PipelineRun(uuid4(), conn=None)
        out = build_nta(features_df(spark, GOOD + bad), run)

        assert run.rejections == {"MISSING_ID": 2, "UNPARSEABLE_ROW": 3, "DUPLICATE_ID": 1}
        assert (run.rows_read, run.rows_valid) == (8, 2)
        assert run.rows_valid + run.rows_rejected == run.rows_read
        assert sorted(r.nta_code for r in out.collect()) == ["BK0001", "MN0001"]

    def test_borough_upper_and_multipolygon_4326(self, spark):
        run = PipelineRun(uuid4(), conn=None)
        rows = (
            build_nta(features_df(spark, GOOD), run)
            .select("nta_code", "borough", F.expr("GeometryType(geom)"), F.expr("ST_SRID(geom)"))
            .collect()
        )
        assert {r[0]: tuple(r[1:]) for r in rows} == {
            "BK0001": ("BROOKLYN", "MULTIPOLYGON", 4326),
            "MN0001": ("MANHATTAN", "MULTIPOLYGON", 4326),
        }

    def test_invalid_polygon_is_made_valid(self, spark):
        bowtie = {"type": "Polygon", "coordinates": [
            [[-74.0, 40.7], [-73.99, 40.71], [-73.99, 40.7], [-74.0, 40.71], [-74.0, 40.7]]
        ]}
        run = PipelineRun(uuid4(), conn=None)
        out = build_nta(features_df(spark, [_feat("QN0001", "Bow", "Queens", bowtie)]), run)
        r = out.select(F.expr("ST_IsValid(geom)"), F.expr("GeometryType(geom)")).first()
        assert tuple(r) == (True, "MULTIPOLYGON")
        assert run.rejections == {}


@pytest.mark.sedona
class TestGrid:
    def test_cell_format(self, grid):
        rows = grid.select(
            "cell_id", "resolution", F.expr("GeometryType(geom)"), F.expr("ST_SRID(geom)")
        ).collect()
        assert len(rows) > 20_000
        assert all(re.fullmatch(r"[0-9a-f]{15}", r[0]) for r in rows)
        assert {tuple(r[1:]) for r in rows} == {(9, "POLYGON", 4326)}
        assert len({r[0] for r in rows}) == len(rows)

    def test_full_bbox_coverage(self, spark, grid):
        """Every point of the contract bbox, edges and corners included, falls in a grid cell."""
        n = 60
        pts = [
            (NYC_LON_MIN + (NYC_LON_MAX - NYC_LON_MIN) * i / n,
             NYC_LAT_MIN + (NYC_LAT_MAX - NYC_LAT_MIN) * j / n)
            for i in range(n + 1) for j in range(n + 1)
        ]
        ids = {r.cell_id for r in grid.select("cell_id").collect()}
        assert set(_cells_of(spark, pts)) <= ids


@pytest.mark.sedona
class TestAssignNta:
    def test_centroid_assignment_and_null_outside(self, spark, grid):
        run = PipelineRun(uuid4(), conn=None)
        nta = build_nta(features_df(spark, GOOD), run)
        out = {r.cell_id: (r.nta_code, r.borough) for r in assign_nta(grid, nta).collect()}

        in_a, in_b, outside = _cells_of(
            spark, [(-73.995, 40.705), (-73.985, 40.705), (-74.15, 40.55)]
        )
        assert out[in_a] == ("BK0001", "BROOKLYN")
        assert out[in_b] == ("MN0001", "MANHATTAN")
        assert out[outside] == (None, None)
        assert len(out) == grid.count()  # left join: no cell lost or duplicated

    def test_tie_goes_to_lowest_code(self, spark, grid):
        run = PipelineRun(uuid4(), conn=None)
        nta = build_nta(features_df(spark, [
            _feat("QN0002", "Second", "Queens", A), _feat("QN0001", "First", "Queens", A),
        ]), run)
        (cell,) = _cells_of(spark, [(-73.995, 40.705)])
        out = assign_nta(grid, nta).filter(F.col("cell_id") == cell).collect()
        assert [(r.nta_code, r.borough) for r in out] == [("QN0001", "QUEENS")]


# ── DB: real load + crash coverage ─────────────────────────────────────────

needs_db = pytest.mark.skipif(not os.environ.get("PGPASSWORD"), reason="PGPASSWORD not set")


def _query(sql, params=()):
    from citypulse_spark.common.run import _get_db_conn

    conn = _get_db_conn()
    try:
        with conn.cursor() as cur:
            cur.execute(sql, params)
            return cur.fetchall()
    finally:
        conn.close()


@pytest.mark.db
@needs_db
def test_run_twice_is_idempotent(spark):
    from citypulse_spark.jobs.reference_geo import run_job

    snap = _query(
        "SELECT snapshot_id FROM ops.source_snapshot WHERE source LIKE 'nyc-nta-%%' "
        "ORDER BY retrieved_at DESC LIMIT 1"
    )
    if not snap:
        pytest.skip("no NTA snapshot: run `make ingest-nta`")

    counts = []
    for _ in range(2):
        run_id = run_job(spark, str(snap[0][0]))
        counts.append(_query(
            "SELECT (SELECT count(*) FROM ref.nta), (SELECT count(*) FROM ref.h3_cell), "
            "(SELECT count(*) FROM ref.h3_cell WHERE grid_version <> %s)", (GRID_VERSION,)
        )[0])
        assert _query("SELECT status FROM ops.pipeline_run WHERE run_id = %s",
                      (str(run_id),)) == [("SUCCESS",)]
        published = _query(
            "SELECT table_name FROM ops.published_run WHERE run_id = %s ORDER BY 1",
            (str(run_id),),
        )
        assert published == [("ref.h3_cell",), ("ref.nta",)]
        assert _query("SELECT (SELECT count(*) FROM staging.nta WHERE run_id = %s) + "
                      "(SELECT count(*) FROM staging.h3_cell WHERE run_id = %s)",
                      (str(run_id), str(run_id))) == [(0,)]

    assert counts[0] == counts[1]
    assert counts[0][2] == 0  # every row, V8's seed included, was rewritten by this grid


@pytest.mark.db
@needs_db
def test_located_crashes_all_map_to_a_cell(spark):
    """100% of week-2 LOCATED crashes land in ref.h3_cell; report the null-NTA share."""
    from citypulse_spark.common.session import lake_path

    snaps = sorted(glob.glob(os.path.join(lake_path("clean/collisions"), "snapshot=*")),
                   key=os.path.getmtime)
    if not snaps:
        pytest.skip("no clean collisions in the lake: run `make clean`")

    located = (
        spark.read.parquet(snaps[-1])
        .filter(F.col("location_status") == "LOCATED")
        .select(F.expr(
            "lower(hex(ST_H3CellIDs(ST_Point(CAST(longitude AS DOUBLE), "
            "CAST(latitude AS DOUBLE)), 9, false)[0]))"
        ).alias("cell_id"))
    )
    ref = spark.createDataFrame(
        _query("SELECT cell_id, nta_code FROM ref.h3_cell"), "cell_id string, nta_code string"
    )
    j = located.join(ref.withColumn("hit", F.lit(True)), "cell_id", "left")
    stats = j.agg(
        F.count("*").alias("n"),
        F.sum(F.when(F.col("hit").isNull(), 1).otherwise(0)).alias("missing"),
        F.sum(F.when(F.col("hit") & F.col("nta_code").isNull(), 1).otherwise(0)).alias("null_nta"),
    ).first()
    print(f"\nCOVERAGE {os.path.basename(snaps[-1])}: located={stats.n:,} "
          f"missing_cell={stats.missing:,} null_nta={stats.null_nta:,} "
          f"({100 * stats.null_nta / stats.n:.2f}%)")
    assert stats.n > 0
    assert stats.missing == 0
