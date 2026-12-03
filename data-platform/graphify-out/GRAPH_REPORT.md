# Graph Report - data-platform  (2026-12-03)

## Corpus Check
- 23 files · ~6,703 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 8 file(s) not represented in the graph (top: (none) 5, .lock 2, .ipynb 1)

## Summary
- 231 nodes · 476 edges · 17 communities (7 shown, 10 thin omitted)
- Extraction: 91% EXTRACTED · 9% INFERRED · 0% AMBIGUOUS · INFERRED: 42 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `95e0b967`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- clean_collisions.py
- ingest.py
- reference_geo.py
- run.py
- PipelineRun
- test_reference_geo.py
- test_smoke.py
- citypulse-ingestion
- citypulse-spark

## God Nodes (most connected - your core abstractions)
1. `pipeline_run()` - 18 edges
2. `PipelineRun` - 17 edges
3. `clean()` - 14 edges
4. `run_job()` - 14 edges
5. `ingest_collisions()` - 13 edges
6. `get_spark()` - 12 edges
7. `_make_row()` - 12 edges
8. `build_nta()` - 11 edges
9. `ingest_nta()` - 10 edges
10. `features_df()` - 10 edges

## Surprising Connections (you probably didn't know these)
- `_query()` --calls--> `_get_db_conn()`  [INFERRED]
  spark/tests/test_reference_geo.py → spark/src/citypulse_spark/common/run.py
- `spark()` --calls--> `get_spark()`  [INFERRED]
  spark/tests/test_reference_geo.py → spark/src/citypulse_spark/common/session.py
- `test_located_crashes_all_map_to_a_cell()` --calls--> `lake_path()`  [INFERRED]
  spark/tests/test_reference_geo.py → spark/src/citypulse_spark/common/session.py
- `build_nta()` --uses--> `PipelineRun`  [INFERRED]
  spark/src/citypulse_spark/jobs/reference_geo.py → spark/src/citypulse_spark/common/run.py
- `_reject()` --uses--> `PipelineRun`  [INFERRED]
  spark/src/citypulse_spark/jobs/reference_geo.py → spark/src/citypulse_spark/common/run.py

## Import Cycles
- None detected.

## Communities (17 total, 10 thin omitted)

### Community 0 - "clean_collisions.py"
Cohesion: 0.08
Nodes (22): lake_path(), _add_location_status(), _apply_vehicle_code_renames(), _cast_counts(), clean(), _derive_injury_totals(), main(), _normalize_borough() (+14 more)

### Community 1 - "ingest.py"
Cohesion: 0.08
Nodes (19): _count_csv_rows(), _count_geojson_features(), _download_soda_paginated(), _download_url(), _get_db_conn(), ingest_collisions(), ingest_nta(), main() (+11 more)

### Community 2 - "reference_geo.py"
Cohesion: 0.10
Nodes (12): _get_db_conn(), get_spark(), write_staging(), run(), assign_nta(), build_grid(), _ewkb(), main() (+4 more)

### Community 3 - "run.py"
Cohesion: 0.11
Nodes (8): _git_sha(), pipeline_run(), _sedona_version(), _spark_version(), _mock_conn(), TestPipelineRunFailed, TestPipelineRunNormal, TestPipelineRunRejections

### Community 4 - "PipelineRun"
Cohesion: 0.17
Nodes (9): PipelineRun, build_nta(), features_df(), _reject(), _cells_of(), _feat(), TestAssignNta, TestBuildNta (+1 more)

### Community 5 - "test_reference_geo.py"
Cohesion: 0.14
Nodes (6): test_db_smoke_roundtrip(), grid(), _query(), spark(), test_located_crashes_all_map_to_a_cell(), test_run_twice_is_idempotent()

### Community 6 - "test_smoke.py"
Cohesion: 0.20
Nodes (5): _build_h3_df(), spark(), test_nearby_points_same_cell(), test_null_coords_get_null_cell(), test_valid_points_get_h3_cell()

## Knowledge Gaps
- **2 isolated node(s):** `citypulse-ingestion`, `citypulse-spark`
  These have ≤1 connection - possible missing edges. (Counts symbols only; 73 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **10 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `pipeline_run()` connect `run.py` to `clean_collisions.py`, `reference_geo.py`, `PipelineRun`?**
  _High betweenness centrality (0.086) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `pipeline_run()` (e.g. with `.rejections()` and `.rows_rejected()`) actually correct?**
  _`pipeline_run()` has 5 INFERRED edges - model-reasoned connections that need verification._
- **What connects `citypulse-ingestion`, `citypulse-spark` to the rest of the system?**
  _2 weakly-connected nodes found - possible missing edges._
- **Should `clean_collisions.py` be split into smaller, more focused modules?**
  _Cohesion score 0.08081632653061224 - nodes in this community are weakly interconnected._
- **Why does `PipelineRun` connect `PipelineRun` to `reference_geo.py`, `run.py`?**
  _High betweenness centrality (0.041) - this node is a cross-community bridge._
- **Are the 4 inferred relationships involving `PipelineRun` (e.g. with `build_nta()` and `_reject()`) actually correct?**
  _`PipelineRun` has 4 INFERRED edges - model-reasoned connections that need verification._
- **Should `ingest.py` be split into smaller, more focused modules?**
  _Cohesion score 0.08333333333333333 - nodes in this community are weakly interconnected._