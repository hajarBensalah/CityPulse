# Graph Report - CityPulse  (2026-12-03)

## Corpus Check
- 55 files · ~35,850 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 16 file(s) not represented in the graph (top: (none) 9, .properties 2, .lock 2)

## Summary
- 494 nodes · 768 edges · 46 communities (20 shown, 26 thin omitted)
- Extraction: 95% EXTRACTED · 5% INFERRED · 0% AMBIGUOUS · INFERRED: 37 edges (avg confidence: 0.86)
- Token cost: 101,556 input · 0 output

## Graph Freshness
- Built from commit: `7f92d660`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- PipelineRun
- Data Ingestion Pipeline
- Collision Cleaning Job
- Backend Test Suite
- clean_collisions.py
- Spring Boot Config
- Kafka Broker Config
- Data Contracts & Docs
- test_clean_collisions.py
- Postgres Docker Config
- Architecture Decisions
- environment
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
- CellMonthFact
- H3Cell
- PipelineRunRepository
- # File Tree: CityPulse.md
- test_run.py
- migrate
- services
- spark
- context
- kafka
- ingestion
- ingestion-dev

## God Nodes (most connected - your core abstractions)
1. `PipelineRun` - 24 edges
2. `CellMonthFact` - 18 edges
3. `DatabaseMigrationTest` - 18 edges
4. `pipeline_run()` - 16 edges
5. `H3Cell` - 15 edges
6. `environment` - 15 edges
7. `clean()` - 14 edges
8. `ingest_collisions()` - 13 edges
9. `_make_row()` - 12 edges
10. `ingest_nta()` - 10 edges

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

## Communities (46 total, 26 thin omitted)

### Community 1 - "Data Ingestion Pipeline"
Cohesion: 0.08
Nodes (19): _count_csv_rows(), _count_geojson_features(), _download_soda_paginated(), _download_url(), _get_db_conn(), ingest_collisions(), ingest_nta(), main() (+11 more)

### Community 2 - "Collision Cleaning Job"
Cohesion: 0.09
Nodes (10): _add_location_status(), _make_row(), spark(), TestDerivedTotals, TestDuplicateRejection, TestLakePath, TestLocationStatus, TestNullBorough (+2 more)

### Community 4 - "clean_collisions.py"
Cohesion: 0.07
Nodes (22): _get_db_conn(), _git_sha(), pipeline_run(), PipelineRun, _sedona_version(), _spark_version(), get_spark(), lake_path() (+14 more)

### Community 5 - "Spring Boot Config"
Cohesion: 0.07
Nodes (26): name, driver-class-name, password, url, username, web, include, enabled (+18 more)

### Community 6 - "Kafka Broker Config"
Cohesion: 0.13
Nodes (15): KAFKA_ADVERTISED_LISTENERS, KAFKA_CONTROLLER_LISTENER_NAMES, KAFKA_CONTROLLER_QUORUM_VOTERS, KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS, KAFKA_INTER_BROKER_LISTENER_NAME, KAFKA_LISTENER_SECURITY_PROTOCOL_MAP, KAFKA_LISTENERS, KAFKA_LOG_DIRS (+7 more)

### Community 7 - "Data Contracts & Docs"
Cohesion: 0.10
Nodes (17): hotspots.cell_gistar Table, hotspots.cell_month_fact Table, Coordinate Validation Rules (NYC bbox, 0-0, null), Injury Count Derivation Rule (subcategories as source of truth), NYC Motor Vehicle Collisions Source Contract, Shared Transformations Package (citypulse_spark.transformations), Collision Cleaning Job (clean_collisions.py), Week 2 Ingestion, Cleaning and Lineage Guide (+9 more)

### Community 8 - "test_clean_collisions.py"
Cohesion: 0.12
Nodes (6): test_db_smoke_roundtrip(), _build_h3_df(), spark(), test_nearby_points_same_cell(), test_null_coords_get_null_cell(), test_valid_points_get_h3_cell()

### Community 9 - "Postgres Docker Config"
Cohesion: 0.12
Nodes (17): dockerfile, POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout (+9 more)

