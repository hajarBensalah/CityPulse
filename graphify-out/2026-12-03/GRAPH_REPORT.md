# Graph Report - CityPulse  (2026-12-03)

## Corpus Check
- Corpus is ~32,847 words - fits in a single context window. You may not need a graph.

## Summary
- 438 nodes · 688 edges · 33 communities (13 shown, 20 thin omitted)
- Extraction: 95% EXTRACTED · 5% INFERRED · 0% AMBIGUOUS · INFERRED: 35 edges (avg confidence: 0.86)
- Token cost: 101,556 input · 0 output

## Community Hubs (Navigation)
- CellMonthFact Domain Model
- Data Ingestion Pipeline
- Collision Cleaning Job
- Backend Test Suite
- Pipeline Run Context
- Spring Boot Config
- Kafka Broker Config
- Data Contracts & Docs
- Spark Test Suite
- Postgres Docker Config
- Architecture Decisions
- Spark Session & DB Smoke
- REST API Controllers
- CellMonthFactId Key
- Spring Boot Application
- Load Protocol
- Zone Profile Concepts
- Rejection Rules
- Collision ID Rule
- Ingestion Package
- Spark Package
- Backend Package
- MapLibre Frontend

## God Nodes (most connected - your core abstractions)
1. `PipelineRun` - 24 edges
2. `CellMonthFact` - 18 edges
3. `DatabaseMigrationTest` - 18 edges
4. `pipeline_run()` - 16 edges
5. `H3Cell` - 15 edges
6. `environment` - 15 edges
7. `clean()` - 13 edges
8. `ingest_collisions()` - 12 edges
9. `_make_row()` - 11 edges
10. `CellMonthFactRepository` - 9 edges

## Surprising Connections (you probably didn't know these)
- `No Business Weights in Spark Rule` --semantically_similar_to--> `ADR-0004: Spark Jobs in PySpark`  [INFERRED] [semantically similar]
  contracts/db/hotspots-v0.md → docs/adr/0004-spark-jobs-in-pyspark.md
- `hotspots.cell_month_fact Table` --references--> `UC1 Accident Hotspots`  [EXTRACTED]
  contracts/db/hotspots-v0.md → README.md
- `Ingestion CLI (ingest.py)` --implements--> `Python Ingestion Component`  [INFERRED]
  docs/WEEK2-GUIDE.md → README.md
- `Database Access Roles (citypulse_writer/reader)` --references--> `Spark + Sedona Compute Jobs`  [EXTRACTED]
  contracts/db/hotspots-v1.md → README.md
- `Pipeline Run Context Manager (run.py)` --implements--> `Load Protocol (staging to publish)`  [INFERRED]
  docs/WEEK2-GUIDE.md → contracts/db/hotspots-v1.md

## Import Cycles
- None detected.

## Hyperedges (group relationships)
- **CityPulse Data Pipeline Flow** — readme_ingestion_python, readme_kafka, readme_spark_sedona, readme_postgresql_postgis, readme_spring_boot_backend, readme_maplibre [EXTRACTED 1.00]
- **Three Use Cases Sharing H3 Grid and Signal Convergence** — readme_uc1_accident_hotspots, readme_uc2_cyclist_risk, readme_uc3_311_complaints, readme_h3_grid, readme_zone_profile, readme_convergence_rule [EXTRACTED 1.00]
- **Hotspots Table Contract Evolution (v0 to v1 with staging)** — contracts_db_hotspots_v0_table_contract, contracts_db_hotspots_v1_table_contract, contracts_db_hotspots_v1_staging_publish, contracts_db_hotspots_v1_load_protocol [EXTRACTED 1.00]

## Communities (33 total, 20 thin omitted)

### Community 0 - "CellMonthFact Domain Model"
Cohesion: 0.05
Nodes (6): CellMonthFact, CellMonthFactRepository, PipelineRun, PipelineRunRepository, H3Cell, H3CellRepository

### Community 1 - "Data Ingestion Pipeline"
Cohesion: 0.08
Nodes (20): download(), fetch_page(), _count_csv_rows(), _count_geojson_features(), _download_soda_paginated(), _download_url(), _get_db_conn(), ingest_collisions() (+12 more)

### Community 2 - "Collision Cleaning Job"
Cohesion: 0.10
Nodes (19): _add_location_status(), _apply_vehicle_code_renames(), _cast_counts(), clean(), _derive_injury_totals(), main(), _normalize_borough(), _normalize_street() (+11 more)

