"""Tests for the gistar job: cell_month_fact → cell_gistar + cluster.

Unit tests are marked `sedona` (need the jars, no DB): `make test-sedona`.
The DB test is marked `db` (needs PostGIS with published collisions facts and
the grid): `make test-db`.
"""

from __future__ import annotations

import hashlib
import math
import os
import random
from datetime import date

import pytest
from pyspark.sql import Row
from pyspark.sql import functions as F

from citypulse_spark.jobs.gistar import (
    VARIABLES,
    WINDOWS,
    bh_significant,
    check_outputs,
    cluster_id,
    connected_components,
    gistar,
    ring_pairs,
    universe_values,
    window_bounds,
)
from citypulse_spark.jobs.reference_geo import GRID_VERSION


@pytest.fixture(scope="module")
def spark():
    from citypulse_spark.common.session import get_spark

    session = get_spark("citypulse-test-gistar")
    yield session
    session.stop()


# A real res-9 cell in Brooklyn, its first ring, and one cell far away (Staten Island).
CENTER_PT = (-73.990, 40.693)
FAR_PT = (-74.150, 40.580)


@pytest.fixture(scope="module")
def cells(spark):
    """(center, [6 ring cells], far) as lowercase hex ids."""
    def cell(lon, lat):
        return spark.range(1).select(F.expr(
            f"lower(hex(ST_H3CellIDs(ST_Point({lon}, {lat}), 9, false)[0]))")).first()[0]

    center, far = cell(*CENTER_PT), cell(*FAR_PT)
    ring = [r[0] for r in spark.range(1).select(F.explode(F.expr(
        f"ST_H3KRing(CAST(conv('{center}', 16, 10) AS BIGINT), 1, true)")).alias("h")).select(
        F.lower(F.hex("h"))).collect()]
    assert len(ring) == 6 and center not in ring
    return center, sorted(ring), far


def _values(spark, xs: dict[str, int], window="last36m", variable="n_fatal"):
    return spark.createDataFrame(
        [Row(time_window=window, variable=variable, cell_id=c, x=x) for c, x in xs.items()],
        "time_window string, variable string, cell_id string, x long",
    )


def _grid(spark, ids, nta=None):
    return spark.createDataFrame([Row(cell_id=c, nta_code=nta) for c in ids],
                                 "cell_id string, nta_code string")


def _scores(df):
    return {r.cell_id: (r.z_score, r.p_value) for r in df.collect()}


# ── windows ────────────────────────────────────────────────────────────────

def test_window_bounds():
    b = window_bounds(date(2026, 11, 1))
    assert b["last36m"] == (date(2023, 12, 1), date(2026, 11, 1))
    assert b["2023"] == (date(2023, 1, 1), date(2023, 12, 1))
    assert b["2026"] == (date(2026, 1, 1), date(2026, 12, 1))
    assert set(b) == set(WINDOWS)
    # 36 months inclusive, crossing a year boundary from January.
    assert window_bounds(date(2026, 1, 1))["last36m"][0] == date(2023, 2, 1)


# ── weights ────────────────────────────────────────────────────────────────

@pytest.mark.sedona
class TestWeights:
    def test_self_included_and_ring_k1(self, spark, cells):
        center, ring, far = cells
        pairs = ring_pairs(_grid(spark, [center, *ring, far]))
        nbrs = {r.nbr_id for r in pairs.filter(F.col("cell_id") == center).collect()}
        assert nbrs == {center, *ring}                 # Gi*: the cell is its own neighbour
        assert {r.nbr_id for r in pairs.filter(F.col("cell_id") == far).collect()} == {far}

    def test_pairs_stay_inside_the_given_cells(self, spark, cells):
        center, ring, _ = cells
        pairs = ring_pairs(_grid(spark, [center, ring[0]]))
        assert {(r.cell_id, r.nbr_id) for r in pairs.collect()} == {
            (center, center), (center, ring[0]), (ring[0], center), (ring[0], ring[0])}


