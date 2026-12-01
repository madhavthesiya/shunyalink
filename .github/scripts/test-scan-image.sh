#!/usr/bin/env bash
# Positive control for the image gate (scan-image.sh). The gate must reject an image with a known fixable
# CRITICAL finding, and the rejection must name that finding rather than come from a scanner error.
# Without this, a broken gate (a wrong flag, a policy file that isn't mounted) would look exactly like a
# clean image: both exit quietly.
set -uo pipefail

# alpine 3.12.0 (2020), pinned by digest: apk-tools CVE-2021-36159 is CRITICAL, fixed in 2.10.7-r0
KNOWN_BAD=alpine@sha256:185518070891758909c9f839cf4ca393ee977ac378609f700f60a771a2dfe321
EXPECTED=CVE-2021-36159

summary=$(mktemp)
trap 'rm -f "$summary"' EXIT

# The report goes to the summary file, so stdout holds only the gate's own result
gate_output=$(GITHUB_STEP_SUMMARY="$summary" bash "$(dirname "${BASH_SOURCE[0]}")/scan-image.sh" "$KNOWN_BAD" 2>&1)
status=$?

fail() { echo "FAIL: $1"; echo "--- gate output (last 20 lines) ---"; tail -n 20 <<< "$gate_output"; exit 1; }

[ "$status" -ne 0 ] || fail "the gate passed an image with a known fixable CRITICAL finding ($EXPECTED)"
grep -q "$EXPECTED" <<< "$gate_output" || fail "the gate exited $status without naming $EXPECTED (a scanner error?)"
grep -q "$EXPECTED" "$summary" || fail "the report did not list $EXPECTED"

echo "PASS: the gate rejected the known-bad image (exit $status) and named $EXPECTED; the report listed it too"
