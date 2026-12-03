FROM python:3.11.11-slim-bookworm AS runtime

# ── Non-root user (uid 1000 matches the usual host owner of data-platform/lake) ──
RUN groupadd --gid 1000 ingest \
    && useradd --uid 1000 --gid ingest --create-home ingest

WORKDIR /app

COPY --from=ghcr.io/astral-sh/uv:0.13.8 /uv /usr/local/bin/uv
ENV UV_LINK_MODE=copy \
    UV_PYTHON_DOWNLOADS=never \
    UV_COMPILE_BYTECODE=1 \
    PATH="/app/.venv/bin:${PATH}"

# ── Python dependencies (cached layer) ─────────────────
COPY pyproject.toml uv.lock ./
RUN --mount=type=cache,target=/root/.cache/uv \
    uv sync --frozen --no-install-project

# ── Application code (non-editable: ingest.py resolves Path(__file__).parents[4]) ──
COPY src/ src/
RUN --mount=type=cache,target=/root/.cache/uv \
    uv sync --frozen --no-editable

USER ingest
ENV PYTHONUNBUFFERED=1

ENTRYPOINT ["python", "-m"]
CMD ["citypulse_ingestion.ingest", "--help"]

# ── Dev/test image: adds the `dev` extra (pytest, ruff) and the tests ──
FROM runtime AS dev
USER root
RUN --mount=type=cache,target=/root/.cache/uv \
    uv sync --frozen --no-editable --extra dev
COPY tests/ tests/
USER ingest
