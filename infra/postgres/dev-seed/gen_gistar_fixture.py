"""Generate a realistic hotspots.cell_gistar + cluster fixture.

Emits SQL to stdout. p-values are the true two-sided normal p of each z-score;
Benjamini-Hochberg (alpha=0.05) over each (time_window, variable) family picks
the significant cells; hotspots = BH-significant AND z>0; clusters are the
connected components of hotspots (contract definition), with
cluster_id = sha256('<window>|<variable>|<sorted cell_ids>').hexdigest()[:16].

The script ASSERTS that BH reproduces the intended hotspots, so the fixture is
correct by construction, not by hand-checking.
"""
import hashlib
from statistics import NormalDist

N = NormalDist()
ALPHA = 0.05

# --- real res-9 cells (verified against the live NYC grid) -------------------
BK_SEED = "892a100ded7ffff"
BK = [BK_SEED, "892a100d16fffff", "892a100de8bffff", "892a100de9bffff",
      "892a100dec3ffff", "892a100dec7ffff", "892a100ded3ffff"]  # all BK0102
MN_SEED = "892a100d2d7ffff"
MN = [MN_SEED, "892a100d28bffff", "892a100d29bffff", "892a100d2c3ffff",
      "892a100d2c7ffff", "892a100d2d3ffff", "892a100d66fffff"]
HC = "892a104540bffff"   # no NTA; in the universe via >=1 crash
HX = "892a1075613ffff"   # no NTA, no crash -> OUTSIDE the universe, no gistar row

# nta_code / borough per cell (real assignments; HC/HX are NULL)
NTA = {c: ("BK0102", "BROOKLYN") for c in BK}
NTA.update({"892a100d28bffff": ("MN0501", "MANHATTAN"),
            "892a100d2c3ffff": ("MN0501", "MANHATTAN"),
            "892a100d2c7ffff": ("MN0501", "MANHATTAN"),
            "892a100d29bffff": ("MN0502", "MANHATTAN"),
            "892a100d2d3ffff": ("MN0502", "MANHATTAN"),
            MN_SEED:           ("MN0502", "MANHATTAN"),
            "892a100d66fffff": ("MN0502", "MANHATTAN")})

UNIVERSE = BK + MN + [HC]          # 15 cells get dense gistar rows
WINDOWS = ["last36m", "2023", "2024", "2025", "2026"]
VARIABLES = ["n_fatal", "n_injury", "n_no_injury", "n_cyclist_hurt"]

# Adjacency: both seeds are distance-1 from each of their 6 neighbours (verified
# with h3_grid_distance), so a hotspot set is connected iff it is a single
# patch's seed plus some of that seed's neighbours, or an isolated cell (HC).
ADJ = {c: set() for c in UNIVERSE}
for nb in BK[1:]:
    ADJ[BK_SEED].add(nb); ADJ[nb].add(BK_SEED)
for nb in MN[1:]:
    ADJ[MN_SEED].add(nb); ADJ[nb].add(MN_SEED)

# mild baseline z per cell (two-sided p in ~0.17..0.69: never BH-significant)
BASE_Z = {BK[0]: 1.1, BK[1]: 0.6, BK[2]: -0.4, BK[3]: 0.9, BK[4]: 0.3,
          BK[5]: -0.8, BK[6]: 1.2,
          MN[0]: 0.8, MN[1]: 1.0, MN[2]: -0.5, MN[3]: 0.7, MN[4]: 1.3,
          MN[5]: -0.3, MN[6]: 0.5, HC: 0.9}

# hotspot overrides: (window, variable) -> {cell: z}. Intended connected sets.
OVERRIDES = {
    ("last36m", "n_fatal"):        {BK[0]: 3.6, BK[1]: 3.1, BK[2]: 2.9, BK[3]: 2.7},
    ("last36m", "n_injury"):       {MN[0]: 3.4, MN[1]: 3.0, MN[2]: 2.8},
    ("last36m", "n_no_injury"):    {HC: 3.3},
    ("last36m", "n_cyclist_hurt"): {BK[0]: 3.2, BK[1]: 2.9},
    ("2025", "n_fatal"):           {BK[0]: 3.0, BK[1]: 2.8},
}


def two_sided_p(z: float) -> float:
    return max(0.0, min(1.0, 2.0 * (1.0 - N.cdf(abs(z)))))


def bh_significant(pvals: dict[str, float]) -> set[str]:
    """Benjamini-Hochberg: return the set of cell ids rejected at ALPHA."""
    m = len(pvals)
    ordered = sorted(pvals.items(), key=lambda kv: kv[1])
    kstar = 0
    for k, (_, p) in enumerate(ordered, start=1):
        if p <= (k / m) * ALPHA:
            kstar = k
    return {cell for cell, _ in ordered[:kstar]}


