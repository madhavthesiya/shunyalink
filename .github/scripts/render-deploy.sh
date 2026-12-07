#!/usr/bin/env bash
# The backend's deploys on Render, through Render's REST API (ADR 0045). Tested by test-render-deploy.sh.
#
#   render-deploy.sh live                -> prints "<deploy-id> <image-ref>" of the live deploy; nothing if there is none
#   render-deploy.sh deploy <image-url>  -> deploys that image and waits; prints the deploy id
#   render-deploy.sh rollback <deploy>   -> rolls back to that earlier deploy and waits; prints the new deploy id
#
# deploy and rollback exit 0 once Render reports the deploy "live" (its health check passed), and 1 if it failed,
# was cancelled, or didn't finish within RENDER_WAIT_SECONDS. "Live" isn't the last word: the smoke test then
# checks that the public address serves the expected commit.
#
# Needs RENDER_API_KEY and RENDER_SERVICE_ID. RENDER_API (default https://api.render.com/v1) is for the tests.
# Responses are read as JSON with jq, never matched as text.
set -euo pipefail

api=${RENDER_API:-https://api.render.com/v1}
wait_seconds=${RENDER_WAIT_SECONDS:-900}
poll_seconds=${RENDER_POLL_SECONDS:-10}
# Render can take more than 30 s to answer a deploy request (the first run on 7 Dec got no answer in 30 s)
create_timeout=${RENDER_CREATE_TIMEOUT:-120}
# How long to look for a deploy Render accepted without saying which one it is
find_seconds=${RENDER_FIND_SECONDS:-60}
last_code=$(mktemp)
trap 'rm -f "$last_code"' EXIT

fail() {
  echo "::error::$*" >&2
  exit 1
}

command -v jq >/dev/null || fail "render-deploy.sh needs jq"
[ -n "${RENDER_API_KEY:-}" ] || fail "RENDER_API_KEY is not set (a repository secret)"
[ -n "${RENDER_SERVICE_ID:-}" ] || fail "RENDER_SERVICE_ID is not set (a repository variable)"
service="$api/services/$RENDER_SERVICE_ID"

# call <method> <url> [json-body]: prints the body; fails on anything but 2xx. The key goes in a header file, so it
# never appears in a process listing. The status (000: no answer) is kept in $last_code, since this runs in a subshell.
# CALL_TIMEOUT (seconds, default 30) limits the whole request.
call() {
  local method=$1 url=$2 body=${3:-} out code headers args
  out=$(mktemp) headers=$(mktemp)
  printf 'Authorization: Bearer %s\n' "$RENDER_API_KEY" > "$headers"
  args=(-sS -o "$out" -w '%{http_code}' -X "$method" -H "@$headers" -H 'Accept: application/json' --max-time "${CALL_TIMEOUT:-30}")
  if [ -n "$body" ]; then
    args+=(-H 'Content-Type: application/json' --data "$body")
  fi
  code=$(curl "${args[@]}" "$url") || code=000
  echo "$code" > "$last_code"
  rm -f "$headers"
  if [[ "$code" != 2?? ]]; then
    echo "::error::Render answered $code to $method ${url#"$api"}: $(head -c 300 "$out")" >&2
    rm -f "$out"
    return 1
  fi
  cat "$out"
  rm -f "$out"
}

# The live deploy: "<id> <image ref>"
live() {
  call GET "$service/deploys?status=live&limit=1" | jq -r '.[0].deploy // empty | "\(.id) \(.image.ref // "")"'
}

# Waits for a deploy to finish. Only "live" is success; failed, cancelled and replaced deploys are not.
wait_for() {
  local id=$1 status deadline=$((SECONDS + wait_seconds))
  while :; do
    status=$(call GET "$service/deploys/$id" | jq -r '.status // empty') || status=unknown
    echo "Deploy $id: ${status:-no status}" >&2
    case "$status" in
      live) return 0 ;;
      build_failed | update_failed | pre_deploy_failed | canceled | deactivated) fail "Deploy $id ended as $status" ;;
    esac
    [ "$SECONDS" -lt "$deadline" ] || fail "Deploy $id wasn't live after ${wait_seconds}s (last status: ${status:-none})"
    sleep "$poll_seconds"
  done
}

# The newest deploy of this image created since <since> (UTC, ISO 8601), looked for until find_seconds have passed.
# An older deploy of the same image (a redeploy) is never taken for ours. A deploy without createdAt is accepted.
find_by_image() {
  local image=$1 since=$2 id deadline=$((SECONDS + find_seconds))
  while :; do
    id=$(call GET "$service/deploys?limit=5" | jq -r --arg image "$image" --arg since "$since" \
      '[.[].deploy | select(.image.ref == $image and (.createdAt // $since) >= $since)][0].id // empty') || id=""
    if [ -n "$id" ]; then
      echo "$id"
      return 0
    fi
    [ "$SECONDS" -lt "$deadline" ] || return 1
    sleep "$poll_seconds"
  done
}

# Render answers 201 with the deploy, or 202 with no body when it queued ours behind another one. Then ours is
# found by its image among the newest deploys.
started_id() {
  local response=$1 image=$2 since=$3 id
  id=$(jq -r '.id // empty' <<< "${response:-null}" 2>/dev/null || true)
  if [ -z "$id" ]; then
    id=$(find_by_image "$image" "$since") || fail "Render accepted the deploy but no deploy of $image was found"
  fi
  echo "$id"
}

case "${1:-}" in
  live)
    [ "$#" -eq 1 ] || fail "usage: render-deploy.sh live"
    live
    ;;
  deploy)
    [ "$#" -eq 2 ] || fail "usage: render-deploy.sh deploy <image-url>"
    # A minute of slack for the difference between this runner's clock and Render's
    since=$(date -u -d '-60 seconds' +%Y-%m-%dT%H:%M:%SZ)
    if response=$(CALL_TIMEOUT=$create_timeout call POST "$service/deploys" "$(jq -cn --arg image "$2" '{imageUrl: $image}')"); then
      id=$(started_id "$response" "$2" "$since")
    elif [ "$(cat "$last_code")" = 000 ]; then
      # No answer is not a refusal: Render may have created the deploy and answered too late
      echo "::warning::No answer to the deploy request within ${create_timeout}s; looking for the deploy by its image" >&2
      id=$(find_by_image "$2" "$since") || fail "No deploy of $2 appeared within ${find_seconds}s of an unanswered request"
    else
      exit 1 # refused (4xx or 5xx): call has said why
    fi
    wait_for "$id"
    echo "$id"
    ;;
  rollback)
    [ "$#" -eq 2 ] || fail "usage: render-deploy.sh rollback <deploy-id>"
    # If the deploy to return to is still live, the new one never replaced it: there is nothing to undo.
    current=$(live) || current=""
    if [ "${current%% *}" = "$2" ]; then
      echo "Deploy $2 is still live; nothing to roll back" >&2
      echo "$2"
      exit 0
    fi
    response=$(call POST "$service/rollback" "$(jq -cn --arg deploy "$2" '{deployId: $deploy}')")
    id=$(jq -r '.id // empty' <<< "$response")
    [ -n "$id" ] || fail "Render's rollback answer has no deploy id"
    wait_for "$id"
    echo "$id"
    ;;
  *)
    fail "usage: render-deploy.sh live | deploy <image-url> | rollback <deploy-id>"
    ;;
esac
