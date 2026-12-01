"""Download NYC Motor Vehicle Collisions via SODA API pagination.

Fallback for when the bulk CSV export endpoint drops the connection.
Uses $limit/$offset to page through the JSON API and writes a single CSV.

Usage:
    python -m citypulse_ingestion.download_collisions [--out-dir DIR]
"""

import argparse
import csv
import hashlib
import json
import sys
import time
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

DATASET_ID = "h9gi-nx95"
BASE_URL = f"https://data.cityofnewyork.us/resource/{DATASET_ID}.json"
PAGE_SIZE = 50_000
MAX_RETRIES = 5
RETRY_DELAY = 10


def fetch_page(offset: int, limit: int = PAGE_SIZE) -> list[dict]:
    url = f"{BASE_URL}?$limit={limit}&$offset={offset}&$order=:id"
    for attempt in range(1, MAX_RETRIES + 1):
        try:
            with urllib.request.urlopen(url, timeout=120) as resp:
                return json.loads(resp.read())
        except Exception as e:
            if attempt == MAX_RETRIES:
                raise
            print(f"  Retry {attempt}/{MAX_RETRIES} after error: {e}", file=sys.stderr)
            time.sleep(RETRY_DELAY * attempt)
    return []


def download(out_dir: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    csv_path = out_dir / "crashes.csv"

    print(f"Downloading {DATASET_ID} via SODA API pagination (page size {PAGE_SIZE:,})...")
    offset = 0
    total_rows = 0
    writer = None
    fieldnames = None

    with open(csv_path, "w", newline="") as f:
        while True:
            rows = fetch_page(offset)
            if not rows:
                break

            if writer is None:
                fieldnames = list(rows[0].keys())
                writer = csv.DictWriter(f, fieldnames=fieldnames, extrasaction="ignore")
                writer.writeheader()

            writer.writerows(rows)
            total_rows += len(rows)
            offset += PAGE_SIZE
            print(f"  {total_rows:>10,} rows downloaded...", file=sys.stderr)

            if len(rows) < PAGE_SIZE:
                break

    print(f"Done: {total_rows:,} rows written to {csv_path}")

    sha = hashlib.sha256()
    with open(csv_path, "rb") as f:
        while chunk := f.read(1 << 20):
            sha.update(chunk)

    manifest = {
        "source": f"https://data.cityofnewyork.us/resource/{DATASET_ID}.json (paginated)",
        "dataset_id": DATASET_ID,
        "sha256": sha.hexdigest(),
        "retrieved_at": datetime.now(timezone.utc).isoformat(),
        "file_bytes": csv_path.stat().st_size,
        "row_count": total_rows,
    }
    manifest_path = out_dir / "manifest.json"
    manifest_path.write_text(json.dumps(manifest, indent=2))
    print(f"Manifest: {manifest_path}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    today = datetime.now(timezone.utc).strftime("%Y-%m-%d")
    parser.add_argument(
        "--out-dir",
        type=Path,
        default=Path(f"../lake/raw/collisions/{today}"),
    )
    args = parser.parse_args()
    download(args.out_dir)
