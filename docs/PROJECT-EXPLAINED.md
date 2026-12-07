# CityPulse, explained simply

This document explains **what CityPulse is for**, **how we built it**, and **what each technology does to help**. It avoids jargon. When a technical word is needed, it is explained first.

---

## 1. The problem we solve

### 1.1 The situation

New York City publishes the details of every road crash the police record. That is **more than 2.3 million crashes**. For each one we know the date, the time, the location (latitude and longitude), the streets, how many people were hurt or killed, and whether they were drivers, pedestrians or cyclists.

This data is public and free. But in its raw form, nobody can use it to make a decision:

- It is **huge**. You cannot open 2.3 million rows in a spreadsheet and "see" anything.
- It is **messy**. Some crashes have no location, some have a location of `0, 0` (in the middle of the ocean), some rows are duplicated, some dates are broken.
- It **changes**. The city sometimes stops updating it (in 2026 it stopped from June to October), or renames columns.
- A simple total **hides the real story**. Saying "Brooklyn had 50,000 crashes" does not tell you *which intersection* is dangerous.

### 1.2 The real question

A city can only fix a few dangerous places each year. So the people in charge of road safety need to answer one question well:

> **Where do crashes keep happening, how serious are they, and is it getting worse?**

If they pick the wrong places, people keep getting hurt in the places nobody looked at.

### 1.3 What CityPulse does

CityPulse turns the raw crash data into a **map of New York** that shows:

- the **small zones** (a few blocks each) where crashes concentrate,
- which of those zones are **real hotspots** (more crashes than chance can explain), and not just busy places,
- **groups** of hotspots that touch each other (a dangerous corridor or neighborhood),
- for any zone you click: the list of its crashes, how serious they were, at what hours, on which streets, and the main causes.

The screen always shows **how old the data is**, and one click (« À propos des données ») shows **where it comes from** and **whether it was observed or calculated**. The tool never pretends to know more than it does.

### 1.4 The bigger plan

The project was designed for three questions (called "use cases"):

| # | Question | Status |
|---|----------|--------|
| 1 | **Where do crashes concentrate (hotspots)?** | **Built and working** |
| 2 | Where is it most dangerous to ride a bike, given how many cyclists pass there? | Designed, not built yet |
| 3 | Where do citizens keep reporting the same infrastructure problem (311 complaints)? | Designed, not built yet |

Everything below describes use case 1, which is the one running today. The architecture was built so that cases 2 and 3 can be added later **without changing** what already exists.

### 1.5 What CityPulse does *not* claim

- It does **not predict** future crashes. It describes the past.
- It does **not find causes**. A hotspot says "look here", not "this is why".
- It does **not invent data**. A crash without a valid location is counted as "unlocated", never placed on the map at a guessed position.

---

## 2. Four simple ideas you need first

### 2.1 Cutting the city into small hexagons (H3 cells)

To compare places fairly, we need zones of the **same size**. Neighborhoods are bad for this: some are huge, some are tiny, so a huge one always "wins".

We use **H3**, a free system made by Uber that cuts the whole planet into hexagons. At the size we chose (called "resolution 9"), one hexagon covers about **0.1 km²**, around **175 m per side**, which is a few city blocks. New York is covered by about **25,000** of these cells.

Why hexagons? Because every hexagon has exactly **6 neighbors**, all at the same distance. That makes "look at a cell and its neighbors" simple and fair.

Every crash is placed in the hexagon that contains it. Then we can count crashes **per cell, per month**.

### 2.2 What a "hotspot" really is

A cell with many crashes is not automatically a hotspot. A long avenue full of traffic will always have crashes.

A **hotspot** is a cell where the cell **and its neighbors together** have clearly more crashes than the city average, **more than chance alone could explain**.

We measure this with a well-known statistical test called **Getis-Ord Gi\*** (say "G-i-star"). In simple words:

1. Take a cell and its 6 neighbors.
2. Add up their crashes.
3. Compare that total to what you would expect if crashes were spread evenly across the city.
4. The result is a **z-score**: a number that says "how far from normal" this group is. A big positive z-score means "much more than normal".
5. From the z-score we get a **p-value**: the chance that this happened by pure luck. A small p-value means "very unlikely to be luck".

