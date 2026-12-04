# Graph Report - CityPulse  (2026-12-04)

## Corpus Check
- 64 files · ~50,164 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 16 file(s) not represented in the graph (top: (none) 9, .properties 2, .lock 2)

## Summary
- 719 nodes · 1382 edges · 45 communities (23 shown, 22 thin omitted)
- Extraction: 92% EXTRACTED · 8% INFERRED · 0% AMBIGUOUS · INFERRED: 113 edges (avg confidence: 0.9)
- Token cost: 101,556 input · 0 output

## Graph Freshness
- Built from commit: `39af2c63`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- PipelineRun
- Data Ingestion Pipeline
- Collision Cleaning Job
- Backend Test Suite
- Week 3 — Reference Geography (NTA + H3 grid)
- Spring Boot Config
- Kafka Broker Config
- Data Contracts & Docs
- gistar.py
- Postgres Docker Config
- test_smoke.py
- services
- check_outputs
- CellMonthFactId Key
- Spring Boot Application
- Load Protocol
- Zone Profile Concepts
- Rejection Rules
- collisions.py
- reference_geo.py
- Collision ID Rule
- Ingestion Package
- Spark Package
- Backend Package
- MapLibre Frontend
- CellMonthFact
- H3Cell
- PipelineRunRepository
- environment
- test_run.py
- Migration fix: DBs that applied the removed V8
- migrate
- context
- spark-dev
- ingestion
- spark

## God Nodes (most connected - your core abstractions)
1. `pipeline_run()` - 28 edges
2. `PipelineRun` - 24 edges
3. `get_spark()` - 20 edges
4. `run_job()` - 19 edges
5. `CellMonthFact` - 18 edges
6. `DatabaseMigrationTest` - 18 edges
7. `PipelineRun` - 17 edges
8. `What each file does` - 16 edges
9. `H3Cell` - 15 edges
10. `run_job()` - 15 edges

## Surprising Connections (you probably didn't know these)
- `Contract facts relied on (v1.1, checked against the SQL)` --references--> `cluster_id()`  [INFERRED]
  docs/WEEK5-GUIDE.md → data-platform/spark/src/citypulse_spark/jobs/gistar.py
- `Method (`gistar-v1`)` --references--> `cluster_id()`  [INFERRED]
  docs/WEEK5-GUIDE.md → data-platform/spark/src/citypulse_spark/jobs/gistar.py
- `What each file does` --references--> `check_outputs()`  [INFERRED]
  docs/WEEK5-GUIDE.md → data-platform/spark/src/citypulse_spark/jobs/gistar.py
- `What each file does` --references--> `pipeline_run()`  [INFERRED]
  docs/WEEK5-GUIDE.md → data-platform/spark/src/citypulse_spark/common/run.py
- `What each file does` --references--> `get_spark()`  [INFERRED]
  docs/WEEK5-GUIDE.md → data-platform/spark/src/citypulse_spark/common/session.py

## Import Cycles
- None detected.

## Hyperedges (group relationships)
- **CityPulse Data Pipeline Flow** — readme_ingestion_python, readme_kafka, readme_spark_sedona, readme_postgresql_postgis, readme_spring_boot_backend, readme_maplibre [EXTRACTED 1.00]
- **Hotspots Table Contract Evolution (v0 to v1 with staging)** — contracts_db_hotspots_v0_table_contract, contracts_db_hotspots_v1_table_contract, contracts_db_hotspots_v1_staging_publish, contracts_db_hotspots_v1_load_protocol [EXTRACTED 1.00]
- **Three Use Cases Sharing H3 Grid and Signal Convergence** — readme_uc1_accident_hotspots, readme_uc2_cyclist_risk, readme_uc3_311_complaints, readme_h3_grid, readme_zone_profile, readme_convergence_rule [EXTRACTED 1.00]

## Communities (45 total, 22 thin omitted)

### Community 1 - "Data Ingestion Pipeline"
Cohesion: 0.07
Nodes (20): _count_csv_rows(), _count_geojson_features(), _download_soda_paginated(), _download_url(), _get_db_conn(), ingest_collisions(), ingest_nta(), main() (+12 more)

### Community 2 - "Collision Cleaning Job"
Cohesion: 0.07
Nodes (23): _add_location_status(), _apply_vehicle_code_renames(), _cast_counts(), clean(), _derive_injury_totals(), main(), _normalize_borough(), _normalize_street() (+15 more)

### Community 3 - "Backend Test Suite"
Cohesion: 0.08
Nodes (4): DatabaseController, HealthController, AppApplicationTests, DatabaseMigrationTest

### Community 4 - "Week 3 — Reference Geography (NTA + H3 grid)"
Cohesion: 0.18
Nodes (10): 2. `pipeline_run(publish=...)` (additive), 4. Makefile target, 5. NTA download URL fix, How to use everything, Overview, Results (2026-12-03, NTA snapshot `901df2da-cadb-4629-9392-1e89c108dc0a`), Run tests, Week 3 — Reference Geography (NTA + H3 grid) (+2 more)

### Community 5 - "Spring Boot Config"
Cohesion: 0.07
Nodes (26): name, driver-class-name, password, url, username, web, include, enabled (+18 more)