### Community 10 - "Architecture Decisions"
Cohesion: 0.15
Nodes (14): Hotspots V0 Shared Table Contract, Database Access Roles (citypulse_writer/reader), Flyway Migration Plan (V1-V8), Hotspots V1 Shared Table Contract, Ingestion CLI (ingest.py), Data Layers (raw/clean/curated/serving), Data Nature Labels (OBSERVED/CALCULATED/ESTIMATED/RECOMMENDED), Ingestion Modes (backfill/replay/incremental_poll) (+6 more)

### Community 11 - "environment"
Cohesion: 0.53
Nodes (10): CITYPULSE_LAKE_ROOT, PGDATABASE, PGHOST, PGPASSWORD, PGPORT, PGUSER, environment, environment (+2 more)

### Community 16 - "Load Protocol"
Cohesion: 0.40
Nodes (5): Load Protocol (staging to publish), Staging Schema + ops.publish() Atomic Pattern, DB Smoke Test (staging + publish path), Pipeline Run Context Manager (run.py), Idempotent Load Pattern

### Community 17 - "Zone Profile Concepts"
Cohesion: 0.67
Nodes (3): Signal Convergence Rule (Levels A/B/C), Zone Profile Module, ZoneSignalProvider Contract Interface

### Community 38 - "test_run.py"
Cohesion: 0.19
Nodes (4): _mock_conn(), TestPipelineRunFailed, TestPipelineRunNormal, TestPipelineRunRejections

### Community 39 - "migrate"
Cohesion: 0.20
Nodes (10): FLYWAY_LOCATIONS, FLYWAY_PASSWORD, FLYWAY_URL, FLYWAY_USER, command, environment, image, profiles (+2 more)

### Community 40 - "services"
Cohesion: 0.22
Nodes (8): services, spark-dev, image, profiles, volumes, volumes, kafkadata, pgdata

### Community 41 - "spark"
Cohesion: 0.22
Nodes (9): postgis, depends_on, condition, spark, depends_on, depends_on, image, profiles (+1 more)

### Community 42 - "context"
Cohesion: 0.53
Nodes (6): context, target, build, build, build, build

### Community 43 - "kafka"
Cohesion: 0.33
Nodes (6): container_name, image, ports, restart, volumes, kafka

### Community 44 - "ingestion"
Cohesion: 0.40
Nodes (5): depends_on, image, profiles, volumes, ingestion

### Community 45 - "ingestion-dev"
Cohesion: 0.40
Nodes (5): depends_on, image, profiles, volumes, ingestion-dev

## Knowledge Gaps
- **22 isolated node(s):** `citypulse-ingestion`, `citypulse-spark`, `dev.citypulse:app`, `Flyway Migration Plan (V1-V8)`, `Ingestion CLI (ingest.py)` (+17 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 208 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **26 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `services` connect `services` to `migrate`, `Postgres Docker Config`, `spark`, `kafka`, `ingestion`, `ingestion-dev`?**
  _High betweenness centrality (0.025) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `pipeline_run()` (e.g. with `.rejections()` and `.rows_rejected()`) actually correct?**
  _`pipeline_run()` has 5 INFERRED edges - model-reasoned connections that need verification._
- **What connects `citypulse-ingestion`, `citypulse-spark`, `dev.citypulse:app` to the rest of the system?**
  _22 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `PipelineRun` be split into smaller, more focused modules?**
  _Cohesion score 0.1 - nodes in this community are weakly interconnected._
- **Why does `PipelineRun` connect `PipelineRun` to `CellMonthFact.java`, `PipelineRunRepository`?**
  _High betweenness centrality (0.017) - this node is a cross-community bridge._
- **Should `Data Ingestion Pipeline` be split into smaller, more focused modules?**
  _Cohesion score 0.07918552036199095 - nodes in this community are weakly interconnected._
- **Why does `CellMonthFact` connect `CellMonthFact` to `CellMonthFact.java`, `CellMonthFactId Key`?**
  _High betweenness centrality (0.016) - this node is a cross-community bridge._