#!/usr/bin/env bash
# Simple p50/p95 latency benchmark for CityPulse read endpoints.
# Usage: bench.sh <iterations>
N="${1:-50}"
BASE="http://localhost:8083"

bench() {
  local label="$1" url="$2"
  local times=()
  # warm-up (fill caches, JIT)
  curl -s -o /dev/null "$url"
  for ((i=0;i<N;i++)); do
    t=$(curl -s -o /dev/null -w "%{time_total}" "$url")
    times+=("$t")
  done
  printf '%s\n' "${times[@]}" | sort -n | awk -v label="$label" -v n="$N" '
    { a[NR]=$1 }
    END {
      p50=a[int(0.50*n)+ (0.50*n==int(0.50*n)?0:1)];
      p95=a[int(0.95*n)+ (0.95*n==int(0.95*n)?0:1)];
      if(p95==""){p95=a[n]}
      printf "%-42s p50=%7.1f ms  p95=%7.1f ms  (min=%.1f max=%.1f, n=%d)\n", label, p50*1000, p95*1000, a[1]*1000, a[n]*1000, n
    }'
}

echo "== CityPulse read-endpoint latency (n=$N each, warm) =="
bench "cell-months 128mo (busiest cell)"   "$BASE/api/v1/hotspots/cells/892a100d6bbffff/months?from=2016-01-01&to=2026-12-01"
bench "cell-months 36mo window"            "$BASE/api/v1/hotspots/cells/892a100d6bbffff/months?from=2023-12-01&to=2026-12-01"
bench "cell-months empty cell"             "$BASE/api/v1/hotspots/cells/892a100d6b7ffff/months?from=2016-01-01&to=2026-12-01"
bench "data-quality (all boroughs)"        "$BASE/api/v1/hotspots/data-quality"
bench "data-quality (BROOKLYN)"            "$BASE/api/v1/hotspots/data-quality?borough=BROOKLYN"
# Gi* / clusters — real data (gistar-v1, ~7.6k-cell families, 20 families).
bench "gistar last36m/n_fatal (top 100)"   "$BASE/api/v1/hotspots/gistar?window=last36m&variable=n_fatal"
bench "gistar last36m/n_cyclist (max fam)" "$BASE/api/v1/hotspots/gistar?window=last36m&variable=n_cyclist_hurt&limit=500"
bench "gistar ranking QUEENS/n_injury"     "$BASE/api/v1/hotspots/gistar?window=last36m&variable=n_injury&borough=QUEENS&limit=500"
# gistar/layer — the FULL family (no 500 cap), what the map choropleth loads.
bench "gistar/layer last36m/n_fatal (7.6k)"    "$BASE/api/v1/hotspots/gistar/layer?window=last36m&variable=n_fatal"
bench "gistar/layer last36m/n_cyclist (7.6k)"  "$BASE/api/v1/hotspots/gistar/layer?window=last36m&variable=n_cyclist_hurt"
bench "cell-gistar hotspot cell"           "$BASE/api/v1/hotspots/cells/892a100d367ffff/gistar?window=last36m&variable=n_fatal"
bench "clusters last36m (all variables)"   "$BASE/api/v1/hotspots/clusters?window=last36m"
bench "clusters last36m/n_fatal"           "$BASE/api/v1/hotspots/clusters?window=last36m&variable=n_fatal"
bench "windows (date ranges)"              "$BASE/api/v1/hotspots/windows"
bench "platform freshness"                 "$BASE/api/v1/platform/freshness"
