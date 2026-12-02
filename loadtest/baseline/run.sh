#!/usr/bin/env bash
# Reproducible redirect baseline on the local cluster (3 backend replicas behind nginx).
#
#   bash loadtest/baseline/run.sh [label]      # label defaults to the current commit
#
# Starts loadtest/baseline/compose.yml with throwaway secrets, seeds lt1..lt2000, then runs k6
# inside the cluster's network (no host port, so no host networking quirks):
#   warm: IDS=20, after an unrecorded 60 s warm-up, 3 runs of 60 s at 50 VUs
#   cold: IDS=2000, Redis flushed before each run, 3 runs of 60 s at 50 VUs
# Writes k6 summaries, a manifest and results.md to loadtest/results/baseline-<label>/, then tears
# the cluster down. Needs Docker with Compose v2, openssl and node.
set -euo pipefail
export MSYS_NO_PATHCONV=1 # Git Bash: leave container paths alone

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(cd "$here/../.." && pwd)
# A path native Windows tools (docker, git, node) understand; on Linux and macOS, the plain path
hostpath() { (cd "$1" && (pwd -W 2>/dev/null || pwd)); }
git() { command git -C "$(hostpath "$repo")" "$@"; }
label=${1:-$(git rev-parse --short HEAD)}
out="$repo/loadtest/results/baseline-$label"
mkdir -p "$out"

K6_IMAGE=grafana/k6:1.0.0
export COMPOSE_PROJECT_NAME=lgbaseline
export DB_USERNAME=lt DB_PASSWORD JWT_SECRET ENCRYPTION_SECRET LINK_PASSWORD_KEY SHORTCODE_SECRET
DB_PASSWORD=$(openssl rand -hex 12); JWT_SECRET=$(openssl rand -hex 32)
ENCRYPTION_SECRET=$(openssl rand -hex 16); LINK_PASSWORD_KEY=$(openssl rand -base64 32)
SHORTCODE_SECRET=$(openssl rand -hex 32)
compose_file="$(hostpath "$here")/compose.yml"
dc() { docker compose -f "$compose_file" "$@"; }
trap 'dc down -v --remove-orphans >/dev/null 2>&1 || true' EXIT

echo "Starting the cluster..."
dc up -d --build --quiet-pull >/dev/null
for _ in $(seq 1 180); do
  up=0
  for i in 1 2 3; do
    dc exec -T --index "$i" backend curl -fs localhost:8080/actuator/health 2>/dev/null | grep -q '"UP"' && up=$((up + 1))
  done
  [ "$up" -eq 3 ] && break
  sleep 5
done
[ "$up" -eq 3 ] || { echo "Only $up of 3 replicas became healthy"; exit 1; }
echo "3 of 3 replicas healthy."

dc exec -T postgres psql -q -U "$DB_USERNAME" -d urlshortener -c \
  "INSERT INTO urls (short_id, long_url, is_custom, created_at)
   SELECT 'lt' || g, 'https://example.com/lt/' || g, TRUE, now() FROM generate_series(1, 2000) g
   ON CONFLICT (short_id) DO NOTHING;"

k6() { # name ids duration
  docker run --rm --network "${COMPOSE_PROJECT_NAME}_default" \
    -v "$(hostpath "$repo/loadtest"):/scripts:ro" -v "$(hostpath "$out"):/out" \
    "$K6_IMAGE" run --quiet --summary-export "/out/$1.json" -e IDS="$2" -e DURATION="$3" /scripts/redirect-baseline.js \
    > "$out/$1.log" 2>&1 || echo "k6 $1 exited non-zero (see $1.log)"
}

k6 warmup 20 60s # the JIT needs about a minute; 15 s left run 1 at half speed
rm -f "$out/warmup.json" "$out/warmup.log"
for i in 1 2 3; do echo "warm run $i"; k6 "warm-$i" 20 60s; done
for i in 1 2 3; do
  echo "cold run $i"; dc exec -T redis redis-cli FLUSHALL >/dev/null; k6 "cold-$i" 2000 60s
done

{
  echo "commit: $(git rev-parse HEAD)"
  echo "backend tree differs from 576cfcc: $(git diff --quiet 576cfcc HEAD -- backend && echo no || echo YES)"
  echo "date (UTC): $(date -u +%Y-%m-%dT%H:%M:%SZ)"
  docker version --format 'docker server: {{.Server.Version}} ({{.Server.Os}}/{{.Server.Arch}})'
  docker info --format 'docker VM: {{.NCPU}} CPUs, {{.MemTotal}} bytes memory'
  echo "k6: $K6_IMAGE; postgres:16-alpine; redis:7-alpine; 3 backend replicas; no CPU or memory limits"
  echo "load: constant 50 VUs, no think time, 60 s per run, redirects not followed"
} > "$out/manifest.txt"

node - "$(hostpath "$out")" > "$out/results.md" <<'EOF'
const fs = require('fs'), path = require('path');
const dir = process.argv[2];
const rows = fs.readdirSync(dir).filter(f => /^(warm|cold)-\d\.json$/.test(f)).sort().map(f => {
  const m = JSON.parse(fs.readFileSync(path.join(dir, f))).metrics;
  const d = m.http_req_duration, ms = v => v.toFixed(1);
  return `| ${f.replace('.json', '')} | ${Math.round(m.http_reqs.rate)} | ${ms(d.med)} | ${ms(d['p(95)'])} | ${ms(d['p(99)'])} | ${ms(d.max)} | ${(100 * m.http_req_failed.value).toFixed(2)}% |`;
});
console.log('| Run | Requests/s | p50 ms | p95 ms | p99 ms | max ms | Failed |');
console.log('|---|---:|---:|---:|---:|---:|---:|');
console.log(rows.join('\n'));
EOF
cat "$out/results.md"
echo "Results in $out"