### Community 6 - "Kafka Broker Config"
Cohesion: 0.10
Nodes (21): KAFKA_ADVERTISED_LISTENERS, KAFKA_CONTROLLER_LISTENER_NAMES, KAFKA_CONTROLLER_QUORUM_VOTERS, KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS, KAFKA_INTER_BROKER_LISTENER_NAME, KAFKA_LISTENER_SECURITY_PROTOCOL_MAP, KAFKA_LISTENERS, KAFKA_LOG_DIRS (+13 more)

### Community 7 - "Data Contracts & Docs"
Cohesion: 0.06
Nodes (31): hotspots.cell_gistar Table, hotspots.cell_month_fact Table, Hotspots V0 Shared Table Contract, Database Access Roles (citypulse_writer/reader), Flyway Migration Plan (V1-V8), Hotspots V1 Shared Table Contract, Coordinate Validation Rules (NYC bbox, 0-0, null), Injury Count Derivation Rule (subcategories as source of truth) (+23 more)

### Community 8 - "gistar.py"
Cohesion: 0.05
Nodes (34): read_table(), bh_significant(), build_clusters(), cluster_id(), cluster_members(), connected_components(), gistar(), main() (+26 more)

### Community 9 - "Postgres Docker Config"
Cohesion: 0.13
Nodes (15): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, container_name (+7 more)

### Community 10 - "test_smoke.py"
Cohesion: 0.18
Nodes (5): _build_h3_df(), spark(), test_nearby_points_same_cell(), test_null_coords_get_null_cell(), test_valid_points_get_h3_cell()

### Community 11 - "services"
Cohesion: 0.20
Nodes (9): depends_on, image, profiles, volumes, services, ingestion-dev, volumes, kafkadata (+1 more)

### Community 12 - "check_outputs"
Cohesion: 0.45
Nodes (3): check_outputs(), _scored(), TestChecks

### Community 16 - "Load Protocol"
Cohesion: 0.40
Nodes (5): Load Protocol (staging to publish), Staging Schema + ops.publish() Atomic Pattern, DB Smoke Test (staging + publish path), Pipeline Run Context Manager (run.py), Idempotent Load Pattern

### Community 17 - "Zone Profile Concepts"
Cohesion: 0.67
Nodes (3): Signal Convergence Rule (Levels A/B/C), Zone Profile Module, ZoneSignalProvider Contract Interface

### Community 19 - "collisions.py"
Cohesion: 0.06
Nodes (36): build_facts(), month_completeness(), prepare(), reconcile(), street_month_fact(), _sums(), _crash(), _df() (+28 more)

### Community 20 - "reference_geo.py"
Cohesion: 0.05
Nodes (39): _get_db_conn(), _git_sha(), pipeline_run(), PipelineRun, _sedona_version(), _spark_version(), get_spark(), _jdbc() (+31 more)

### Community 37 - "environment"
Cohesion: 0.53
Nodes (10): CITYPULSE_LAKE_ROOT, PGDATABASE, PGHOST, PGPASSWORD, PGPORT, PGUSER, environment, environment (+2 more)

### Community 38 - "test_run.py"
Cohesion: 0.10
Nodes (7): _mock_conn(), _OneTxn, _sql(), TestPipelineRunFailed, TestPipelineRunFinalStatus, TestPipelineRunNormal, TestPipelineRunRejections

### Community 40 - "migrate"
Cohesion: 0.20
Nodes (10): FLYWAY_LOCATIONS, FLYWAY_PASSWORD, FLYWAY_URL, FLYWAY_USER, command, environment, image, profiles (+2 more)

### Community 41 - "context"
Cohesion: 0.36
Nodes (8): context, dockerfile, target, build, build, build, build, build

### Community 42 - "spark-dev"
Cohesion: 0.25
Nodes (8): postgis, depends_on, condition, spark-dev, depends_on, image, profiles, volumes

### Community 43 - "ingestion"
Cohesion: 0.40
Nodes (5): depends_on, image, profiles, volumes, ingestion

### Community 44 - "spark"
Cohesion: 0.40
Nodes (5): spark, depends_on, image, profiles, volumes

## Knowledge Gaps
- **22 isolated node(s):** `citypulse-ingestion`, `citypulse-spark`, `dev.citypulse:app`, `DB Smoke Test (staging + publish path)`, `Pipeline Run Context Manager (run.py)` (+17 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 275 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **22 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `_has_street()` connect `reference_geo.py` to `CellMonthFact.java`, `collisions.py`?**
  _High betweenness centrality (0.098) - this node is a cross-community bridge._
- **Are the 11 inferred relationships involving `pipeline_run()` (e.g. with `.rejections()` and `.rows_rejected()`) actually correct?**
  _`pipeline_run()` has 11 INFERRED edges - model-reasoned connections that need verification._
- **What connects `citypulse-ingestion`, `citypulse-spark`, `dev.citypulse:app` to the rest of the system?**
  _22 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `PipelineRun` be split into smaller, more focused modules?**
  _Cohesion score 0.1 - nodes in this community are weakly interconnected._
- **Why does `_sums()` connect `collisions.py` to `CellMonthFact.java`, `reference_geo.py`?**
  _High betweenness centrality (0.088) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `get_spark()` (e.g. with `spark()` and `spark()`) actually correct?**
  _`get_spark()` has 5 INFERRED edges - model-reasoned connections that need verification._
- **Should `Data Ingestion Pipeline` be split into smaller, more focused modules?**
  _Cohesion score 0.07337526205450734 - nodes in this community are weakly interconnected._