#!/usr/bin/env bash
# Runs render-deploy.sh against a local stub of Render's API (needs python3, curl and jq, as on GitHub's runners).
# The script decides whether a deploy stays or is rolled back, so each way a deploy can end is checked here.
set -euo pipefail

script="$(cd "$(dirname "$0")" && pwd)/render-deploy.sh"
stub=$(mktemp -d)

python3 - "$stub" <<'PY' &
import http.server, json, pathlib, sys, urllib.parse

root = pathlib.Path(sys.argv[1])
SERVICE = "/services/srv-test"

class Render(http.server.BaseHTTPRequestHandler):
    def authorized(self):
        if self.headers.get("Authorization") != "Bearer test-key":
            self.reply(401, {"message": "unauthorized"})
            return False
        return True

    def do_GET(self):
        if not self.authorized():
            return
        url = urllib.parse.urlparse(self.path)
        query = urllib.parse.parse_qs(url.query)
        if url.path == SERVICE + "/deploys" and query.get("status") == ["live"]:
            self.reply(200, json.loads((root / "live.json").read_text()))
        elif url.path == SERVICE + "/deploys":
            self.reply(200, json.loads((root / "recent.json").read_text()))
        elif url.path.startswith(SERVICE + "/deploys/"):
            deploy = url.path.rsplit("/", 1)[1]
            statuses = root / f"status-{deploy}"
            if not statuses.exists():
                return self.reply(404, {"message": "not found"})
            lines = statuses.read_text().split()
            if len(lines) > 1:  # each look moves on one status; the last one stays
                statuses.write_text("\n".join(lines[1:]))
            self.reply(200, {"id": deploy, "status": lines[0]})
        else:
            self.reply(404, {})

    def do_POST(self):
        if not self.authorized():
            return
        body = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        (root / "last-body").write_bytes(body)
        (root / "last-type").write_text(self.headers.get("Content-Type", ""))
        if self.path == SERVICE + "/deploys":
            if (root / "create.code").read_text() == "202":
                self.reply(202, None)
            else:
                self.reply(201, {"id": "dep-new", "status": "created"})
        elif self.path == SERVICE + "/rollback":
            self.reply(201, {"id": "dep-rb", "status": "created"})
        else:
            self.reply(404, {})

    def reply(self, code, body):
        data = b"" if body is None else json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass

server = http.server.HTTPServer(("127.0.0.1", 0), Render)
(root / "port").write_text(str(server.server_port))
server.serve_forever()
PY
server_pid=$!
trap 'kill "$server_pid" 2>/dev/null || true; rm -rf "$stub"' EXIT

for _ in $(seq 50); do
  [ -s "$stub/port" ] && break
  sleep 0.1
done
[ -s "$stub/port" ] || { echo "The stub Render API did not start" >&2; exit 1; }

port=$(cat "$stub/port")
export RENDER_API="http://127.0.0.1:$port" RENDER_API_KEY=test-key RENDER_SERVICE_ID=srv-test
export RENDER_POLL_SECONDS=0 RENDER_WAIT_SECONDS=5
image=ghcr.io/example/shunyalink-backend:c0ffee
failures=0

# expect <exit code> <expected stdout or -> <name> -- command...
expect() {
  local code=$1 out=$2 name=$3 actual status=0
  shift 4
  actual=$("$@" 2>/dev/null) || status=$?
  if [ "$status" -ne "$code" ] || { [ "$out" != - ] && [ "$actual" != "$out" ]; }; then
    echo "FAIL: $name (exit $status, output '$actual'; expected exit $code, output '$out')"
    failures=$((failures + 1))
  else
    echo "ok: $name"
  fi
}

# same <actual> <expected> <name>
same() {
  if [ "$1" = "$2" ]; then
    echo "ok: $3"
  else
    echo "FAIL: $3 (got '$1', expected '$2')"
    failures=$((failures + 1))
  fi
}

