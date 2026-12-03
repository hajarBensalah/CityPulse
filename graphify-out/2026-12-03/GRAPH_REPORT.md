# Graph Report - CityPulse  (2026-12-03)

## Corpus Check
- 58 files · ~40,240 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 16 file(s) not represented in the graph (top: (none) 9, .properties 2, .lock 2)

## Summary
- 555 nodes · 948 edges · 40 communities (14 shown, 26 thin omitted)
- Extraction: 93% EXTRACTED · 7% INFERRED · 0% AMBIGUOUS · INFERRED: 70 edges (avg confidence: 0.89)
- Token cost: 101,556 input · 0 output

## Graph Freshness
- Built from commit: `d9c86380`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- PipelineRun
- Data Ingestion Pipeline
- Collision Cleaning Job
- Backend Test Suite
- reference_geo.py
- Spring Boot Config
- Kafka Broker Config
- Data Contracts & Docs
- test_db_smoke.py
- Postgres Docker Config
- test_smoke.py
- services
- REST API Controllers
- CellMonthFactId Key
- Spring Boot Application
- Load Protocol
- Zone Profile Concepts
- Rejection Rules
- reference_geo.py
- Collision ID Rule
- Ingestion Package
- Spark Package
- Backend Package
- MapLibre Frontend
- CellMonthFact
- H3Cell
- PipelineRunRepository
- Week 3 — Reference Geography (NTA + H3 grid)
- test_run.py
- Migration fix: DBs that applied the removed V8

## God Nodes (most connected - your core abstractions)
1. `PipelineRun` - 24 edges
2. `pipeline_run()` - 20 edges
3. `CellMonthFact` - 18 edges
4. `DatabaseMigrationTest` - 18 edges
5. `PipelineRun` - 17 edges
6. `H3Cell` - 15 edges
7. `run_job()` - 15 edges
8. `environment` - 15 edges
9. `clean()` - 14 edges
10. `get_spark()` - 13 edges

## Surprising Connections (you probably didn't know these)
- `Files modified` --references--> `pipeline_run()`  [INFERRED]
  docs/WEEK3-GUIDE.md → data-platform/spark/src/citypulse_spark/common/run.py
- `1. Reference geo job` --references--> `build_nta()`  [INFERRED]
  docs/WEEK3-GUIDE.md → data-platform/spark/src/citypulse_spark/jobs/reference_geo.py
- `Files modified` --references--> `get_spark()`  [INFERRED]
  docs/WEEK3-GUIDE.md → data-platform/spark/src/citypulse_spark/common/session.py
- `Files modified` --references--> `lake_path()`  [INFERRED]
  docs/WEEK3-GUIDE.md → data-platform/spark/src/citypulse_spark/common/session.py
- `Files modified` --references--> `write_staging()`  [INFERRED]
  docs/WEEK3-GUIDE.md → data-platform/spark/src/citypulse_spark/common/session.py

## Import Cycles
- None detected.

## Hyperedges (group relationships)
- **CityPulse Data Pipeline Flow** — readme_ingestion_python, readme_kafka, readme_spark_sedona, readme_postgresql_postgis, readme_spring_boot_backend, readme_maplibre [EXTRACTED 1.00]
- **Hotspots Table Contract Evolution (v0 to v1 with staging)** — contracts_db_hotspots_v0_table_contract, contracts_db_hotspots_v1_table_contract, contracts_db_hotspots_v1_staging_publish, contracts_db_hotspots_v1_load_protocol [EXTRACTED 1.00]
- **Three Use Cases Sharing H3 Grid and Signal Convergence** — readme_uc1_accident_hotspots, readme_uc2_cyclist_risk, readme_uc3_311_complaints, readme_h3_grid, readme_zone_profile, readme_convergence_rule [EXTRACTED 1.00]

## Communities (40 total, 26 thin omitted)

### Community 1 - "Data Ingestion Pipeline"
Cohesion: 0.08
Nodes (19): _count_csv_rows(), _count_geojson_features(), _download_soda_paginated(), _download_url(), _get_db_conn(), ingest_collisions(), ingest_nta(), main() (+11 more)

### Community 2 - "Collision Cleaning Job"
Cohesion: 0.09
Nodes (21): lake_path(), _add_location_status(), _apply_vehicle_code_renames(), _cast_counts(), clean(), _derive_injury_totals(), _normalize_borough(), _normalize_street() (+13 more)

### Community 4 - "reference_geo.py"
Cohesion: 0.08
Nodes (18): _get_db_conn(), _git_sha(), pipeline_run(), _sedona_version(), _spark_version(), get_spark(), write_staging(), main() (+10 more)