# ── Gi* ────────────────────────────────────────────────────────────────────

@pytest.mark.sedona
class TestGiStar:
    """Universe of 8 cells: center=4, its 6 ring cells=1, one isolated far cell=0.

    n=8, Σx=10, x̄=1.25, Σx²=22, S²=22/8−1.25²=1.1875.
    Gi*_i = (Σ_j w_ij x_j − x̄ W_i) / (S √((n W_i − W_i²)/(n−1))), binary w, self included.
    """

    S = math.sqrt(1.1875)

    @pytest.fixture(scope="class")
    def scored(self, spark, cells):
        center, ring, far = cells
        xs = {center: 4, **{c: 1 for c in ring}, far: 0}
        pairs = ring_pairs(_grid(spark, xs))
        return _scores(gistar(_values(spark, xs), pairs))

    def test_center_by_hand(self, scored, cells):
        # W=7 (self + 6), local sum 10 → num 1.25, √((56−49)/7)=1.
        z, p = scored[cells[0]]
        assert z == pytest.approx(1.25 / self.S, abs=1e-6)
        assert z == pytest.approx(1.1470787, abs=1e-6)
        assert p == pytest.approx(0.2513491, abs=1e-6)      # 2·(1−Φ(1.1470787))

    def test_ring_cell_by_hand(self, scored, cells):
        # Each ring cell: self + center + 2 ring neighbours → W=4, local sum 1+4+2=7.
        z, _ = scored[cells[1][0]]
        assert z == pytest.approx((7 - 1.25 * 4) / (self.S * math.sqrt((8 * 4 - 16) / 7)),
                                  abs=1e-6)

    def test_cell_with_no_neighbour_in_universe(self, scored, cells):
        # Only itself: W=1 → z = (x − x̄)/S, finite.
        z, p = scored[cells[2]]
        assert z == pytest.approx(-1.25 / self.S, abs=1e-6)
        assert 0 < p < 1

    def test_constant_family_gives_z0_p1(self, spark, cells):
        center, ring, far = cells
        xs = {c: 0 for c in [center, *ring, far]}
        out = _scores(gistar(_values(spark, xs), ring_pairs(_grid(spark, xs))))
        assert set(out.values()) == {(0.0, 1.0)}

    def test_families_are_independent(self, spark, cells):
        center, ring, far = cells
        xs = {center: 4, **{c: 1 for c in ring}, far: 0}
        zeros = _values(spark, {c: 0 for c in xs}, "2024", "n_injury")
        both = _values(spark, xs).unionByName(zeros)
        out = gistar(both, ring_pairs(_grid(spark, xs)))
        z = {(r.time_window, r.variable, r.cell_id): r.z_score for r in out.collect()}
        assert z[("last36m", "n_fatal", center)] == pytest.approx(1.1470787, abs=1e-6)
        assert z[("2024", "n_injury", center)] == 0.0


# ── universe ───────────────────────────────────────────────────────────────

@pytest.mark.sedona
class TestUniverse:
    def test_nta_or_crash_in_window(self, spark, cells):
        center, ring, far = cells
        grid = spark.createDataFrame(
            [Row(cell_id=center, nta_code="BK0101"),       # NTA, no crash → in, zeros
             Row(cell_id=ring[0], nta_code=None),          # crash in 2024 only
             Row(cell_id=ring[1], nta_code=None),          # no NTA, no crash → never in
             Row(cell_id=far, nta_code=None)],             # crash in 2025 only
            "cell_id string, nta_code string")
        cmf = spark.createDataFrame(
            [Row(cell_id=ring[0], month=date(2024, 3, 1), n_fatal=1, n_injury=2,
                 n_no_injury=0, n_cyclist_hurt=1),
             Row(cell_id=far, month=date(2025, 7, 1), n_fatal=0, n_injury=0,
                 n_no_injury=3, n_cyclist_hurt=0)],
            "cell_id string, month date, n_fatal int, n_injury int, n_no_injury int, "
            "n_cyclist_hurt int")
        vals = universe_values(cmf, grid, window_bounds(date(2026, 11, 1)))
        cells_by = {}
        for r in vals.collect():
            cells_by.setdefault((r.time_window, r.variable), {})[r.cell_id] = r.x

        assert set(cells_by) == {(w, v) for w in WINDOWS for v in VARIABLES}
        assert cells_by[("2024", "n_injury")] == {center: 0, ring[0]: 2}
        assert cells_by[("2025", "n_no_injury")] == {center: 0, far: 3}
        assert cells_by[("2023", "n_fatal")] == {center: 0}
        assert cells_by[("last36m", "n_fatal")] == {center: 0, ring[0]: 1, far: 0}
        assert all(ring[1] not in d for d in cells_by.values())