### 2.3 Avoiding false alarms (Benjamini-Hochberg)

When you test **7,600 cells** at once, some will look significant **by luck alone**, like flipping a coin many times and getting 8 heads in a row somewhere.

To avoid this, we apply a correction called **Benjamini-Hochberg**. It makes the test stricter when there are many cells, so that among the cells we call "hotspot", the share of false alarms stays small (at most 5%).

Final rule: a cell is a **hotspot** if its z-score is positive (more crashes than normal) **and** it passes the corrected test.

### 2.4 Labels on every number

Every value shown carries a label so nobody confuses a fact with a calculation:

| Label | Meaning | Example |
|-------|---------|---------|
| **OBSERVED** | Read directly from the source data | "12 crashes in this cell in 2025" |
| **CALCULATED** | The result of a formula on observed values | The Gi\* z-score, the hotspot flag |

Each screen also shows **how old the data is** (a "data age" badge) and **which processing run** produced it.

---

## 3. How the solution works: the journey of the data

Here is the full path, from the city's website to the map on your screen.

```mermaid
flowchart LR
  SRC["NYC Open Data<br/>crashes + neighborhoods"] --> ING["1. Ingestion<br/>(Python)"]
  ING --> RAW[("raw files")]
  RAW --> CLEAN["2. Cleaning<br/>(PySpark)"]
  CLEAN --> SILVER[("clean files<br/>(Parquet)")]
  SILVER --> FACTS["3. Counting per cell<br/>(PySpark + Sedona + H3)"]
  FACTS --> STG[("staging tables")]
  STG --> PUB["4. Safe publish<br/>ops.publish()"]
  PUB --> DB[("PostgreSQL + PostGIS")]
  DB --> GI["5. Hotspot statistics<br/>(PySpark, Gi*)"]
  GI --> STG
  DB --> API["6. Backend API<br/>(Spring Boot, Java)"]
  API --> MAP["7. Web map<br/>(TypeScript + MapLibre)"]
```

### Step 0: the grid and the neighborhoods (`reference_geo` job)

Before handling crashes, we prepare the "background map":

- We download the official **262 neighborhood boundaries** of New York (called NTAs).
- We build the **H3 hexagon grid** over the whole city (about 25,000 cells).
- We link each hexagon to the neighborhood that contains its center. (Cells over water have no neighborhood.)

These go into the `ref` tables in the database. Every other step reuses them.

### Step 1: Ingestion (getting the data)

A Python program downloads the crash file from NYC Open Data.

It does three useful checks:

- It computes a **fingerprint** of the file (a SHA-256 checksum). If we download the exact same file twice, we know it and do not register it again.
- It **counts the rows** and records **when** the data was retrieved and how recent it is.
- It writes a record in a table called `ops.source_snapshot`, so we always know which version of the data we are working with.

The file is saved untouched in the **raw** folder of our "data lake" (a folder of files on disk).

### Step 2: Cleaning (making the data trustworthy)

A PySpark job reads the raw file and fixes or rejects bad rows:

- Column names are made uniform (`CRASH DATE` becomes `crash_date`).
- Dates and times are parsed. Rows with an **impossible date** are rejected.
- Rows with **no ID**, **negative victim counts**, or **duplicates** are rejected.
- Each crash gets a **location status**:
  - `LOCATED` if its coordinates are inside New York,
  - `UNLOCATED` if they are missing, equal to `0, 0`, or outside the city.
  Unlocated crashes are **kept and counted**, never thrown away and never given a fake position.
- Borough names and street names are cleaned up (spaces, capital letters).

Every rejected row is **counted with a reason** (`MISSING_ID`, `INVALID_DATE`, `NEGATIVE_COUNT`, `DUPLICATE_ID`) in the `ops` tables. So we can always say "we dropped X rows and here is why".

The result is written as **clean** Parquet files, split by year.

### Step 3: Counting per cell and per month (`collisions` job)