### Community 5 - "Spring Boot Config"
Cohesion: 0.07
Nodes (26): name, driver-class-name, password, url, username, web, include, enabled (+18 more)

### Community 6 - "Kafka Broker Config"
Cohesion: 0.10
Nodes (21): KAFKA_ADVERTISED_LISTENERS, KAFKA_CONTROLLER_LISTENER_NAMES, KAFKA_CONTROLLER_QUORUM_VOTERS, KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS, KAFKA_INTER_BROKER_LISTENER_NAME, KAFKA_LISTENER_SECURITY_PROTOCOL_MAP, KAFKA_LISTENERS, KAFKA_LOG_DIRS (+13 more)

### Community 7 - "Data Contracts & Docs"
Cohesion: 0.06
Nodes (31): hotspots.cell_gistar Table, hotspots.cell_month_fact Table, Hotspots V0 Shared Table Contract, Database Access Roles (citypulse_writer/reader), Flyway Migration Plan (V1-V8), Hotspots V1 Shared Table Contract, Coordinate Validation Rules (NYC bbox, 0-0, null), Injury Count Derivation Rule (subcategories as source of truth) (+23 more)

### Community 9 - "Postgres Docker Config"
Cohesion: 0.13
Nodes (15): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, container_name (+7 more)

### Community 10 - "test_smoke.py"
Cohesion: 0.18
Nodes (5): _build_h3_df(), spark(), test_nearby_points_same_cell(), test_null_coords_get_null_cell(), test_valid_points_get_h3_cell()

### Community 11 - "services"
Cohesion: 0.05
Nodes (55): context, dockerfile, target, postgis, CITYPULSE_LAKE_ROOT, FLYWAY_LOCATIONS, FLYWAY_PASSWORD, FLYWAY_URL (+47 more)

### Community 16 - "Load Protocol"
Cohesion: 0.40
Nodes (5): Load Protocol (staging to publish), Staging Schema + ops.publish() Atomic Pattern, DB Smoke Test (staging + publish path), Pipeline Run Context Manager (run.py), Idempotent Load Pattern

### Community 17 - "Zone Profile Concepts"
Cohesion: 0.67
Nodes (3): Signal Convergence Rule (Levels A/B/C), Zone Profile Module, ZoneSignalProvider Contract Interface

### Community 20 - "reference_geo.py"
Cohesion: 0.11
Nodes (15): PipelineRun, build_nta(), features_df(), _reject(), _cells_of(), _feat(), grid(), _query() (+7 more)

### Community 37 - "Week 3 — Reference Geography (NTA + H3 grid)"
Cohesion: 0.17
Nodes (11): 2. `pipeline_run(publish=...)` (additive), 4. Makefile target, 5. NTA download URL fix, Files modified, How to use everything, Overview, Results (2026-12-03, NTA snapshot `901df2da-cadb-4629-9392-1e89c108dc0a`), Run tests (+3 more)

### Community 38 - "test_run.py"
Cohesion: 0.18
Nodes (4): _mock_conn(), TestPipelineRunFailed, TestPipelineRunNormal, TestPipelineRunRejections

## Knowledge Gaps
- **22 isolated node(s):** `citypulse-ingestion`, `citypulse-spark`, `dev.citypulse:app`, `Flyway Migration Plan (V1-V8)`, `Ingestion CLI (ingest.py)` (+17 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 224 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **26 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `pipeline_run()` connect `reference_geo.py` to `Collision Cleaning Job`, `reference_geo.py`, `Week 3 — Reference Geography (NTA + H3 grid)`, `test_run.py`?**
  _High betweenness centrality (0.020) - this node is a cross-community bridge._
- **Are the 7 inferred relationships involving `pipeline_run()` (e.g. with `.rejections()` and `.rows_rejected()`) actually correct?**
  _`pipeline_run()` has 7 INFERRED edges - model-reasoned connections that need verification._
- **What connects `citypulse-ingestion`, `citypulse-spark`, `dev.citypulse:app` to the rest of the system?**
  _22 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `PipelineRun` be split into smaller, more focused modules?**
  _Cohesion score 0.1 - nodes in this community are weakly interconnected._
- **Why does `services` connect `services` to `Postgres Docker Config`, `Kafka Broker Config`?**
  _High betweenness centrality (0.019) - this node is a cross-community bridge._
- **Are the 4 inferred relationships involving `PipelineRun` (e.g. with `build_nta()` and `_reject()`) actually correct?**
  _`PipelineRun` has 4 INFERRED edges - model-reasoned connections that need verification._
- **Should `Data Ingestion Pipeline` be split into smaller, more focused modules?**
  _Cohesion score 0.08333333333333333 - nodes in this community are weakly interconnected._