# ── Benjamini–Hochberg ─────────────────────────────────────────────────────

def _bh_reference(ps: list[float], alpha: float) -> list[bool]:
    """Textbook BH (= statsmodels fdr_bh): largest k with p_(k) <= k/m·α; reject p <= p_(k)."""
    m = len(ps)
    srt = sorted(ps)
    k = max((i for i in range(1, m + 1) if srt[i - 1] <= i / m * alpha), default=0)
    return [k > 0 and p <= srt[k - 1] for p in ps]


@pytest.mark.sedona
def test_bh_matches_reference(spark):
    rnd = random.Random(7)
    rows, expected = [], {}
    for fam in range(4):
        m = 300
        # Mix of tiny p-values, ties and uniform noise so k lands mid-list.
        ps = ([rnd.uniform(0, 0.002) for _ in range(20)] + [0.004] * 5
              + [rnd.random() for _ in range(m - 25)])
        for i, (p, sig) in enumerate(zip(ps, _bh_reference(ps, 0.05), strict=True)):
            rows.append(Row(time_window="2024", variable=VARIABLES[fam], cell_id=f"c{i:04d}",
                            p_value=p))
            expected[(VARIABLES[fam], f"c{i:04d}")] = sig
    df = spark.createDataFrame(rows)
    got = {(r.variable, r.cell_id): r.significant for r in bh_significant(df, 0.05).collect()}
    assert got == expected
    assert 0 < sum(expected.values()) < len(expected)


@pytest.mark.sedona
def test_bh_nothing_significant(spark):
    df = spark.createDataFrame([Row(time_window="2024", variable="n_fatal", cell_id=f"c{i}",
                                    p_value=0.5) for i in range(10)])
    assert not any(r.significant for r in bh_significant(df, 0.05).collect())


# ── clusters ───────────────────────────────────────────────────────────────

def test_connected_components():
    edges = [("a", "b"), ("b", "c"), ("x", "y")]
    comps = connected_components(["a", "b", "c", "d", "x", "y"], edges)
    assert sorted(map(sorted, comps)) == [["a", "b", "c"], ["d"], ["x", "y"]]


def test_cluster_id_contract_format_and_order_independent():
    ids = ["892a100d6bbffff", "892a100d67bffff"]
    expected = hashlib.sha256(
        b"last36m|n_fatal|892a100d67bffff,892a100d6bbffff").hexdigest()[:16]
    assert cluster_id("last36m", "n_fatal", ids) == expected
    assert cluster_id("last36m", "n_fatal", list(reversed(ids))) == expected
    assert cluster_id("2024", "n_fatal", ids) != expected


# ── output checks ──────────────────────────────────────────────────────────

def _scored(spark, rows):
    return spark.createDataFrame(rows, "time_window string, variable string, cell_id string, "
                                       "z_score double, p_value double")


