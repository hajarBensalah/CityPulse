"""Ingest datasets into the CityPulse data lake and register in ops.source_snapshot.

Usage:
    python -m citypulse_ingestion.ingest collisions [--method csv|soda]
    python -m citypulse_ingestion.ingest nta
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import os
import shutil
import sys
import tempfile
import time
import urllib.request
from datetime import UTC, date, datetime
from pathlib import Path
from uuid import uuid4

import psycopg2
from dotenv import load_dotenv

PROJECT_ROOT = Path(__file__).resolve().parents[4]
load_dotenv(PROJECT_ROOT / ".env")
load_dotenv()

LAKE_ROOT = Path(os.environ.get("CITYPULSE_LAKE_ROOT", "../lake"))

COLLISIONS_DATASET_ID = "h9gi-nx95"

COLLISIONS_CSV_URL = (
    f"https://data.cityofnewyork.us/api/v3/views/{COLLISIONS_DATASET_ID}"
    "/export.csv?accessType=DOWNLOAD"
)

COLLISIONS_SODA_URL = f"https://data.cityofnewyork.us/resource/{COLLISIONS_DATASET_ID}.json"

NTA_DATASET_ID = "9nt8-h7nd"
NTA_GEOJSON_URL = (
    f"https://data.cityofnewyork.us/api/geospatial/{NTA_DATASET_ID}"
    "?method=export&format=GeoJSON"  # `type=` now returns HTTP 400
)

SODA_PAGE_SIZE = 50_000
MAX_RETRIES = 5
RETRY_DELAY = 10


def _get_db_conn():
    return psycopg2.connect(
        host=os.environ.get("PGHOST", "localhost"),
        port=int(os.environ.get("PGPORT", "5433")),
        dbname=os.environ.get("PGDATABASE", "citypulse"),
        user=os.environ.get("PGUSER", "citypulse_writer"),
        password=os.environ["PGPASSWORD"],
    )


def _sha256_file(path: Path) -> str:
    sha = hashlib.sha256()
    with open(path, "rb") as f:
        while chunk := f.read(1 << 20):
            sha.update(chunk)
    return sha.hexdigest()


def _count_csv_rows(path: Path) -> int:
    with open(path, newline="") as f:
        reader = csv.reader(f)
        next(reader)  # skip header
        return sum(1 for _ in reader)


def _count_geojson_features(path: Path) -> int:
    with open(path) as f:
        data = json.load(f)
    return len(data.get("features", []))


def _max_crash_date_csv(path: Path) -> date | None:
    max_dt: date | None = None
    with open(path, newline="") as f:
        reader = csv.DictReader(f)
        for row in reader:
            raw = row.get("CRASH DATE") or row.get("crash_date")
            if not raw:
                continue
            raw = raw.strip()[:10]  # SODA sends 2021-09-11T00:00:00.000
            try:
                dt = datetime.strptime(raw, "%m/%d/%Y").date()
            except ValueError:
                try:
                    dt = datetime.strptime(raw, "%Y-%m-%d").date()
                except ValueError:
                    continue
            if max_dt is None or dt > max_dt:
                max_dt = dt
    return max_dt


def _register_snapshot(
    source: str,
    checksum: str,
    source_uri: str,
    fmt: str,
    row_count: int,
    data_as_of: date | None,
) -> tuple[str, bool]:
    """Insert into ops.source_snapshot; idempotent on (source, checksum).

    Returns (snapshot_id, created). An unchanged file returns the existing id.
    """
    conn = _get_db_conn()
    try:
        with conn.cursor() as cur:
            # ON CONFLICT closes the race a SELECT-then-INSERT would leave open.
            cur.execute(
                """INSERT INTO ops.source_snapshot
                   (snapshot_id, source, source_uri, format,
                    checksum, retrieved_at, data_as_of, row_count)
                   VALUES (%s, %s, %s, %s, %s, %s, %s, %s)
                   ON CONFLICT (source, checksum) DO NOTHING
                   RETURNING snapshot_id""",
                (str(uuid4()), source, source_uri, fmt, checksum,
                 datetime.now(UTC), data_as_of, row_count),
            )
            row = cur.fetchone()
            created = row is not None
            if not created:
                cur.execute(
                    "SELECT snapshot_id FROM ops.source_snapshot"
                    " WHERE source = %s AND checksum = %s",
                    (source, checksum),
                )
                row = cur.fetchone()
        conn.commit()
        return str(row[0]), created
    finally:
        conn.close()


def _report_snapshot(snapshot_id: str, created: bool, out_dir: Path, clean_cmd: bool) -> None:
    state = "Registered" if created else "Unchanged: (source, checksum) already registered as"
    print(f"{state} snapshot_id={snapshot_id}", file=sys.stderr)
    if clean_cmd:
        rel = out_dir.relative_to(LAKE_ROOT)
        print(f"Next: make clean SNAPSHOT_ID={snapshot_id} RAW_PATH={rel}", file=sys.stderr)


def _download_url(url: str, dest: Path, label: str) -> None:
    print(f"Downloading {label} ...", file=sys.stderr)
    for attempt in range(1, MAX_RETRIES + 1):
        try:
            with urllib.request.urlopen(url, timeout=600) as resp:
                with open(dest, "wb") as f:
                    shutil.copyfileobj(resp, f)
            return
        except Exception as e:
            if attempt == MAX_RETRIES:
                raise
            print(f"  Retry {attempt}/{MAX_RETRIES}: {e}", file=sys.stderr)
            time.sleep(RETRY_DELAY * attempt)


def _download_soda_paginated(dest: Path) -> int:
    """Download collisions via SODA JSON API, write as CSV. Returns row count."""
    print(f"Downloading {COLLISIONS_DATASET_ID} via SODA pagination ...", file=sys.stderr)
    offset = 0
    total_rows = 0
    writer = None

    with open(dest, "w", newline="") as f:
        while True:
            url = (
                f"{COLLISIONS_SODA_URL}?$limit={SODA_PAGE_SIZE}"
                f"&$offset={offset}&$order=:id"
            )
            for attempt in range(1, MAX_RETRIES + 1):
                try:
                    with urllib.request.urlopen(url, timeout=120) as resp:
                        rows = json.loads(resp.read())
                    break
                except Exception as e:
                    if attempt == MAX_RETRIES:
                        raise
                    print(f"  Retry {attempt}/{MAX_RETRIES}: {e}", file=sys.stderr)
                    time.sleep(RETRY_DELAY * attempt)

            if not rows:
                break

            if writer is None:
                # SODA omits null fields per row, so take the union over the first page.
                # shortcut: a column null on all of page 1 is dropped; fetch the dataset
                # schema (/api/views/<id>.json) if that ever bites.
                fieldnames = list(dict.fromkeys(k for r in rows for k in r))
                writer = csv.DictWriter(f, fieldnames=fieldnames, extrasaction="ignore")
                writer.writeheader()

            writer.writerows(rows)
            total_rows += len(rows)
            offset += SODA_PAGE_SIZE
            print(f"  {total_rows:>10,} rows ...", file=sys.stderr)

            if len(rows) < SODA_PAGE_SIZE:
                break

    return total_rows


def ingest_collisions(method: str) -> None:
    today = datetime.now(UTC).strftime("%Y-%m-%d")
    out_dir = LAKE_ROOT / "raw" / "collisions" / today
    out_dir.mkdir(parents=True, exist_ok=True)
    final_path = out_dir / "crashes.csv"

    tmp_fd, tmp_path_str = tempfile.mkstemp(
        suffix=".csv", dir=out_dir, prefix=".crashes_"
    )
    os.close(tmp_fd)
    tmp_path = Path(tmp_path_str)

    try:
        if method == "csv":
            _download_url(COLLISIONS_CSV_URL, tmp_path, "collisions CSV bulk export")
            source_uri = COLLISIONS_CSV_URL
            fmt = "csv"
        else:
            _download_soda_paginated(tmp_path)
            source_uri = f"{COLLISIONS_SODA_URL} (paginated)"
            fmt = "soda-json"

        checksum = _sha256_file(tmp_path)
        row_count = _count_csv_rows(tmp_path)
        data_as_of = _max_crash_date_csv(tmp_path)

        # Atomic rename
        tmp_path.rename(final_path)
    except BaseException:
        tmp_path.unlink(missing_ok=True)
        raise

    print(f"File: {final_path} ({row_count:,} rows, sha256={checksum[:16]}...)", file=sys.stderr)

    manifest = {
        "source": source_uri,
        "dataset_id": COLLISIONS_DATASET_ID,
        "sha256": checksum,
        "retrieved_at": datetime.now(UTC).isoformat(),
        "row_count": row_count,
        "data_as_of": str(data_as_of) if data_as_of else None,
    }
    (out_dir / "manifest.json").write_text(json.dumps(manifest, indent=2))

    snapshot_id, created = _register_snapshot(
        source=f"nyc-collisions-{COLLISIONS_DATASET_ID}",
        checksum=checksum,
        source_uri=source_uri,
        fmt=fmt,
        row_count=row_count,
        data_as_of=data_as_of,
    )
    _report_snapshot(snapshot_id, created, out_dir, clean_cmd=True)


def ingest_nta() -> None:
    today = datetime.now(UTC).strftime("%Y-%m-%d")
    out_dir = LAKE_ROOT / "raw" / "nta" / today
    out_dir.mkdir(parents=True, exist_ok=True)
    final_path = out_dir / "nta.geojson"

    tmp_fd, tmp_path_str = tempfile.mkstemp(
        suffix=".geojson", dir=out_dir, prefix=".nta_"
    )
    os.close(tmp_fd)
    tmp_path = Path(tmp_path_str)

    try:
        _download_url(NTA_GEOJSON_URL, tmp_path, "NTA boundaries GeoJSON")
        checksum = _sha256_file(tmp_path)
        row_count = _count_geojson_features(tmp_path)
        tmp_path.rename(final_path)
    except BaseException:
        tmp_path.unlink(missing_ok=True)
        raise

    print(f"File: {final_path} ({row_count} features, sha256={checksum[:16]}...)", file=sys.stderr)

    manifest = {
        "source": NTA_GEOJSON_URL,
        "dataset_id": NTA_DATASET_ID,
        "sha256": checksum,
        "retrieved_at": datetime.now(UTC).isoformat(),
        "row_count": row_count,
    }
    (out_dir / "manifest.json").write_text(json.dumps(manifest, indent=2))

    snapshot_id, created = _register_snapshot(
        source=f"nyc-nta-{NTA_DATASET_ID}",
        checksum=checksum,
        source_uri=NTA_GEOJSON_URL,
        fmt="geojson",
        row_count=row_count,
        data_as_of=None,
    )
    _report_snapshot(snapshot_id, created, out_dir, clean_cmd=False)


def main() -> None:
    parser = argparse.ArgumentParser(
        prog="citypulse_ingestion.ingest",
        description="Ingest datasets into the CityPulse data lake.",
    )
    sub = parser.add_subparsers(dest="command", required=True)

    col_parser = sub.add_parser("collisions", help="Download NYC collision crashes")
    col_parser.add_argument(
        "--method",
        choices=["csv", "soda"],
        default="csv",
        help="Download method: csv (bulk, default) or soda (paginated fallback)",
    )

    sub.add_parser("nta", help="Download NTA boundary GeoJSON")

    args = parser.parse_args()

    if args.command == "collisions":
        ingest_collisions(args.method)
    elif args.command == "nta":
        ingest_nta()


if __name__ == "__main__":
    main()
