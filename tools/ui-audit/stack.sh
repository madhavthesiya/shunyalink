#!/usr/bin/env bash
# Local stack for the UI audit (plan U0 and U9): PostgreSQL, Redis and one backend in Docker, a
# seeded demo account, and a production build of the frontend on http://127.0.0.1:3100.
#
#   bash tools/ui-audit/stack.sh up      # start, seed and serve (prints the IDs capture.mjs needs)
#   bash tools/ui-audit/stack.sh down    # stop everything
#
# Throwaway secrets; no third-party API is called (AI, Safe Browsing and scraper are unset).
set -euo pipefail
export MSYS_NO_PATHCONV=1
here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(cd "$here/../.." && pwd)
hostpath() { (cd "$1" && (pwd -W 2>/dev/null || pwd)); }
API=http://127.0.0.1:18080
WEB=http://127.0.0.1:3100
NET=ui-audit

down() {
  docker rm -f ui-backend ui-postgres ui-redis >/dev/null 2>&1 || true
  docker network rm "$NET" >/dev/null 2>&1 || true
  [ -f "$here/.next-start.pid" ] && kill "$(cat "$here/.next-start.pid")" 2>/dev/null || true
  rm -f "$here/.next-start.pid"
  # npx starts next as a child process, so killing the recorded PID can leave the server running:
  # stop whatever still listens on port 3100
  if command -v powershell.exe >/dev/null 2>&1; then
    powershell.exe -NoProfile -Command "Get-NetTCPConnection -LocalPort 3100 -State Listen -ErrorAction SilentlyContinue | ForEach-Object { Stop-Process -Id \$_.OwningProcess -Force }" >/dev/null 2>&1 || true
  elif command -v fuser >/dev/null 2>&1; then
    fuser -k 3100/tcp >/dev/null 2>&1 || true
  fi
}

up() {
  down
  docker network create "$NET" >/dev/null
  docker run -d --name ui-postgres --network "$NET" -e POSTGRES_DB=urlshortener -e POSTGRES_USER=ui \
    -e POSTGRES_PASSWORD=ui postgres:16-alpine >/dev/null
  docker run -d --name ui-redis --network "$NET" redis:7-alpine >/dev/null
  docker build -q -t shunyalink-backend:ui-audit -f "$(hostpath "$repo/backend")/Dockerfile.backend" "$(hostpath "$repo/backend")" >/dev/null
  docker run -d --name ui-backend --network "$NET" -p 18080:8080 \
    -e DB_USERNAME=ui -e DB_PASSWORD=ui -e SPRING_DATASOURCE_URL=jdbc:postgresql://ui-postgres:5432/urlshortener \
    -e SPRING_DATA_REDIS_HOST=ui-redis -e SPRING_DATA_REDIS_PORT=6379 \
    -e JWT_SECRET="$(openssl rand -hex 32)" -e ENCRYPTION_SECRET="$(openssl rand -hex 16)" \
    -e LINK_PASSWORD_KEY="$(openssl rand -base64 32)" -e SHORTCODE_SECRET="$(openssl rand -hex 32)" \
    -e MAIL_PASSWORD=unused \
    -e CLOUDINARY_URL=cloudinary://000000000000000:unused@unused \
    -e GEMINI_API_KEY= -e GROQ_API_KEY= -e SAFE_BROWSING_API_KEY= -e SCRAPER_URL=http://scraper.invalid:3001 \
    -e APP_BASE_URL="$API" -e ALLOWED_ORIGIN="$WEB" -e FRONTEND_URL="$WEB" \
    shunyalink-backend:ui-audit >/dev/null
  echo "Waiting for the backend..."
  for _ in $(seq 1 120); do curl -fs "$API/actuator/health" 2>/dev/null | grep -q '"UP"' && break; sleep 3; done

  sql() { docker exec ui-postgres psql -q -t -A -U ui -d urlshortener -c "$1"; }
  json() { node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{const j=JSON.parse(s);console.log(process.argv[1].split(".").reduce((o,k)=>o?.[k],j)??"")})' "$1"; }
  post() { curl -fs -X "${3:-POST}" "$API$1" -H 'Content-Type: application/json' ${TOKEN:+-H "Authorization: Bearer $TOKEN"} -d "$2"; }

  post /api/v1/auth/register '{"email":"demo@example.com","password":"Demo-pass-123","name":"Demo User"}' >/dev/null
  sql "UPDATE users SET email_verified = TRUE WHERE email = 'demo@example.com';"
  TOKEN=$(post /api/v1/auth/login '{"email":"demo@example.com","password":"Demo-pass-123"}' | json token)
  post /api/v1/profile/settings '{"username":"demo","name":"Demo User","bioText":"Building things on the web. Links I use every day."}' >/dev/null
  link() { post /api/v1/url/shorten "$1" | json shortId; }
  l1=$(link '{"longUrl":"https://github.com/","title":"My GitHub","tags":["dev"],"useAutoTitle":false}')
  l2=$(link '{"longUrl":"https://developer.mozilla.org/","title":"MDN reference","tags":["docs","dev"],"useAutoTitle":false}')
  l3=$(link '{"longUrl":"https://example.com/portfolio","title":"Portfolio","useAutoTitle":false}')
  l4=$(link '{"longUrl":"https://example.com/private-notes","title":"Private notes","password":"secret-123","useAutoTitle":false}')
  l5=$(link '{"longUrl":"https://example.com/old-campaign","title":"Old campaign","useAutoTitle":false}')
  for id in "$l1" "$l2" "$l3"; do post "/api/v1/url/$id/bio-visibility" '{"showOnBio":true}' PUT >/dev/null || true; done
  sql "UPDATE urls SET show_on_bio = TRUE WHERE short_id IN ('$l1','$l2','$l3');"
  sql "UPDATE urls SET status = 'FLAGGED' WHERE short_id = '$l5';"
  # A few clicks so the stats pages are not empty
  for _ in 1 2 3; do curl -s "$API/$l1" >/dev/null; curl -s "$API/$l2" >/dev/null; done

  echo "Building the frontend..."
  (cd "$repo/frontend" && NEXT_PUBLIC_API_URL="$API" NEXT_TELEMETRY_DISABLED=1 npm run -s build >/dev/null)
  (cd "$repo/frontend" && nohup npx next start -H 127.0.0.1 -p 3100 >/dev/null 2>&1 & echo $! > "$here/.next-start.pid")
  for _ in $(seq 1 60); do curl -fs "$WEB/" >/dev/null && break; sleep 1; done
  cat > "$here/.stack.json" <<EOF
{"web":"$WEB","api":"$API","email":"demo@example.com","password":"Demo-pass-123","username":"demo",
 "link":"$l1","passwordLink":"$l4","blockedLink":"$l5"}
EOF
  echo "Ready: $WEB  (ids in tools/ui-audit/.stack.json)"
  cat "$here/.stack.json"
}

case "${1:-up}" in up) up ;; down) down ;; *) echo "usage: stack.sh up|down"; exit 2 ;; esac