A second PySpark job takes the clean crashes and:

1. Puts each located crash in its **H3 cell**.
2. Counts, **for each cell and each month**: crashes with a death, crashes with injuries, crashes with no injury, crashes where a cyclist was hurt.
3. Counts the **unlocated** crashes per month and borough (to show how much data is missing).
4. Checks whether each month is **complete** (a month still in progress, or a period where the city stopped publishing, is marked as such).
5. Counts crashes **per street** per month.
6. Keeps **one row per located crash** with its exact point, so the map can show the real crash positions.

Important rule: this job produces **raw counts only**. No weights, no rankings, no "this is dangerous". Decisions belong to the backend (see section 5).

Result on the real data: about **482,000 rows** of counts, covering **6,700 cells** over **128 months**.

### Step 4: Publishing safely (`staging` + `ops.publish()`)

The jobs never write directly into the tables the website reads. Instead:

1. They write into **staging** tables (a waiting room).
2. They call one database function, `ops.publish()`, which:
   - locks the tables so two jobs cannot publish at the same time,
   - checks the data (for example, that the run really succeeded),
   - replaces the old data with the new data **in one single step** (all or nothing),
   - records which run is now "live" in `ops.published_run`.

Why this matters: the website **never sees half-loaded data**. Either the old version or the new version is visible, never a mix. And if a job crashes in the middle, nothing breaks.

### Step 5: Finding the hotspots (`gistar` job)

A third PySpark job reads the published counts and computes, for every cell:

- the **Gi\* z-score** and **p-value** (section 2.2),
- for **5 time windows**: the last 36 complete months, 2023, 2024, 2025, 2026,
- and **4 variables**: fatal crashes, injury crashes, no-injury crashes, cyclist-hurt crashes.

That gives 20 combinations and about **151,000 results**.

It also builds **clusters**(DBScan): hotspot cells that touch each other are grouped together (like connecting the dots). On the real data this gives about **700 clusters**. A cluster shows a dangerous *area* rather than one isolated block.

These results are published the same safe way (step 4).

### Step 6: The backend API (Spring Boot, Java)

The backend is a web server that **reads** the published tables and answers questions from the map. It never writes data and never reads the raw files.

This is where the **business rules** live:

- applying the **Benjamini-Hochberg** correction and deciding which cells are "significant" and which are "hotspots",
- **ranking** cells by z-score,
- building the **summary of one cell**: total crashes, severity split, victims, top 5 causes, top 3 streets, crashes by hour of day and by weekday, neighborhood name.

Main questions it can answer (all under `/api/v1/...`):

| Question | Endpoint |
|----------|----------|
| What are the top hotspot cells? | `GET /hotspots/gistar` |
| What are the stats of this one cell? | `GET /hotspots/cells/{id}/gistar` |
| Give me a full summary of this cell | `GET /hotspots/cells/{id}/summary` |
| Which crashes happened in this cell? | `GET /hotspots/cells/{id}/crashes` |
| Monthly counts of this cell | `GET /hotspots/cells/{id}/months` |
| Where are the hotspot clusters? | `GET /hotspots/clusters` |
| What dates does each time window cover? | `GET /hotspots/windows` |
| How much data is missing? | `GET /hotspots/data-quality` |
| How fresh is the data? Which runs are live? | `GET /platform/freshness`, `GET /platform/runs` |
| Neighborhoods and cells geometry | `GET /geo/ntas`, `GET /geo/cells` |

### Step 7: The map (frontend)

The web page (in French) is written for people who are not statisticians: it speaks of **danger levels**, places and crash counts, not z-scores. It shows a map of New York where:

