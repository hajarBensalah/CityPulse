# Every workload runs in a container; the host only needs Docker + Compose.
# Compose file and .env live at the repo root.
COMPOSE := docker compose -f ../docker-compose.yml
RUN_SPARK      := $(COMPOSE) run --rm --build spark
RUN_INGEST     := $(COMPOSE) run --rm --build ingestion

.PHONY: build up down logs ps migrate db-roles smoke notebook install
.PHONY: install-spark install-ingestion lint-spark lint-ingestion test-spark test-ingestion lint test
.PHONY: ingest-collisions ingest-collisions-soda ingest-nta clean test-db test-sedona db-smoke reference-geo collisions gistar

# ── Infrastructure ─────────────────────────────────────
build:
	$(COMPOSE) --profile jobs --profile dev build

up:
	$(COMPOSE) up -d --wait postgis kafka

down:
	$(COMPOSE) down

logs:
	$(COMPOSE) logs -f --tail=200

ps:
	$(COMPOSE) ps -a

migrate:
	$(COMPOSE) run --rm migrate

# Login users from ../.env (PGUSER → citypulse_writer, DB_USERNAME → citypulse_reader).
# Idempotent; run after `make migrate`, which creates the group roles.
db-roles:
	@set -a; . ../.env; set +a; \
	$(COMPOSE) exec -T postgis psql -q -U "$$POSTGRES_USER" -d "$$POSTGRES_DB" \
		-v writer="$$PGUSER" -v writer_pw="$$PGPASSWORD" \
		-v reader="$$DB_USERNAME" -v reader_pw="$$DB_PASSWORD" < ../infra/postgres/login_roles.sql

# ── Spark ──────────────────────────────────────────────
install-spark:
	$(COMPOSE) build spark spark-dev

lint-spark:
	$(COMPOSE) run --rm --build --entrypoint ruff spark-dev check --no-cache src/ tests/

test-spark:
	$(COMPOSE) run --rm --build --entrypoint pytest spark-dev -p no:cacheprovider -v -m "not db and not sedona"

test-sedona:
	$(COMPOSE) run --rm --build --entrypoint pytest spark-dev -p no:cacheprovider -v -m sedona

test-db:
	$(COMPOSE) run --rm --build --entrypoint pytest spark-dev -p no:cacheprovider -v -m db

# Sedona + H3 smoke on 10 hard-coded points (no DB writes, no lake writes).
smoke:
	$(RUN_SPARK) citypulse_spark.jobs.smoke

# JupyterLab in spark-dev on http://127.0.0.1:8888; notebooks mounted at /notebooks so ../lake = /lake.
notebook:
	$(COMPOSE) run --rm --build -p 127.0.0.1:8888:8888 -v $(CURDIR)/notebooks:/notebooks:z \
		-w /notebooks --entrypoint jupyter spark-dev lab --ip=0.0.0.0 --port=8888 --no-browser

# ── Ingestion ──────────────────────────────────────────
install-ingestion:
	$(COMPOSE) build ingestion ingestion-dev

lint-ingestion:
	$(COMPOSE) run --rm --build --entrypoint ruff ingestion-dev check --no-cache src/ tests/

test-ingestion:
	$(COMPOSE) run --rm --build --entrypoint pytest ingestion-dev -p no:cacheprovider -v

# ── Ingest commands ───────────────────────────────────
ingest-collisions:
	$(RUN_INGEST) citypulse_ingestion.ingest collisions --method csv

ingest-collisions-soda:
	$(RUN_INGEST) citypulse_ingestion.ingest collisions --method soda

ingest-nta:
	$(RUN_INGEST) citypulse_ingestion.ingest nta

# ── Clean command ─────────────────────────────────────
# RAW_PATH: /lake/... (container) or lake-relative, e.g. raw/collisions/2026-12-01.
# `make ingest-collisions` prints the exact command.
clean:
	$(if $(and $(SNAPSHOT_ID),$(RAW_PATH)),,$(error usage: make clean SNAPSHOT_ID=<uuid> RAW_PATH=raw/collisions/<date>))
	$(RUN_SPARK) citypulse_spark.jobs.clean_collisions \
		--snapshot-id $(SNAPSHOT_ID) --raw-path $(RAW_PATH)

# ── Reference geo ─────────────────────────────────────
# NTA snapshot → staging.nta + staging.h3_cell → ops.publish. SNAPSHOT_ID from `make ingest-nta`.
reference-geo:
	$(if $(SNAPSHOT_ID),,$(error usage: make reference-geo SNAPSHOT_ID=<uuid>))
	$(RUN_SPARK) citypulse_spark.jobs.reference_geo --snapshot-id $(SNAPSHOT_ID)

# ── DB smoke ──────────────────────────────────────────
# Clean snapshot → hotspots facts (needs `make clean` + `make reference-geo` first).
collisions:
	$(if $(SNAPSHOT_ID),,$(error usage: make collisions SNAPSHOT_ID=<uuid>))
	$(RUN_SPARK) citypulse_spark.jobs.collisions --snapshot-id $(SNAPSHOT_ID)

# Published cell_month_fact → hotspots.cell_gistar + hotspots.cluster (needs `make collisions`).
gistar:
	$(RUN_SPARK) citypulse_spark.jobs.gistar

db-smoke:
	$(RUN_SPARK) citypulse_spark.jobs.db_smoke

# ── Shortcuts ──────────────────────────────────────────
install: install-spark install-ingestion
lint: lint-spark lint-ingestion
test: test-spark test-ingestion