### Community 4 - "Pipeline Run Context"
Cohesion: 0.09
Nodes (10): _get_db_conn(), _git_sha(), pipeline_run(), PipelineRun, _sedona_version(), _spark_version(), _mock_conn(), TestPipelineRunFailed (+2 more)

### Community 5 - "Spring Boot Config"
Cohesion: 0.07
Nodes (26): name, driver-class-name, password, url, username, web, include, enabled (+18 more)

### Community 6 - "Kafka Broker Config"
Cohesion: 0.08
Nodes (25): KAFKA_ADVERTISED_LISTENERS, KAFKA_CONTROLLER_LISTENER_NAMES, KAFKA_CONTROLLER_QUORUM_VOTERS, KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS, KAFKA_INTER_BROKER_LISTENER_NAME, KAFKA_LISTENER_SECURITY_PROTOCOL_MAP, KAFKA_LISTENERS, KAFKA_LOG_DIRS (+17 more)

### Community 7 - "Data Contracts & Docs"
Cohesion: 0.10
Nodes (17): hotspots.cell_gistar Table, hotspots.cell_month_fact Table, Coordinate Validation Rules (NYC bbox, 0-0, null), Injury Count Derivation Rule (subcategories as source of truth), NYC Motor Vehicle Collisions Source Contract, Shared Transformations Package (citypulse_spark.transformations), Collision Cleaning Job (clean_collisions.py), Week 2 Ingestion, Cleaning and Lineage Guide (+9 more)

### Community 8 - "Spark Test Suite"
Cohesion: 0.12
Nodes (6): test_db_smoke_roundtrip(), _build_h3_df(), spark(), test_nearby_points_same_cell(), test_null_coords_get_null_cell(), test_valid_points_get_h3_cell()

### Community 9 - "Postgres Docker Config"
Cohesion: 0.11
Nodes (18): context, dockerfile, POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test (+10 more)

### Community 10 - "Architecture Decisions"
Cohesion: 0.15
Nodes (14): Hotspots V0 Shared Table Contract, Database Access Roles (citypulse_writer/reader), Flyway Migration Plan (V1-V8), Hotspots V1 Shared Table Contract, Ingestion CLI (ingest.py), Data Layers (raw/clean/curated/serving), Data Nature Labels (OBSERVED/CALCULATED/ESTIMATED/RECOMMENDED), Ingestion Modes (backfill/replay/incremental_poll) (+6 more)

### Community 11 - "Spark Session & DB Smoke"
Cohesion: 0.20
Nodes (4): get_spark(), _get_db_conn(), run(), run()

### Community 16 - "Load Protocol"
Cohesion: 0.40
Nodes (5): Load Protocol (staging to publish), Staging Schema + ops.publish() Atomic Pattern, DB Smoke Test (staging + publish path), Pipeline Run Context Manager (run.py), Idempotent Load Pattern

### Community 17 - "Zone Profile Concepts"
Cohesion: 0.67
Nodes (3): Signal Convergence Rule (Levels A/B/C), Zone Profile Module, ZoneSignalProvider Contract Interface

## Knowledge Gaps
- **22 isolated node(s):** `dev.citypulse:app`, `citypulse-ingestion`, `citypulse-spark`, `ZoneSignalProvider Contract Interface`, `Signal Convergence Rule (Levels A/B/C)` (+17 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 182 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **20 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `CellMonthFact` connect `CellMonthFact Domain Model` to `CellMonthFactId Key`?**
  _High betweenness centrality (0.020) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `pipeline_run()` (e.g. with `.rejections()` and `.rows_rejected()`) actually correct?**
  _`pipeline_run()` has 5 INFERRED edges - model-reasoned connections that need verification._
- **What connects `dev.citypulse:app`, `citypulse-ingestion`, `citypulse-spark` to the rest of the system?**
  _22 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `CellMonthFact Domain Model` be split into smaller, more focused modules?**
  _Cohesion score 0.05406746031746032 - nodes in this community are weakly interconnected._
- **Why does `pipeline_run()` connect `Pipeline Run Context` to `Collision Cleaning Job`?**
  _High betweenness centrality (0.018) - this node is a cross-community bridge._
- **Should `Data Ingestion Pipeline` be split into smaller, more focused modules?**
  _Cohesion score 0.08200290275761973 - nodes in this community are weakly interconnected._
- **Should `Collision Cleaning Job` be split into smaller, more focused modules?**
  _Cohesion score 0.09856035437430787 - nodes in this community are weakly interconnected._