- each hexagon gets one of **four danger levels**: *Zone très dangereuse* (▲▲, significant and z ≥ 3), *Zone à risque* (▲, significant and z > 0), *Situation normale* (●, not significant) and *Plus sûre que les alentours* (▼, significant and z < 0). One function, `niveauDanger(z, significant)` in `src/domain/niveau.ts`, decides the level for the map, legend, ranking, panel and tooltip, so they always agree. Each level has an icon as well as a colour, so it never depends on colour alone,
- the two "dangerous" levels are exactly the backend's **hotspots** (significant ∧ z > 0). "Normal" cells are faded, and **clusters** are drawn with dashed lines (« Groupe de zones dangereuses »),
- you choose the **period** and the **type of accident** (fatal, injury, …) from menus,
- hovering a cell shows a **tooltip** with its place name, level and crash count, e.g. « Woodside · Zone à risque · 50 accidents »,
- a **ranking** (« Classement ») lists the zones by place name with their crash and death counts. By default it shows only dangerous zones (a checkbox turns this off) and pages through them 20 at a time. Clicking one flies the map to it,
- clicking a cell **zooms in**, draws **its crashes as colored points** (by severity) and opens a **side panel** that reads like a short report:
  - a summary sentence, e.g. « 50 accidents en 3 ans, surtout entre 17 h et 19 h, principalement sur Brooklyn Queens Expressway. Cause la plus fréquente : inattention du conducteur. »,
  - the danger level and « Plus accidentée que X % des zones de NYC »,
  - key figures (crashes, injured, killed) and who is hit (cyclists, pedestrians, motorcyclists),
  - the peak hours, the riskiest weekday, the monthly trend (*hausse / baisse / stable*), the top causes translated into French with their share, and the main streets,
  - the statistics (z, p, BH, rank, H3 id) only under « Détails techniques »,
- the top bar shows the **data date** and a **data-age badge**. Provenance (observed or calculated, source, grid, method version, run, publication time) sits in an « À propos des données » popover.

The plain-language text is built by pure functions in `src/domain/resume.ts` (place name, peak hour, riskiest day, trend, causes, summary sentence), which `tests/resume.test.ts` tests. The ranking and tooltip need each cell's place name and crash count, but only `/hotspots/cells/{id}/summary` returns them. `src/api/summaryCache.ts` therefore loads summaries lazily (only for the visible ranking rows and the hovered cell) and keeps one copy per cell, period and type of accident (see `frontend/API-GAPS.md` §7).

---

## 4. Each technology and how it helped

### 4.1 Python (ingestion)

**What it is:** a simple, popular programming language.

**What it does here:** downloads the datasets, computes their fingerprint, counts rows, and registers each download in the database.

**Why it helped:** downloading files and calling web APIs takes a few lines in Python. We used `uv` to manage Python packages so everyone gets the same versions.

### 4.2 The data lake (raw and clean files, Parquet)

**What it is:** a folder on disk organized in layers: `raw/` (exactly what we downloaded) and `clean/` (validated data). Clean data is stored in **Parquet**, a compressed file format made for analysis.

**Why it helped:**
- We **keep the original file**, so we can always redo the cleaning if we find a bug.
- Parquet is much **smaller and faster** to read than CSV, because it stores data column by column.

### 4.3 Apache Spark, with PySpark

**What it is:** Spark is an engine that processes very large data by splitting the work into pieces and running them in parallel. PySpark lets us write Spark programs in Python.

**What it does here:** cleaning 2.3 million crashes, counting them per cell and month, and computing the hotspot statistics for 20 combinations.

**Why it helped:**
- It handles millions of rows comfortably on a laptop, and would scale to a cluster if the data grew.
- We chose **Python rather than Java** for these jobs (decision recorded in `docs/adr/0004-spark-jobs-in-pyspark.md`) because the data engineer works in Python, the code is shorter, and the jobs share no logic with the Java backend anyway. The two sides share **data** (tables), not code.

### 4.4 Apache Sedona and H3 (geography in Spark)

**What it is:** Sedona adds map functions to Spark ("is this point inside this shape?", "which hexagon contains this point?"). H3 is the hexagon grid system (section 2.1).

**What it does here:** builds the hexagon grid over New York, links each hexagon to its neighborhood, and places each crash in its hexagon. It also finds each cell's neighbors for the Gi\* test and for building clusters.

**Why it helped:** placing millions of points into shapes is slow if done naively. Sedona does it efficiently inside Spark. H3 gives equal-size zones and makes "neighbors" trivial.

