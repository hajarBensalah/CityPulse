"""Tests for the collisions job: clean Parquet → hotspots facts.

Unit tests are marked `sedona` (need the jars, no DB): `make test-sedona`.
The DB test is marked `db` (needs PostGIS, ref.h3_cell and a clean snapshot
in the lake): `make test-db`.
"""

from __future__ import annotations

import glob
import hashlib
import itertools
import os
from datetime import date, datetime

import pytest
from pyspark.sql import Row
from pyspark.sql import functions as F

from citypulse_spark.jobs.collisions import (
    build_facts,
    crash_point,
    month_completeness,
    prepare,
    reconcile,
    street_month_fact,
)
from citypulse_spark.jobs.reference_geo import GRID_VERSION


@pytest.fixture(scope="module")
def spark():
    from citypulse_spark.common.session import get_spark

    session = get_spark("citypulse-test-collisions")
    yield session
    session.stop()


JAN = date(2026, 1, 1)
# Points inside the NYC bbox, far enough apart to be in different res-9 cells.
P1 = (-73.995, 40.705)
P2 = (-73.950, 40.650)


_CID = itertools.count(1)


def _crash(month=JAN, borough="BROOKLYN", point=P1, status="LOCATED", injured=0, killed=0,
           cyc_inj=0, cyc_kil=0, ped_inj=0, moto_inj=0, on="ATLANTIC AVENUE", cross=None,
           factor="Driver Inattention", vehicle="Sedan", collision_id=None, crash_datetime=None):
    lon, lat = point if point else (None, None)
    if crash_datetime is None:
        crash_datetime = datetime(month.year, month.month, 1, 12, 30, 0)
    if collision_id is None:
        # Source IDs are 32-char hex hashes (TEXT), not numbers; mimic that here.
        collision_id = f"{next(_CID):032x}"
    return Row(collision_id=collision_id, month=month, crash_datetime=crash_datetime,
               borough=borough, longitude=lon, latitude=lat, location_status=status,
               persons_injured=injured, persons_killed=killed,
               pedestrians_injured=ped_inj, cyclist_injured=cyc_inj, cyclist_killed=cyc_kil,
               motorist_injured=moto_inj, on_street_name=on, cross_street_name=cross,
               contributing_factor_vehicle_1=factor, vehicle_type_code_1=vehicle)


SCHEMA = (
    "collision_id string, month date, crash_datetime timestamp, borough string, "
    "longitude double, latitude double, location_status string, "
    "persons_injured int, persons_killed int, "
    "pedestrians_injured int, cyclist_injured int, cyclist_killed int, motorist_injured int, "
    "on_street_name string, cross_street_name string, "
    "contributing_factor_vehicle_1 string, vehicle_type_code_1 string"
)


def _df(spark, rows):
    return spark.createDataFrame(rows, SCHEMA)


def _grid(spark, points):
    """Grid holding exactly the cells of `points`."""
    return spark.createDataFrame([Row(lon=x, lat=y) for x, y in points]).select(F.expr(
        "lower(hex(ST_H3CellIDs(ST_Point(lon, lat), 9, false)[0]))"
    ).alias("cell_id"))


@pytest.mark.sedona
class TestCellMonthFact:
    def test_classes_exclusive_and_cyclist_is_a_subset(self, spark):
        rows = [
            _crash(killed=1, injured=2, cyc_kil=1),   # fatal (+ cyclist)
            _crash(injured=1, cyc_inj=1),             # injury (+ cyclist)
            _crash(injured=3),                        # injury
            _crash(),                                 # no injury
        ]
        crashes = prepare(_df(spark, rows), _grid(spark, [P1]))
        per_crash = crashes.select((F.col("n_fatal") + F.col("n_injury") + F.col("n_no_injury"))
                                   .alias("s")).collect()
        assert [r.s for r in per_crash] == [1, 1, 1, 1]

        (r,) = build_facts(crashes)["cell_month_fact"].collect()
        assert (r.n_fatal, r.n_injury, r.n_no_injury, r.n_cyclist_hurt) == (1, 2, 1, 2)
        assert r.n_cyclist_hurt <= r.n_fatal + r.n_injury + r.n_no_injury

    def test_cell_missing_from_grid_is_unlocated(self, spark):
        rows = [_crash(point=P1), _crash(point=P2)]
        crashes = prepare(_df(spark, rows), _grid(spark, [P1]))  # P2's cell not in grid
        facts = build_facts(crashes)
        assert facts["cell_month_fact"].count() == 1
        (u,) = facts["unlocated_month"].collect()
        assert (u.n_unlocated, u.n_total) == (1, 2)


