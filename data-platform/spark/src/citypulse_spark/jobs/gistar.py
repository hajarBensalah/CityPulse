"""Published cell_month_fact → Getis-Ord Gi* per cell + hotspot clusters (UC1).

Reads hotspots.cell_month_fact, hotspots.month_completeness, ref.h3_cell and
ops.published_run over JDBC (SELECT only), then builds the two tables of
contract hotspots-v1.2 and publishes both in ONE ops.publish call:

- hotspots.cell_gistar: raw Gi* z and two-sided p for 5 windows x 4 variables,
  dense over each window's universe (cells with an NTA or >= 1 crash in it).
- hotspots.cluster: connected components (H3 k=1) of hotspot cells, where
  hotspot = z > 0 and Benjamini–Hochberg significant (alpha 0.05, family
  (time_window, variable)). BH is used here ONLY to build clusters; p_value
  stays raw and the backend applies its own BH (contract Rule 3).

Method `gistar-v1`: binary weights, H3 k-ring k=1 including the cell itself,
restricted to the window's universe; Ord & Getis (1995) Gi* z-score.

Usage:
    python -m citypulse_spark.jobs.gistar
"""

from __future__ import annotations

import hashlib
import math
import sys
from collections import Counter, defaultdict
from datetime import date
from uuid import UUID

from pyspark.sql import DataFrame, SparkSession, Window
from pyspark.sql import functions as F
from pyspark.sql.types import DoubleType

from citypulse_spark.common.run import pipeline_run
from citypulse_spark.common.session import get_spark, read_table, write_staging
from citypulse_spark.jobs.collisions import CLASSES as VARIABLES
from citypulse_spark.jobs.reference_geo import GRID_VERSION, H3_RESOLUTION, _ewkb

METHOD_VERSION = "gistar-v1"
WINDOWS = ("last36m", "2023", "2024", "2025", "2026")  # closed CHECK list (V4)
ALPHA = 0.05
PUBLISH = ("hotspots.cell_gistar", "hotspots.cluster")
FAMILY = ["time_window", "variable"]


