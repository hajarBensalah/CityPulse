# Graph Report - CityPulse  (2026-12-03)

## Corpus Check
- 56 files · ~37,528 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 16 file(s) not represented in the graph (top: (none) 9, .properties 2, .lock 2)

## Summary
- 541 nodes · 910 edges · 39 communities (13 shown, 26 thin omitted)
- Extraction: 95% EXTRACTED · 5% INFERRED · 0% AMBIGUOUS · INFERRED: 48 edges (avg confidence: 0.86)
- Token cost: 101,556 input · 0 output

## Graph Freshness
- Built from commit: `95e0b967`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- PipelineRun
- Data Ingestion Pipeline
- Collision Cleaning Job
- Backend Test Suite
- get_spark
- Spring Boot Config
- Kafka Broker Config
- Data Contracts & Docs
- test_db_smoke.py
- Postgres Docker Config
- Architecture Decisions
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
- # File Tree: CityPulse.md
- run.py

## God Nodes (most connected - your core abstractions)
1. `PipelineRun` - 24 edges
2. `pipeline_run()` - 18 edges
3. `CellMonthFact` - 18 edges
4. `DatabaseMigrationTest` - 18 edges
5. `PipelineRun` - 17 edges
6. `H3Cell` - 15 edges
7. `environment` - 15 edges
8. `run_job()` - 14 edges
9. `clean()` - 14 edges
10. `ingest_collisions()` - 13 edges

## Surprising Connections (you probably didn't know these)
- `No Business Weights in Spark Rule` --semantically_similar_to--> `ADR-0004: Spark Jobs in PySpark`  [INFERRED] [semantically similar]
  contracts/db/hotspots-v0.md → docs/adr/0004-spark-jobs-in-pyspark.md
- `Database Access Roles (citypulse_writer/reader)` --references--> `Spark + Sedona Compute Jobs`  [EXTRACTED]
  contracts/db/hotspots-v1.md → README.md
- `Ingestion CLI (ingest.py)` --implements--> `Python Ingestion Component`  [INFERRED]
  docs/WEEK2-GUIDE.md → README.md
- `Pipeline Run Context Manager (run.py)` --implements--> `Load Protocol (staging to publish)`  [INFERRED]
  docs/WEEK2-GUIDE.md → contracts/db/hotspots-v1.md
- `hotspots.cell_month_fact Table` --references--> `UC1 Accident Hotspots`  [EXTRACTED]
  contracts/db/hotspots-v0.md → README.md

## Import Cycles
- None detected.

## Hyperedges (group relationships)
- **CityPulse Data Pipeline Flow** — readme_ingestion_python, readme_kafka, readme_spark_sedona, readme_postgresql_postgis, readme_spring_boot_backend, readme_maplibre [EXTRACTED 1.00]
- **Hotspots Table Contract Evolution (v0 to v1 with staging)** — contracts_db_hotspots_v0_table_contract, contracts_db_hotspots_v1_table_contract, contracts_db_hotspots_v1_staging_publish, contracts_db_hotspots_v1_load_protocol [EXTRACTED 1.00]
- **Three Use Cases Sharing H3 Grid and Signal Convergence** — readme_uc1_accident_hotspots, readme_uc2_cyclist_risk, readme_uc3_311_complaints, readme_h3_grid, readme_zone_profile, readme_convergence_rule [EXTRACTED 1.00]

## Communities (39 total, 26 thin omitted)

### Community 1 - "Data Ingestion Pipeline"
Cohesion: 0.08
Nodes (19): _count_csv_rows(), _count_geojson_features(), _download_soda_paginated(), _download_url(), _get_db_conn(), ingest_collisions(), ingest_nta(), main() (+11 more)

### Community 2 - "Collision Cleaning Job"
Cohesion: 0.08
Nodes (22): lake_path(), _add_location_status(), _apply_vehicle_code_renames(), _cast_counts(), clean(), _derive_injury_totals(), main(), _normalize_borough() (+14 more)