### 4.5 PostgreSQL + PostGIS (+ the H3 extension)

**What it is:** PostgreSQL is a reliable database. PostGIS adds geography to it: it can store shapes and points and answer questions like "which cells are inside this rectangle?". The H3 extension lets the database understand hexagon IDs too.

**What it does here:** it is the **meeting point** between the data side and the backend. It stores:
- `ref`: the grid and the neighborhoods,
- `hotspots`: counts, crash points, Gi\* results, clusters,
- `ops`: downloads, job runs, rejected rows, which version is live,
- `staging`: the waiting room before publishing.

**Why it helped:**
- The backend can quickly find "cells in the visible part of the map" thanks to **spatial indexes**.
- It turns shapes into **GeoJSON** (the standard format the map understands) directly.
- The `ops.publish()` function gives **all-or-nothing** updates, so users never see half-loaded data.
- Separate database **roles** mean the jobs can write only to staging, and the backend can only read.

### 4.6 Flyway (database versions)

**What it is:** a tool that creates and updates the database structure from numbered SQL files (`V1__...sql`, `V2__...sql`, … `V10__...sql`).

**Why it helped:** everyone (each developer, the tests, Docker) gets **exactly the same database structure**, built step by step in the same order. A change is a new file, never an edit to an old one, so history stays clear.

### 4.7 Spring Boot and Java 21 (backend)

**What it is:** Spring Boot is the most common Java framework for building web servers and APIs.

**What it does here:** answers the map's questions (section 3, step 6) and applies the business rules (BH correction, ranking, cell summary).

**How it is organized (and why):**
- **One application split into modules** (a "modular monolith"): `shared-kernel` (basic types like cell ID, time window), `platform` (data freshness, job runs), `usecase-hotspots` (everything about crashes), `app` (puts it all together). Future use cases will be new modules next to `usecase-hotspots`. One app is much simpler to run than many small services, but the modules keep things separate.
- **Hexagonal architecture** inside each module: the business rules sit in the center and do not depend on the database or the web. The database and the web are "adapters" plugged around them. Result: the rules can be **tested alone**, in milliseconds, without starting a database.
- **ArchUnit** tests check automatically that modules do not reach into each other. If someone breaks the rule, the build fails.
- **Caching:** heavy results (all Gi\* values for a window, the cluster list, crashes of a cell) are kept in memory, labeled with the ID of the live run. When a new run is published, the ID changes, so old results are never served by mistake.
- **OpenAPI (springdoc):** generates an automatic, browsable documentation of every endpoint.

**Why the rules are in Java and not in Spark:** if a rule (a weight, a threshold, a significance level) lived in Spark, changing it would mean re-running long jobs. In Java, it is a setting change and a restart. So: **Spark counts, Java decides.**

### 4.8 TypeScript, Vite, MapLibre and h3-js (frontend)

**What they are:**
- **TypeScript**: JavaScript with types, which catches many mistakes before the page even runs.
- **Vite**: a fast tool to run and build the web page during development.
- **MapLibre GL**: a free library that draws interactive maps in the browser (zoom, click, layers).
- **h3-js**: the H3 hexagon library for the browser, used to turn cell IDs into hexagon shapes on the map.

**Why they helped:**
- MapLibre draws thousands of hexagons and crash points smoothly, and groups points together when zoomed out.
- No heavy UI framework was needed: the page is small, so plain TypeScript keeps it simple.
- The code is split into `api/` (talking to the backend), `domain/` (pure logic, easy to test, such as the danger levels and summary sentences), `i18n/` (all the French text in one file, `fr.ts`) and `ui/` (the map and panels).

### 4.9 Docker and Docker Compose

**What it is:** Docker packages a program with everything it needs into a "container". Docker Compose starts several containers together from one file.

**What it does here:** one `docker-compose.yml` starts the database (PostgreSQL + PostGIS + H3), Kafka, runs Flyway, and runs the ingestion and Spark jobs.

**Why it helped:** anyone can run the full project on their own laptop with one command, with the same versions, without installing Spark, Java or PostGIS by hand.

### 4.10 Kafka (planned)