def components(cells: set[str]) -> list[list[str]]:
    """Connected components of `cells` under ADJ."""
    seen, out = set(), []
    for c in cells:
        if c in seen:
            continue
        stack, comp = [c], []
        while stack:
            x = stack.pop()
            if x in seen:
                continue
            seen.add(x); comp.append(x)
            stack.extend(ADJ[x] & cells - seen)
        out.append(sorted(comp))
    return out


def cluster_id(window: str, variable: str, members: list[str]) -> str:
    key = f"{window}|{variable}|{','.join(sorted(members))}"
    return hashlib.sha256(key.encode()).hexdigest()[:16]


# ---- build families, run BH, derive clusters --------------------------------
gistar_rows = []          # (cell, window, variable, z, p)
cluster_rows = []         # (cluster_id, window, variable, members)
summary = []

for w in WINDOWS:
    for v in VARIABLES:
        z = dict(BASE_Z)
        z.update(OVERRIDES.get((w, v), {}))
        p = {c: two_sided_p(z[c]) for c in UNIVERSE}
        sig = bh_significant(p)
        hotspots = {c for c in sig if z[c] > 0}
        intended = set(OVERRIDES.get((w, v), {}))
        assert hotspots == intended, (
            f"{w}/{v}: BH hotspots {sorted(hotspots)} != intended {sorted(intended)}")
        for c in UNIVERSE:
            gistar_rows.append((c, w, v, z[c], p[c]))
        comps = components(hotspots)
        for comp in comps:
            cluster_rows.append((cluster_id(w, v, comp), w, v, comp))
        if hotspots:
            summary.append(f"-- {w}/{v}: {len(hotspots)} hotspot(s) -> "
                           f"{len(comps)} cluster(s); members {comps}")

# ---- emit SQL ---------------------------------------------------------------
RUN = "b1b1b1b1-b1b1-b1b1-b1b1-b1b1b1b1b1b1"
SNAP = "b0b0b0b0-b0b0-b0b0-b0b0-b0b0b0b0b0b0"
SENT_RUN = "b2b2b2b2-b2b2-b2b2-b2b2-b2b2b2b2b2b2"
SENT_SNAP = "b3b3b3b3-b3b3-b3b3-b3b3-b3b3b3b3b3b3"
GRID = "h3-4.1.1/nyc-bbox-v1"


def arr(cells):
    return "ARRAY[" + ",".join(f"'{c}'::h3index" for c in cells) + "]"


out = []
A = out.append
A("-- GENERATED by infra/postgres/dev-seed/gen_gistar_fixture.py — do not edit by hand.")
A("-- Realistic Gi* fixture: 5 time_windows x 4 variables, dense over a")
A("-- 15-cell universe (14 cells with an NTA + 1 non-NTA cell in the universe")
A("-- via >=1 crash). p_value is the true two-sided normal p of z_score;")
A("-- Benjamini-Hochberg (alpha=0.05) over each (window,variable) family makes")
A("-- the listed cells significant, and clusters are the connected components")
A("-- of the z>0 significant (hotspot) cells with")
A("--   cluster_id = sha256('<window>|<variable>|<sorted cell_ids>')[:16].")
A("-- A 16th cell (892a1075613ffff) has NO NTA and NO crash: outside the")
A("-- universe, it gets no cell_gistar row and drives the per-cell hasData=false")
A("-- path. A second, UNPUBLISHED run stages a z=999 sentinel that must never")
A("-- surface. Clusters produced:")
out.extend(summary)
A("")
# NTAs (geom = union of their cells' real boundaries)
A("INSERT INTO ref.nta (nta_code, nta_name, borough, geom) VALUES")
nta_cells = {"BK0102": [c for c in BK],
             "MN0501": [c for c, (n, _) in NTA.items() if n == "MN0501"],
             "MN0502": [c for c, (n, _) in NTA.items() if n == "MN0502"]}
nta_meta = {"BK0102": ("Flatbush", "BROOKLYN"),
            "MN0501": ("Murray Hill-Kips Bay", "MANHATTAN"),
            "MN0502": ("Midtown-Midtown South", "MANHATTAN")}
vals = []
for code, cells in nta_cells.items():
    name, boro = nta_meta[code]
    geom = (f"ST_Multi(ST_UnaryUnion(ST_Collect(ST_SetSRID("
            f"h3_cell_to_boundary_geometry(c), 4326)))) FROM unnest({arr(cells)}) c")
    vals.append(f"    ('{code}', '{name}', '{boro}', (SELECT {geom}))")
