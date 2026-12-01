# ADR-0004: Spark Jobs in PySpark

**Status:** Accepted  
**Date:** 2026-11-30  
**Deciders:** Zac (data platform), teammate (backend)

## Context

The CityPulse design spec defaulted to writing Spark jobs in Java so that
the backend (Spring Boot) and the data platform could share code — transformation
logic, domain objects, and test utilities.

In practice the two sides have different responsibilities:

- **Data platform (Spark jobs):** ingest public datasets, clean and validate
  records, geocode with Sedona/H3, and produce raw counts and statistics
  (e.g. crashes per H3 cell per month, unlocated totals, completeness checks).
- **Backend (Spring Boot):** apply business rules — severity weights, trend
  scoring, ranking algorithms — on top of the raw tables the jobs write.

The boundary between them is a set of PostGIS tables defined by a shared
contract (`contracts/db/hotspots-v0.md`). No transformation logic actually
needs to cross that boundary.

## Decision

**Write all Spark jobs in PySpark**, using the `apache-sedona` Python bindings
for spatial operations and Uber H3 (via Sedona's `ST_H3CellIDs`).

Target stack:

| Component       | Version                                               |
| --------------- | ----------------------------------------------------- |
| Python          | 3.11                                                  |
| PySpark         | 4.0.5                                                 |
| apache-sedona   | 1.9.1                                                 |
| Sedona jar      | `sedona-spark-shaded-4.0_2.13:1.9.1`                  |
| GeoTools jar    | `geotools-wrapper:1.9.1-33.5`                         |
| Java runtime    | 17 (required by Spark 4)                              |

## Rationale

1. **Owner expertise.** The data platform owner (Zac) works in Python.
   Writing jobs in Java would add friction and slow delivery with no
   corresponding benefit, since there is no shared logic to reuse.

2. **Industry norm.** PySpark is the dominant language for data engineering
   on Spark. Libraries (Sedona, pandas, DuckDB for profiling) have
   first-class Python APIs. Hiring, tutorials, and community support
   all skew toward Python.

3. **Less code.** PySpark DataFrame programs are typically shorter than
   their Java equivalents — fewer type annotations, no build tooling
   (Maven/Gradle), no boilerplate for `SparkSession` setup.

4. **Shared transformations package.** Batch jobs (this phase) and future
   streaming jobs will import the same `citypulse_spark.transformations`
   module, so cleaning and H3 logic is written once in Python.

## Consequences

### Positive

- Faster iteration for the data platform owner.
- Profiling notebooks (DuckDB / PySpark) and production jobs share the
  same language, so exploration flows into production naturally.
- The `transformations` package is testable with `pytest` without spinning
  up a full Spark cluster.

### Negative

- **No code sharing between jobs and backend.** Acceptable because the
  two sides share _data_ (PostGIS tables), not _logic_. Business rules
  stay in Java. The contract test suite validates the schema and
  semantics at the boundary.
- **Two language ecosystems in the monorepo.** Mitigated by keeping each
  in its own subtree (`data-platform/` vs `backend/`) with independent
  dependency management (`uv` / `pyproject.toml` vs Maven).
- **JVM still required at runtime.** PySpark runs on the JVM, so the
  Docker image includes a Java 17 JRE. This is not additional overhead
  compared to Java Spark; it is simply not removed.

## Alternatives Considered

| Alternative                        | Why rejected                                                                                        |
| ---------------------------------- | --------------------------------------------------------------------------------------------------- |
| Java Spark jobs                    | No shared logic to justify forcing the data owner into Java. Slower iteration.                      |
| Scala Spark jobs                   | Same JVM arguments apply; Scala is less familiar to the data owner and has a steeper learning curve. |
| Plain Python (no Spark)            | Feasible for 2 M rows today, but Spark gives us streaming, partitioned writes, and Sedona H3.       |
| dbt (SQL-only transformations)     | Cannot call Sedona spatial functions or write to PostGIS directly.                                  |
