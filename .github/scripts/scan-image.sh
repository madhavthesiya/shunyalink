#!/usr/bin/env bash
# Scans a built backend image with the pinned Trivy scanner and applies the release gate (ADR 0007):
# - report: fixable HIGH and CRITICAL findings, to the job summary in GitHub Actions (stdout elsewhere);
# - gate: exits non-zero on a fixable CRITICAL finding outside .github/trivy-exceptions.yaml.
# A scanner error also exits non-zero: an error is never a clean result.
#
# One script, so the gate cannot drift between its users: the pre-merge scan (ci.yml), the deploy
# (deploy-backend-render.yml) and the monthly review (docs/monthly-maintenance.md) read the pin from here.
#
# Usage: scan-image.sh IMAGE
set -euo pipefail

# Official image pinned by digest, not the trivy-action (its tags were hijacked in March 2026)
TRIVY_IMAGE=aquasec/trivy:0.76.0@sha256:2416d1f74045b57274df1a340eee6b510cacd73c66a6ccb8da092b117eb7d222

image=${1:?usage: scan-image.sh IMAGE}
exceptions="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/trivy-exceptions.yaml"
[ -f "$exceptions" ] || { echo "Missing $exceptions" >&2; exit 2; }

trivy() {
  # A named volume keeps the vulnerability database between the two calls below
  docker run --rm -v /var/run/docker.sock:/var/run/docker.sock -v shunyalink-trivy-cache:/root/.cache/trivy \
    -v "$exceptions:/policy/exceptions.yaml:ro" \
    "$TRIVY_IMAGE" image --timeout 20m --quiet --scanners vuln --ignore-unfixed "$@" "$image"
}

report() {
  echo "### Image scan (HIGH and CRITICAL with a fix available)"
  echo '```'
  trivy --severity HIGH,CRITICAL --format table
  echo '```'
}
# Not `>> /dev/stdout`: appending to it is refused when stdout is a pipe
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then report >> "$GITHUB_STEP_SUMMARY"; else report; fi

trivy --severity CRITICAL --exit-code 1 --format table --ignorefile /policy/exceptions.yaml