@pytest.mark.sedona
class TestUnlocatedMonth:
    def test_null_borough_becomes_unknown(self, spark):
        rows = [_crash(borough=None, point=None, status="UNLOCATED"), _crash(borough="QUEENS")]
        um = {r.borough: (r.n_unlocated, r.n_total)
              for r in build_facts(prepare(_df(spark, rows), _grid(spark, [P1])))
              ["unlocated_month"].collect()}
        assert um == {"UNKNOWN": (1, 1), "QUEENS": (0, 1)}


def _monthly(spark, counts):
    """Crashes with `counts[month]` rows per month (only month matters)."""
    rows = [_crash(month=m) for m, n in counts.items() for _ in range(n)]
    return prepare(_df(spark, rows), _grid(spark, [P1]))


@pytest.mark.sedona
class TestMonthCompleteness:
    def test_rule_against_synthetic_baseline(self, spark):
        counts = {date(2023, 1, 1): 10, date(2024, 1, 1): 30, date(2025, 1, 1): 20,  # median 20
                  date(2026, 1, 1): 9,                                             # 9 < 10
                  date(2019, 1, 1): 10}  # pre-2023: same Jan baseline; 10 is not < 10
        out = {r.month: (r.n_crashes, float(r.baseline_median), r.status)
               for r in month_completeness(_monthly(spark, counts)).collect()}
        assert out[date(2026, 1, 1)] == (9, 20.0, "INCOMPLETE_MONTH")
        assert out[date(2019, 1, 1)] == (10, 20.0, "COMPLETE")
        assert out[date(2024, 1, 1)] == (30, 20.0, "COMPLETE")

    def test_even_baseline_keeps_one_decimal(self, spark):
        counts = {date(2023, 3, 1): 3, date(2024, 3, 1): 4}   # 2025-03 absent → median 3.5
        mc = month_completeness(_monthly(spark, counts))
        out = {r.month: r.baseline_median for r in mc.collect()}
        assert str(out[date(2023, 3, 1)]) == "3.5"

    def test_month_without_baseline_fails(self, spark):
        with pytest.raises(Exception, match="no 2023-2025 baseline"):  # Spark raise_error
            month_completeness(_monthly(spark, {date(2026, 4, 1): 5})).collect()


@pytest.mark.sedona
class TestStreetMonthFact:
    def test_location_type_and_exclusions(self, spark):
        rows = [
            _crash(on="ATLANTIC AVENUE", cross="FLATBUSH AVENUE"),
            _crash(on="ATLANTIC AVENUE"),
            _crash(on=None, cross="FLATBUSH AVENUE"),   # no on_street → excluded
        ]
        out = street_month_fact(prepare(_df(spark, rows), _grid(spark, [P1]))).collect()
        assert {(r.location_type, r.cross_street_name) for r in out} == {
            ("INTERSECTION", "FLATBUSH AVENUE"), ("MIDBLOCK", None)}
        assert sum(r.n_no_injury for r in out) == 2  # the no-on_street crash is excluded

    def test_location_key_is_deterministic_contract_hash(self, spark):
        rows = [_crash(on="atlantic avenue", cross="Flatbush Avenue"), _crash(on="ATLANTIC AVENUE")]
        crashes = prepare(_df(spark, rows), _grid(spark, [P1]))
        keys = {r.location_type: r.location_key for r in street_month_fact(crashes).collect()}
        again = {r.location_type: r.location_key for r in street_month_fact(crashes).collect()}

        def h(s):
            return hashlib.sha256(s.encode("utf-8")).hexdigest()[:16]

        assert keys == again
        assert keys["INTERSECTION"] == h("INTERSECTION|BROOKLYN|ATLANTIC AVENUE|FLATBUSH AVENUE")
        assert keys["MIDBLOCK"] == h("MIDBLOCK|BROOKLYN|ATLANTIC AVENUE|")


@pytest.mark.sedona
class TestReconcile:
    def _facts(self, spark):
        rows = [_crash(killed=1), _crash(point=P2), _crash(point=None, status="UNLOCATED"),
                _crash(month=date(2026, 2, 1), injured=1),
                *[_crash(month=date(y, m, 1)) for y in (2023, 2024, 2025) for m in (1, 2)]]
        crashes = prepare(_df(spark, rows), _grid(spark, [P1]))
        return crashes, build_facts(crashes)

    def test_consistent_facts_pass(self, spark):
        crashes, facts = self._facts(spark)
        reconcile(crashes, facts)

    def test_missing_fact_row_fails(self, spark):
        crashes, facts = self._facts(spark)
        facts["cell_month_fact"] = facts["cell_month_fact"].filter(F.col("month") != JAN)
        with pytest.raises(ValueError, match="2026-01-01"):
            reconcile(crashes, facts)