@pytest.mark.sedona
class TestChecks:
    def _ok(self):
        rows = [Row(time_window=w, variable=v, cell_id=c, z_score=1.0, p_value=0.3)
                for w in WINDOWS for v in VARIABLES for c in ("a", "b")]
        members = [(w, "n_fatal", "k" + w, ["a"]) for w in WINDOWS]
        return rows, {w: 2 for w in WINDOWS}, members

    def test_valid_outputs_pass(self, spark):
        rows, sizes, members = self._ok()
        check_outputs(_scored(spark, rows), sizes, members)

    def test_nan_fails(self, spark):
        rows, sizes, members = self._ok()
        rows[0] = rows[0].asDict() | {"z_score": float("nan")}
        with pytest.raises(ValueError, match="non-finite"):
            check_outputs(_scored(spark, [Row(**r) if isinstance(r, dict) else r
                                          for r in rows]), sizes, members)

    def test_row_count_must_equal_universe(self, spark):
        rows, sizes, members = self._ok()
        with pytest.raises(ValueError, match="universe"):
            check_outputs(_scored(spark, rows[1:]), sizes, members)

    def test_missing_variable_fails(self, spark):
        rows, sizes, members = self._ok()
        with pytest.raises(ValueError, match="universe"):
            check_outputs(_scored(spark, [r for r in rows if r.variable != "n_cyclist_hurt"]),
                          sizes, members)

    def test_cluster_cell_must_have_positive_z(self, spark):
        rows, sizes, members = self._ok()
        rows = [r if r.cell_id != "a" or r.time_window != "2024"
                else Row(**(r.asDict() | {"z_score": -1.0})) for r in rows]
        with pytest.raises(ValueError, match="z > 0"):
            check_outputs(_scored(spark, rows), sizes, members)

    def test_overlapping_clusters_fail(self, spark):
        rows, sizes, members = self._ok()
        with pytest.raises(ValueError, match="overlap"):
            check_outputs(_scored(spark, rows), sizes,
                          members + [("2024", "n_fatal", "other", ["a", "b"])])

    def test_window_without_cluster_fails(self, spark):
        rows, sizes, members = self._ok()
        with pytest.raises(ValueError, match="no cluster"):
            check_outputs(_scored(spark, rows), sizes, members[1:])


# ── DB: real run, twice ────────────────────────────────────────────────────

needs_db = pytest.mark.skipif(not os.environ.get("PGPASSWORD"), reason="PGPASSWORD not set")
TABLES = ["hotspots.cell_gistar", "hotspots.cluster"]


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
def test_run_twice_is_identical(spark):
    from citypulse_spark.jobs.gistar import run_job

    if not _query("SELECT 1 FROM ops.published_run WHERE table_name = 'hotspots.cell_month_fact'"):
        pytest.skip("no published cell_month_fact: run `make collisions`")

    digests = []
    for _ in range(2):
        run_id = str(run_job(spark))
        assert _query("SELECT status, grid_version, method_version, h3_resolution "
                      "FROM ops.pipeline_run WHERE run_id = %s", (run_id,)) == [
            ("SUCCESS", GRID_VERSION, "gistar-v1", 9)]
        assert _query("SELECT table_name FROM ops.published_run WHERE run_id = %s ORDER BY 1",
                      (run_id,)) == [(t,) for t in TABLES]
        assert _query("SELECT (SELECT count(*) FROM staging.cell_gistar WHERE run_id = %s)"
                      " + (SELECT count(*) FROM staging.cluster WHERE run_id = %s)",
                      (run_id, run_id)) == [(0,)]
        # Everything but run_id, hashed in a stable order.
        digests.append(_query(
            "SELECT (SELECT md5(string_agg(concat_ws('|', cell_id, time_window, variable, "
            "z_score::text, p_value::text), ',' ORDER BY time_window, variable, cell_id)) "
            "FROM hotspots.cell_gistar),"
            "(SELECT md5(string_agg(concat_ws('|', cluster_id, time_window, variable, n_cells, "
            "ST_AsEWKB(geom)::text), ',' ORDER BY time_window, variable, cluster_id)) "
            "FROM hotspots.cluster),"
            "(SELECT count(DISTINCT (time_window, variable)) FROM hotspots.cell_gistar)")[0])

    assert digests[0] == digests[1]
    assert digests[0][2] == len(WINDOWS) * len(VARIABLES)
