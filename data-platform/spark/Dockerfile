FROM python:3.11.11-slim-bookworm AS runtime

# ── Java 17 JRE (JVM runtime required by PySpark 4; jobs stay in Python) ──
ARG TARGETARCH
RUN apt-get update \
    && apt-get install -y --no-install-recommends \
       openjdk-17-jre-headless curl \
    && rm -rf /var/lib/apt/lists/*

ENV JAVA_HOME=/usr/lib/jvm/java-17-openjdk-${TARGETARCH}

# ── Non-root user ──────────────────────────────────────
RUN groupadd --gid 1000 spark \
    && useradd --uid 1000 --gid spark --create-home spark

WORKDIR /app

# ── Install uv (lockfile revision 5 needs a recent uv) ─
COPY --from=ghcr.io/astral-sh/uv:0.13.8 /uv /usr/local/bin/uv
ENV UV_LINK_MODE=copy \
    UV_PYTHON_DOWNLOADS=never \
    UV_COMPILE_BYTECODE=1 \
    PATH="/app/.venv/bin:${PATH}"

# ── Python dependencies (cached layer) ─────────────────
COPY pyproject.toml uv.lock ./
RUN --mount=type=cache,target=/root/.cache/uv \
    uv sync --frozen --no-install-project

# ── Download Sedona + GeoTools + PostgreSQL JDBC jars at build time ──
ENV SEDONA_JAR=sedona-spark-shaded-4.0_2.13-1.9.1.jar
ENV GEOTOOLS_JAR=geotools-wrapper-1.9.1-33.5.jar
ENV JARS_DIR=/app/jars

ENV PG_JDBC_JAR=postgresql-42.7.4.jar

RUN mkdir -p ${JARS_DIR} \
    && curl -fSL -o ${JARS_DIR}/${SEDONA_JAR} \
       "https://repo1.maven.org/maven2/org/apache/sedona/sedona-spark-shaded-4.0_2.13/1.9.1/${SEDONA_JAR}" \
    && curl -fSL -o ${JARS_DIR}/${GEOTOOLS_JAR} \
       "https://repo1.maven.org/maven2/org/datasyslab/geotools-wrapper/1.9.1-33.5/${GEOTOOLS_JAR}" \
    && curl -fSL -o ${JARS_DIR}/${PG_JDBC_JAR} \
       "https://repo1.maven.org/maven2/org/postgresql/postgresql/42.7.4/${PG_JDBC_JAR}"

# ── Application code (non-editable install into the venv) ──
COPY src/ src/
RUN --mount=type=cache,target=/root/.cache/uv \
    uv sync --frozen --no-editable

# ── Runtime ────────────────────────────────────────────
# Files stay root-owned and read-only for the job user; it writes only to /lake and /tmp.
USER spark
ENV PYTHONUNBUFFERED=1

ENTRYPOINT ["python", "-m"]
CMD ["citypulse_spark.jobs.smoke"]

# ── Dev/test image: adds the `dev` extra (pytest, ruff, …) and the tests ──
FROM runtime AS dev
USER root
RUN --mount=type=cache,target=/root/.cache/uv \
    uv sync --frozen --no-editable --extra dev
COPY tests/ tests/
USER spark