def window_bounds(last_complete: date) -> dict[str, tuple[date, date]]:
    """First and last month (inclusive) of each window.

    Years are calendar years. last36m = the 36 months ending at the last
    COMPLETE month of month_completeness (a partly loaded month never enters).
    """
    ym = last_complete.year * 12 + last_complete.month - 1 - 35
    bounds = {"last36m": (date(ym // 12, ym % 12 + 1, 1), last_complete)}
    for w in WINDOWS[1:]:
        bounds[w] = (date(int(w), 1, 1), date(int(w), 12, 1))
    return bounds


def ring_pairs(grid: DataFrame) -> DataFrame:
    """(cell_id, nbr_id): H3 k=1 neighbours inside `grid`, the cell itself included (Gi*)."""
    ring = grid.select("cell_id", F.explode(F.expr(
        "ST_H3KRing(CAST(conv(cell_id, 16, 10) AS BIGINT), 1, false)")).alias("h"))
    return ring.select("cell_id", F.lower(F.hex("h")).alias("nbr_id")).join(
        grid.select(F.col("cell_id").alias("nbr_id")), "nbr_id").select("cell_id", "nbr_id")


def universe_values(cmf: DataFrame, grid: DataFrame,
                    bounds: dict[str, tuple[date, date]]) -> DataFrame:
    """(time_window, variable, cell_id, x): window sums, dense over each window's universe.

    Universe of a window = grid cells with an nta_code OR >= 1 crash in the window
    (a cell_month_fact row always means >= 1 crash). Missing counts are 0.
    """
    spark = cmf.sparkSession
    win = spark.createDataFrame([(w, s, e) for w, (s, e) in bounds.items()],
                                "time_window string, start date, end date")
    sums = (
        cmf.join(F.broadcast(win), F.col("month").between(F.col("start"), F.col("end")))
        .groupBy("time_window", "cell_id")
        .agg(*[F.sum(v).cast("long").alias(v) for v in VARIABLES])
    )
    universe = (
        grid.filter(F.col("nta_code").isNotNull()).select("cell_id")
        .crossJoin(win.select("time_window"))
        .unionByName(sums.select("cell_id", "time_window"))
        .distinct()
    )
    dense = universe.join(sums, ["time_window", "cell_id"], "left").fillna(0, VARIABLES)
    return dense.unpivot(["time_window", "cell_id"], VARIABLES, "variable", "x").select(
        "time_window", "variable", "cell_id", F.col("x").cast("long"))


@F.udf(DoubleType())
def _two_sided_p(z: float) -> float:
    return math.erfc(abs(z) / math.sqrt(2.0))  # = 2·(1 − Φ(|z|))


def gistar(values: DataFrame, pairs: DataFrame) -> DataFrame:
    """Gi* per (time_window, variable, cell_id) → z_score, raw two-sided p_value.

    Gi*_i = (Σ_j w_ij x_j − x̄ W_i) / (S √((n W_i − W_i²)/(n − 1))), binary w (w² = w),
    x̄ and S over the family's n universe cells. Integer sums keep it exact and
    run-to-run identical; multiplied by n: z = (nL − Σx W) / (√(nΣx² − (Σx)²) √(...)).
    A family with zero variance (or W_i = n) has no defined z: z = 0, p = 1.
    """
    stats = values.groupBy(*FAMILY).agg(
        F.count("*").alias("n"), F.sum("x").alias("s1"), F.sum(F.col("x") * F.col("x")).alias("s2"))
    nbr = values.select(*FAMILY, F.col("cell_id").alias("nbr_id"), F.col("x").alias("xn"))
    local = (
        values.select(*FAMILY, "cell_id").join(pairs, "cell_id")
        .join(nbr, [*FAMILY, "nbr_id"])  # neighbours outside the universe drop out here
        .groupBy(*FAMILY, "cell_id")
        .agg(F.sum("xn").alias("L"), F.count("*").alias("W"))
    )
    n, s1, s2, L, W = (F.col(c) for c in ("n", "s1", "s2", "L", "W"))
    var_n2 = n * s2 - s1 * s1            # n² S², exact
    spread = n * W - W * W               # 0 iff W = n
    z = F.when((var_n2 == 0) | (spread == 0), F.lit(0.0)).otherwise(
        (n * L - s1 * W) / (F.sqrt(var_n2) * F.sqrt(spread / (n - 1))))
    return (
        local.join(stats, FAMILY)
        .select(*FAMILY, "cell_id", z.cast("double").alias("z_score"))
        .withColumn("p_value", _two_sided_p("z_score"))
    )


def bh_significant(df: DataFrame, alpha: float = ALPHA) -> DataFrame:
    """Add `significant`: Benjamini–Hochberg per (time_window, variable), m = family size.

    Sort by p ascending (rank k = 1..m), find the largest k with p_(k) <= k/m * alpha,
    reject every p <= p_(k). Same as statsmodels `fdr_bh`.
    """
    fam = Window.partitionBy(*FAMILY)
    k = F.row_number().over(fam.orderBy("p_value", "cell_id"))
    passes = F.col("p_value") <= (k / F.count("*").over(fam)) * alpha
    return (
        df.withColumn("_ok", F.when(passes, F.col("p_value")))
        .withColumn("_thr", F.max("_ok").over(fam))
        .withColumn("significant", F.coalesce(F.col("p_value") <= F.col("_thr"), F.lit(False)))
        .drop("_ok", "_thr")
    )


def connected_components(nodes, edges) -> list[list[str]]:
    """Union-find over `nodes` with undirected `edges` (pairs of nodes)."""
    parent = {v: v for v in nodes}

    def find(v):
        while parent[v] != v:
            parent[v] = parent[parent[v]]
            v = parent[v]
        return v

    for a, b in edges:
        ra, rb = find(a), find(b)
        if ra != rb:
            parent[max(ra, rb)] = min(ra, rb)
    groups = defaultdict(list)
    for v in parent:
        groups[find(v)].append(v)
    return list(groups.values())


def cluster_id(time_window: str, variable: str, cells) -> str:
    """Contract: sha256('<window>|<variable>|<sorted ids joined by ,>'), first 16 hex."""
    key = f"{time_window}|{variable}|{','.join(sorted(cells))}"
    return hashlib.sha256(key.encode("utf-8")).hexdigest()[:16]


def cluster_members(scored: DataFrame, pairs: DataFrame) -> list[tuple[str, str, str, list[str]]]:
    """(time_window, variable, cluster_id, cell_ids) for each component of hotspot cells."""
    hot = scored.filter(F.col("z_score") > 0).filter("significant").select(*FAMILY, "cell_id")
    edges = (
        hot.join(pairs, "cell_id")
        .join(hot.withColumnRenamed("cell_id", "nbr_id"), [*FAMILY, "nbr_id"])
        .filter(F.col("cell_id") < F.col("nbr_id"))
    )
    nodes, links = defaultdict(list), defaultdict(list)
    for r in hot.collect():
        nodes[(r.time_window, r.variable)].append(r.cell_id)
    for r in edges.collect():
        links[(r.time_window, r.variable)].append((r.cell_id, r.nbr_id))
    return [
        (w, v, cluster_id(w, v, comp), sorted(comp))
        for (w, v), cells in sorted(nodes.items())
        for comp in connected_components(cells, links[(w, v)])
    ]


def build_clusters(spark: SparkSession, members) -> DataFrame:
    """(cluster_id, time_window, variable, geom MultiPolygon/4326, n_cells)."""
    rows = [(cid, w, v, c) for w, v, cid, cells in members for c in cells]
    cells = spark.createDataFrame(
        rows, "cluster_id string, time_window string, variable string, cell_id string")
    # Same geometry as ref.h3_cell (reference_geo builds it with ST_H3ToGeom).
    geom = F.expr("ST_H3ToGeom(array(CAST(conv(cell_id, 16, 10) AS BIGINT)))[0]")
    return (
        cells.withColumn("geom", geom)
        .groupBy("cluster_id", "time_window", "variable")
        .agg(F.expr("ST_Union_Aggr(geom)").alias("geom"), F.count("*").cast("int").alias("n_cells"))
        # Normalize: identical cells give identical bytes whatever the aggregation order.
        .withColumn("geom", F.expr("ST_SetSRID(ST_Normalize(ST_Multi(geom)), 4326)"))
    )


def check_outputs(scored: DataFrame, universe_sizes: dict[str, int], members) -> None:
    """Raise ValueError (fails the run, nothing published) on any broken invariant."""
    z = F.col("z_score")
    bad = scored.filter(z.isNull() | F.isnan(z) | (F.abs(z) == float("inf"))).count()
    if bad:
        raise ValueError(f"{bad} non-finite z_score(s)")

    counts = {(r.time_window, r.variable): r["count"]
              for r in scored.groupBy(*FAMILY).count().collect()}
    expected = {(w, v): universe_sizes[w] for w in WINDOWS for v in VARIABLES}
    if counts != expected:
        diff = sorted(f"{k}: {counts.get(k)} != {expected.get(k)}"
                      for k in counts.keys() | expected.keys() if counts.get(k) != expected.get(k))
        raise ValueError(f"rows per (window, variable) != universe size: {diff[:8]}")

    seen = Counter((w, v, c) for w, v, _, cells in members for c in cells)
    overlap = [k for k, n in seen.items() if n > 1]
    if overlap:
        raise ValueError(f"clusters overlap on {len(overlap)} cell(s), e.g. {overlap[:3]}")

    keys = scored.sparkSession.createDataFrame(list(seen), "time_window string, variable string, "
                                                           "cell_id string")
    not_hot = keys.join(scored.filter(z > 0), [*FAMILY, "cell_id"], "left_anti").count()
    if not_hot:
        raise ValueError(f"{not_hot} cluster cell(s) missing from cell_gistar with z > 0")

    # Publish replaces clusters by time_window: a window with none would keep stale ones.
    empty = sorted(set(WINDOWS) - {w for w, *_ in members})
    if empty:
        raise ValueError(f"no cluster in window(s) {empty}: publish would keep stale clusters")


def _source_run(spark: SparkSession):
    """The single collisions run behind the published facts gistar reads."""
    rows = read_table(spark, """(SELECT pr.table_name, p.run_id::text AS run_id,
            p.snapshot_id::text AS snapshot_id, p.grid_version
        FROM ops.published_run pr JOIN ops.pipeline_run p USING (run_id)
        WHERE pr.table_name IN ('hotspots.cell_month_fact', 'hotspots.month_completeness')) s
        """).collect()
    if len(rows) != 2 or len({r.run_id for r in rows}) != 1:
        found = [tuple(r) for r in rows]
        raise SystemExit("cell_month_fact and month_completeness must both be published by one "
                         f"collisions run (found {found}): run `make collisions`")
    if rows[0].grid_version != GRID_VERSION:
        raise SystemExit(f"collisions run {rows[0].run_id} is on grid {rows[0].grid_version}, "
                         f"not {GRID_VERSION}: re-run `make collisions`")
    return rows[0]


def run_job(spark: SparkSession) -> UUID:
    # Preconditions before pipeline_run, so missing inputs leave no FAILED run.
    src = _source_run(spark)
    grid = read_table(spark, "(SELECT cell_id, nta_code, grid_version FROM ref.h3_cell) g").cache()
    stale = grid.filter(F.col("grid_version") != GRID_VERSION).count()
    if grid.count() == 0 or stale:
        raise SystemExit(f"ref.h3_cell is empty or has {stale} cells not on {GRID_VERSION}: "
                         "run `make reference-geo` first")
    last = read_table(spark, "(SELECT max(month)::text AS m FROM hotspots.month_completeness "
                             "WHERE status = 'COMPLETE') q").first().m
    if last is None:
        raise SystemExit("no COMPLETE month in hotspots.month_completeness")
    bounds = window_bounds(date.fromisoformat(last))
    lo, hi = min(s for s, _ in bounds.values()), max(e for _, e in bounds.values())
    # month::text: avoids any JDBC date/time-zone shift on DATE columns.
    cmf = read_table(spark, f"""(SELECT cell_id, month::text AS month, {', '.join(VARIABLES)},
            run_id::text AS run_id FROM hotspots.cell_month_fact
        WHERE month BETWEEN '{lo}' AND '{hi}') f""").withColumn(
        "month", F.col("month").cast("date")).cache()
    runs = {r.run_id for r in cmf.select("run_id").distinct().collect()}
    if runs != {src.run_id}:
        raise SystemExit(f"cell_month_fact rows come from runs {sorted(runs)}, expected only "
                         f"{src.run_id}: re-run `make collisions`")

    with pipeline_run(
        job="gistar",
        snapshot_id=src.snapshot_id,  # contract: derived jobs use their collisions run's snapshot
        method_version=METHOD_VERSION,
        grid_version=GRID_VERSION,
        h3_resolution=H3_RESOLUTION,
        publish=PUBLISH,
    ) as run:
        run.rows_read = run.rows_valid = cmf.count()
        values = universe_values(cmf, grid, bounds).cache()
        pairs = ring_pairs(grid.select("cell_id")).cache()
        scored = bh_significant(gistar(values, pairs)).cache()
        sizes = {r.time_window: r["count"] for r in values.filter(
            F.col("variable") == VARIABLES[0]).groupBy("time_window").count().collect()}
        members = cluster_members(scored, pairs)
        check_outputs(scored, sizes, members)
        clusters = build_clusters(spark, members)

        run_id = F.lit(str(run.run_id)).alias("run_id")
        write_staging(scored.select("cell_id", *FAMILY, "z_score", "p_value",
                                    run_id), "cell_gistar")
        write_staging(clusters.select("cluster_id", *FAMILY, _ewkb("geom"), "n_cells", run_id),
                      "cluster")
        _report(scored, sizes, members, src, bounds, run.run_id)
    return run.run_id


def _report(scored, sizes, members, src, bounds, run_id) -> None:
    agg = {(r.time_window, r.variable): r for r in scored.groupBy(*FAMILY).agg(
        F.sum((F.col("z_score") > 0).cast("int")).alias("pos"),
        F.sum(F.col("significant").cast("int")).alias("sig"),
        F.sum(((F.col("z_score") > 0) & F.col("significant")).cast("int")).alias("hot"),
    ).collect()}
    sizes_by = defaultdict(list)
    for w, v, _, cells in members:
        sizes_by[(w, v)].append(len(cells))
    lines = [f"{'window':8} {'variable':15} {'universe':>8} {'z>0':>6} {'BH sig':>6} "
             f"{'hot':>5} {'clusters':>8} {'biggest':>7}"]
    for w in WINDOWS:
        for v in VARIABLES:
            a, cs = agg[(w, v)], sizes_by[(w, v)]
            lines.append(f"{w:8} {v:15} {sizes[w]:>8,} {a.pos:>6,} {a.sig:>6,} {a.hot:>5,} "
                         f"{len(cs):>8,} {max(cs, default=0):>7,}")
    print(
        f"gistar: input collisions run {src.run_id} (snapshot {src.snapshot_id}); windows "
        + ", ".join(f"{w} {s:%Y-%m}..{e:%Y-%m}" for w, (s, e) in bounds.items())
        + f"; grid {GRID_VERSION}; run {run_id}\n" + "\n".join(lines),
        file=sys.stderr,
    )


def main() -> None:
    spark = get_spark("citypulse-gistar")
    try:
        run_job(spark)
    finally:
        spark.stop()


if __name__ == "__main__":
    main()