**What it is:** a system that carries streams of events from producers to consumers and keeps them for a while.

**Status:** Kafka is already started by Docker Compose, but **not used yet** by the code. It is planned for later: replaying historical data as a stream, and picking up new crashes as they are published, using the **same** cleaning code as the batch jobs. Today, the batch path (files → Spark → database) is enough for use case 1.

### 4.11 Data contracts

**What they are:** documents in `contracts/` that describe exactly what each table contains, what each column means, and the rules both sides must follow (for example "Spark writes raw counts only").

**Why they helped:** the data team and the backend team work in parallel, in two different languages. The contract is the agreement between them. As long as both respect it, neither side breaks the other.

### 4.12 Tests

| What is tested | Tool | What it guarantees |
|----------------|------|--------------------|
| Python cleaning and jobs | **pytest** | Cleaning rules and counts are correct on small sample data |
| Java business rules | **JUnit** | BH correction, ranking, summaries are correct, including edge cases |
| Java + real database | **Testcontainers** | Starts a real PostGIS in Docker for each test run, so SQL queries are tested for real |
| Module boundaries | **ArchUnit** | Modules stay separate |
| Frontend logic | **Vitest** | Formatting, colors, hexagon shapes, API client |
| Full page in a browser | **Playwright** | The map loads and works end to end |

---

## 5. The main rules we followed (and why)

1. **Spark counts, Java decides.** Data jobs produce raw numbers. Weights, rankings and significance decisions live in the backend, so they can change without re-running jobs.
2. **Never invent data.** A crash without a valid location is counted as "unlocated", shown in the data-quality numbers, and never placed on the map.
3. **Count what we drop.** Every rejected row is recorded with a reason.
4. **All or nothing.** New data becomes visible only through `ops.publish()`, in one step. The website never sees a half-finished update.
5. **Always say where a number comes from.** Observed or calculated, which run, how old the data is.
6. **Keep the original.** Raw downloads are stored untouched and fingerprinted, so any result can be reproduced.
7. **Separate things that change for different reasons.** Data side vs backend; modules per use case; business rules vs database code.

---

## 6. Example: what happens when you click a cell

1. You choose "last 36 months" and "injury crashes" in the menus.
2. The map asks the backend for the Gi\* values. The backend reads them from PostgreSQL (or from its cache), applies the Benjamini-Hochberg correction, and sends back each cell with its z-score and hotspot flag.
3. The map colors every hexagon by z-score and outlines the hotspots.
4. You click a red hexagon in Manhattan.
5. The map asks for that cell's **summary** and its **crashes**.
6. The backend gathers: total crashes, how many were fatal, injury, no-injury; victims by type; top causes; top streets; crashes per hour and per weekday; the neighborhood name; and the cell's hotspot status.
7. The map zooms in, draws each crash as a colored dot, and opens the side panel with a sentence like "Cette cellule est un point chaud significatif…", the charts, and the data date.
8. At the bottom, the provenance bar shows which run produced these numbers and how old the data is.

---

## 7. Where we are and what comes next

**Done (use case 1):**
- Ingestion of crashes and neighborhoods with fingerprints and freshness tracking.
- Cleaning with counted rejections.
- Grid of about 25,000 hexagons linked to 262 neighborhoods.
- Monthly counts per cell, per street, unlocated counts, month completeness, crash points.
- Gi\* hotspots for 5 windows × 4 variables, and about 700 clusters.
- A tested backend API with caching and automatic documentation.
- An interactive French map with ranking, clusters, cell details and provenance.

**Next:**
- Use case 2: cyclist risk, using Citi Bike trips as a rough measure of how many cyclists pass in each zone.
- Use case 3: repeated 311 complaints per zone.
- Using Kafka for replay and incremental updates.
- A "zone profile" that shows when several signals (crashes, cyclist risk, complaints) point to the same place.

**Known limits:**
- Only crashes reported to the police are in the data.
- The city stopped updating the crash data from June to October 2026; months affected are marked as incomplete rather than hidden.
- A hotspot tells you **where to look**, not **why** or **what to do**.