@pytest.mark.sedona
class TestCrashPoint:
    def test_count_per_cell_month_equals_cell_month_fact_totals(self, spark):
        rows = [
            _crash(killed=1),                         # fatal, P1
            _crash(injured=2),                        # injury, P1
            _crash(),                                 # no injury, P1
            _crash(point=P2, injured=1),              # P2 cell not in grid → unlocated
            _crash(point=None, status="UNLOCATED"),   # unlocated
        ]
        crashes = prepare(_df(spark, rows), _grid(spark, [P1]))
        facts = build_facts(crashes)
        cp = facts["crash_point"]
        assert cp.count() == 3  # only located, in-grid crashes become points
        assert {r.severity for r in cp.collect()} == {"fatal", "injury", "no_injury"}

        points = {(r.cell_id, r.m): r.c for r in cp
                  .withColumn("m", F.trunc("crash_date", "month").cast("date"))
                  .groupBy("cell_id", "m").count().withColumnRenamed("count", "c").collect()}
        totals = {(r.cell_id, r.month): r.n_fatal + r.n_injury + r.n_no_injury
                  for r in facts["cell_month_fact"].collect()}
        assert points == totals

    def test_point_carries_victims_factor_vehicle_and_geometry(self, spark):
        rows = [_crash(killed=1, ped_inj=1, factor="Failure to Yield Right-of-Way",
                       vehicle="Taxi", on="ATLANTIC AVENUE", cross="FLATBUSH AVENUE")]
        (r,) = crash_point(prepare(_df(spark, rows), _grid(spark, [P1]))).collect()
        assert r.severity == "fatal" and r.n_killed == 1 and r.n_ped_injured == 1
        assert r.factor_1 == "Failure to Yield Right-of-Way" and r.vehicle_type_1 == "Taxi"
        assert r.on_street == "ATLANTIC AVENUE" and r.cross_street == "FLATBUSH AVENUE"
        assert isinstance(r.geom, str) and r.geom  # hex EWKB, cast to geometry on publish


# ── DB: real load, twice ───────────────────────────────────────────────────

needs_db = pytest.mark.skipif(not os.environ.get("PGPASSWORD"), reason="PGPASSWORD not set")

# Alphabetical (published_run query below orders by table_name).
FACT_TABLES = ["hotspots.cell_month_fact", "hotspots.crash_point",
               "hotspots.month_completeness", "hotspots.street_month_fact",
               "hotspots.unlocated_month"]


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
    from citypulse_spark.common.session import lake_path
    from citypulse_spark.jobs.collisions import run_job

    # Real snapshot only: publish replaces whole months, so synthetic data would
    # overwrite real published facts.
    snaps = [os.path.basename(p).split("=", 1)[1]
             for p in glob.glob(os.path.join(lake_path("clean/collisions"), "snapshot=*"))]
    known = [s for s in snaps if _query(
        "SELECT 1 FROM ops.source_snapshot WHERE snapshot_id = %s", (s,))]
    if not known:
        pytest.skip("no clean collisions snapshot: run `make clean`")

    counts = []
    for _ in range(2):
        run_id = str(run_job(spark, known[0]))
        counts.append(_query("SELECT " + ", ".join(
            f"(SELECT count(*) FROM {t})" for t in FACT_TABLES
        ) + ", (SELECT sum(n_crashes) FROM hotspots.month_completeness)")[0])
        assert _query("SELECT status, grid_version FROM ops.pipeline_run WHERE run_id = %s",
                      (run_id,)) == [("SUCCESS", GRID_VERSION)]
        assert _query("SELECT table_name FROM ops.published_run WHERE run_id = %s ORDER BY 1",
                      (run_id,)) == [(t,) for t in FACT_TABLES]
        assert _query("SELECT " + " + ".join(
            f"(SELECT count(*) FROM staging.{t.split('.')[1]} WHERE run_id = %s)"
            for t in FACT_TABLES), (run_id,) * len(FACT_TABLES)) == [(0,)]

    assert counts[0] == counts[1]
    assert all(c > 0 for c in counts[0])