reset() {
  rm -f "$stub"/status-* "$stub/last-body" "$stub/last-type"
  echo '[{"deploy": {"id": "dep-old", "status": "live", "image": {"ref": "ghcr.io/example/shunyalink-backend:0ld", "sha": "sha256:1"}}, "cursor": "c"}]' > "$stub/live.json"
  echo "[]" > "$stub/recent.json"
  printf 201 > "$stub/create.code"
}

reset
expect 0 "dep-old ghcr.io/example/shunyalink-backend:0ld" "names the live deploy and its image" -- bash "$script" live
echo "[]" > "$stub/live.json"
expect 0 "" "prints nothing when nothing is live" -- bash "$script" live

reset
printf 'queued\nupdate_in_progress\nlive' > "$stub/status-dep-new"
expect 0 dep-new "a deploy that goes live succeeds" -- bash "$script" deploy "$image"
same "$(jq -r .imageUrl "$stub/last-body")" "$image" "asks for exactly that image"
same "$(cat "$stub/last-type")" application/json "sends JSON"

# Each ending fails at once and says why, instead of waiting out the time limit (60 s here)
for ending in update_failed build_failed pre_deploy_failed canceled deactivated; do
  reset
  printf 'update_in_progress\n%s' "$ending" > "$stub/status-dep-new"
  RENDER_WAIT_SECONDS=60 expect 1 - "a deploy that ends as $ending fails" -- bash "$script" deploy "$image"
  reset
  printf 'update_in_progress\n%s' "$ending" > "$stub/status-dep-new"
  # Captured first: with pipefail, piping the (failing) script into grep would fail even when grep matches
  message=$(RENDER_WAIT_SECONDS=60 bash "$script" deploy "$image" 2>&1 >/dev/null || true)
  if grep -q "ended as $ending" <<< "$message"; then
    echo "ok: ... and says it ended as $ending"
  else
    echo "FAIL: a deploy that ends as $ending doesn't say so"
    failures=$((failures + 1))
  fi
done

reset
printf 'update_in_progress' > "$stub/status-dep-new"
RENDER_WAIT_SECONDS=1 expect 1 - "a deploy that never finishes fails" -- bash "$script" deploy "$image"

reset
printf 202 > "$stub/create.code"
echo "[{\"deploy\": {\"id\": \"dep-other\", \"image\": {\"ref\": \"ghcr.io/example/shunyalink-backend:other\"}}}, {\"deploy\": {\"id\": \"dep-queued\", \"image\": {\"ref\": \"$image\"}}}]" > "$stub/recent.json"
printf 'queued\nlive' > "$stub/status-dep-queued"
expect 0 dep-queued "a deploy queued behind another is found by its image and waited for" -- bash "$script" deploy "$image"

reset
printf 202 > "$stub/create.code"
expect 1 - "a queued deploy that can't be found fails" -- bash "$script" deploy "$image"

reset
printf 'update_in_progress\nlive' > "$stub/status-dep-rb"
expect 0 dep-rb "a rollback that goes live succeeds" -- bash "$script" rollback dep-old
same "$(jq -r .deployId "$stub/last-body")" dep-old "rolls back to exactly that deploy"

reset
printf 'update_failed' > "$stub/status-dep-rb"
expect 1 - "a rollback that fails fails" -- bash "$script" rollback dep-old

reset
RENDER_API_KEY=wrong-key expect 1 - "a wrong API key fails" -- bash "$script" live
RENDER_API_KEY='' expect 1 - "a missing API key fails before calling Render" -- bash "$script" live
RENDER_SERVICE_ID='' expect 1 - "a missing service id fails before calling Render" -- bash "$script" live
expect 1 - "an unknown command fails" -- bash "$script" redeploy

if [ "$failures" -ne 0 ]; then
  echo "$failures check(s) failed" >&2
  exit 1
fi
echo "All render-deploy.sh checks passed"
