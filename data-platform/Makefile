.PHONY: install-spark install-ingestion lint-spark lint-ingestion test-spark test-ingestion lint test

# ── Spark ──────────────────────────────────────────────
install-spark:
	cd spark && uv sync --all-extras

lint-spark:
	cd spark && uv run ruff check src/ tests/

test-spark:
	cd spark && uv run pytest -v

# ── Ingestion ──────────────────────────────────────────
install-ingestion:
	cd ingestion && uv sync --all-extras

lint-ingestion:
	cd ingestion && uv run ruff check src/ tests/

test-ingestion:
	cd ingestion && uv run pytest -v

# ── Shortcuts ──────────────────────────────────────────
install: install-spark install-ingestion
lint: lint-spark lint-ingestion
test: test-spark test-ingestion
