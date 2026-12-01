FROM python:3.11.11-slim-bookworm AS base

# ── Java 17 JRE (required by Spark 4) ─────────────────
RUN apt-get update \
    && apt-get install -y --no-install-recommends \
       openjdk-17-jre-headless curl \
    && rm -rf /var/lib/apt/lists/*

ENV JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64

# ── Non-root user ──────────────────────────────────────
RUN groupadd --gid 1000 spark \
    && useradd --uid 1000 --gid spark --create-home spark

WORKDIR /app

# ── Install uv ─────────────────────────────────────────
COPY --from=ghcr.io/astral-sh/uv:0.5.11 /uv /usr/local/bin/uv

# ── Python dependencies (cached layer) ─────────────────
COPY pyproject.toml uv.lock ./
RUN uv sync --frozen --no-dev --no-install-project

# ── Download Sedona + GeoTools jars at build time ──────
ENV SEDONA_JAR=sedona-spark-shaded-4.0_2.13-1.9.1.jar
ENV GEOTOOLS_JAR=geotools-wrapper-1.9.1-33.5.jar
ENV JARS_DIR=/app/jars

RUN mkdir -p ${JARS_DIR} \
    && curl -fSL -o ${JARS_DIR}/${SEDONA_JAR} \
       "https://repo1.maven.org/maven2/org/apache/sedona/sedona-spark-shaded-4.0_2.13/1.9.1/${SEDONA_JAR}" \
    && curl -fSL -o ${JARS_DIR}/${GEOTOOLS_JAR} \
       "https://repo1.maven.org/maven2/org/datasyslab/geotools-wrapper/1.9.1-33.5/${GEOTOOLS_JAR}"

# ── Application code ──────────────────────────────────
COPY src/ src/
COPY tests/ tests/

RUN uv sync --frozen --no-dev \
    && chown -R spark:spark /app

# ── Runtime ────────────────────────────────────────────
USER spark
ENV PYTHONUNBUFFERED=1

ENTRYPOINT ["uv", "run", "python", "-m"]
CMD ["citypulse_spark.jobs.smoke"]