A(",\n".join(vals) + "\nON CONFLICT (nta_code) DO NOTHING;")
A("")
# cells
A("INSERT INTO ref.h3_cell (cell_id, resolution, geom, nta_code, borough, grid_version) VALUES")
vals = []
for c in UNIVERSE + [HX]:
    nta, boro = NTA.get(c, (None, None))
    ntas = f"'{nta}'" if nta else "NULL"
    boros = f"'{boro}'" if boro else "NULL"
    geom = f"ST_SetSRID(h3_cell_to_boundary_geometry('{c}'::h3index), 4326)"
    vals.append(f"    ('{c}', 9, {geom}, {ntas}, {boros}, '{GRID}')")
A(",\n".join(vals) + "\nON CONFLICT (cell_id) DO NOTHING;")
A("")
# snapshot + run (published)
A("INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count) VALUES")
A(f"    ('{SNAP}', 'nyc-collisions-h9gi-nx95', 'https://data.cityofnewyork.us/resource/h9gi-nx95.json', 'soda-json',")
A("     'b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0',")
A("     '2026-11-20T10:00:00Z', '2026-11-19', 240000)")
A("ON CONFLICT (source, checksum) DO NOTHING;")
A("")
A("INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at) VALUES")
A(f"    ('{RUN}', 'gistar', 'deadbeefdeadbeef', '4.0.5', '1.9.1', 'gistar-v1', '{GRID}', 9,")
A(f"     '{SNAP}', 240000, 240000, 0, 'RUNNING', '2026-11-20T11:00:00Z', NULL);")
A("")
# gistar staging
A("INSERT INTO staging.cell_gistar (cell_id, time_window, variable, z_score, p_value, run_id) VALUES")
vals = [f"    ('{c}', '{w}', '{v}', {z:g}, {p:.10g}, '{RUN}')"
        for (c, w, v, z, p) in gistar_rows]
A(",\n".join(vals) + ";")
A("")
# cluster staging (geom = union of member boundaries; n_cells = len)
A("INSERT INTO staging.cluster (cluster_id, time_window, variable, geom, n_cells, run_id) VALUES")
vals = []
for cid, w, v, members in cluster_rows:
    geom = (f"(SELECT ST_Multi(ST_UnaryUnion(ST_Collect(ST_SetSRID("
            f"h3_cell_to_boundary_geometry(c), 4326)))) FROM unnest({arr(members)}) c)")
    vals.append(f"    ('{cid}', '{w}', '{v}', {geom}, {len(members)}, '{RUN}')")
A(",\n".join(vals) + ";")
A("")
A(f"SELECT ops.publish('{RUN}'::uuid, ARRAY['hotspots.cell_gistar', 'hotspots.cluster']);")
A("")
# unpublished sentinel
A("INSERT INTO ops.source_snapshot (snapshot_id, source, source_uri, format, checksum, retrieved_at, data_as_of, row_count) VALUES")
A(f"    ('{SENT_SNAP}', 'nyc-collisions-h9gi-nx95', 'https://data.cityofnewyork.us/resource/h9gi-nx95.json', 'soda-json',")
A("     'b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3b3',")
A("     '2026-11-25T10:00:00Z', '2026-11-24', 241000)")
A("ON CONFLICT (source, checksum) DO NOTHING;")
A("INSERT INTO ops.pipeline_run (run_id, job, git_sha, spark_version, sedona_version, method_version, grid_version, h3_resolution, snapshot_id, rows_read, rows_valid, rows_rejected, status, started_at, finished_at) VALUES")
A(f"    ('{SENT_RUN}', 'gistar', 'deadbeefdeadbeef', '4.0.5', '1.9.1', 'gistar-v1', '{GRID}', 9,")
A(f"     '{SENT_SNAP}', NULL, NULL, NULL, 'RUNNING', '2026-11-25T11:00:00Z', NULL);")
A("INSERT INTO staging.cell_gistar (cell_id, time_window, variable, z_score, p_value, run_id) VALUES")
A(f"    ('{BK_SEED}', 'last36m', 'n_fatal', 999.0, 0.99, '{SENT_RUN}');")
A("")

import sys
sys.stdout.write("\n".join(out) + "\n")
sys.stderr.write(f"OK: {len(gistar_rows)} gistar rows, {len(cluster_rows)} clusters\n")
for s in summary:
    sys.stderr.write(s + "\n")