### Community 4 - "get_spark"
Cohesion: 0.09
Nodes (10): _get_db_conn(), get_spark(), write_staging(), run(), run(), _build_h3_df(), spark(), test_nearby_points_same_cell() (+2 more)

### Community 5 - "Spring Boot Config"
Cohesion: 0.07
Nodes (26): name, driver-class-name, password, url, username, web, include, enabled (+18 more)

### Community 6 - "Kafka Broker Config"
Cohesion: 0.10
Nodes (21): KAFKA_ADVERTISED_LISTENERS, KAFKA_CONTROLLER_LISTENER_NAMES, KAFKA_CONTROLLER_QUORUM_VOTERS, KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS, KAFKA_INTER_BROKER_LISTENER_NAME, KAFKA_LISTENER_SECURITY_PROTOCOL_MAP, KAFKA_LISTENERS, KAFKA_LOG_DIRS (+13 more)

### Community 7 - "Data Contracts & Docs"
Cohesion: 0.10
Nodes (17): hotspots.cell_gistar Table, hotspots.cell_month_fact Table, Coordinate Validation Rules (NYC bbox, 0-0, null), Injury Count Derivation Rule (subcategories as source of truth), NYC Motor Vehicle Collisions Source Contract, Shared Transformations Package (citypulse_spark.transformations), Collision Cleaning Job (clean_collisions.py), Week 2 Ingestion, Cleaning and Lineage Guide (+9 more)

### Community 9 - "Postgres Docker Config"
Cohesion: 0.13
Nodes (15): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, container_name (+7 more)

### Community 10 - "Architecture Decisions"
Cohesion: 0.15
Nodes (14): Hotspots V0 Shared Table Contract, Database Access Roles (citypulse_writer/reader), Flyway Migration Plan (V1-V8), Hotspots V1 Shared Table Contract, Ingestion CLI (ingest.py), Data Layers (raw/clean/curated/serving), Data Nature Labels (OBSERVED/CALCULATED/ESTIMATED/RECOMMENDED), Ingestion Modes (backfill/replay/incremental_poll) (+6 more)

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
Cohesion: 0.07
Nodes (21): PipelineRun, assign_nta(), build_grid(), build_nta(), _ewkb(), features_df(), main(), _reject() (+13 more)

### Community 38 - "run.py"
Cohesion: 0.11
Nodes (8): _git_sha(), pipeline_run(), _sedona_version(), _spark_version(), _mock_conn(), TestPipelineRunFailed, TestPipelineRunNormal, TestPipelineRunRejections

## Knowledge Gaps
- **22 isolated node(s):** `citypulse-ingestion`, `citypulse-spark`, `dev.citypulse:app`, `Flyway Migration Plan (V1-V8)`, `Ingestion CLI (ingest.py)` (+17 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 217 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **26 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `services` connect `services` to `Postgres Docker Config`, `Kafka Broker Config`?**
  _High betweenness centrality (0.020) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `pipeline_run()` (e.g. with `.rejections()` and `.rows_rejected()`) actually correct?**
  _`pipeline_run()` has 5 INFERRED edges - model-reasoned connections that need verification._
- **What connects `citypulse-ingestion`, `citypulse-spark`, `dev.citypulse:app` to the rest of the system?**
  _22 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `PipelineRun` be split into smaller, more focused modules?**
  _Cohesion score 0.1 - nodes in this community are weakly interconnected._
- **Why does `pipeline_run()` connect `run.py` to `Collision Cleaning Job`, `get_spark`, `reference_geo.py`?**
  _High betweenness centrality (0.015) - this node is a cross-community bridge._
- **Are the 4 inferred relationships involving `PipelineRun` (e.g. with `build_nta()` and `_reject()`) actually correct?**
  _`PipelineRun` has 4 INFERRED edges - model-reasoned connections that need verification._
- **Should `Data Ingestion Pipeline` be split into smaller, more focused modules?**
  _Cohesion score 0.08326530612244898 - nodes in this community are weakly interconnected._