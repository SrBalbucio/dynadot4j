#!/usr/bin/env bash
set -euo pipefail

# The per-command contract used to be inlined in the documentation HTML. Dynadot
# now serves it from a JSON endpoint consumed by the documentation SPA
# (api-document-data-api). Monitor that contract by default; set
# DYNADOT_API_SPEC_URL to a legacy HTML/JSON URL only if the endpoint moves.
DOC_URL="${DYNADOT_API_SPEC_URL:-https://www.dynadot.com/dynadot-vue-api/dynadot-service/api-document-data-api?command=get_api_command_info_data&apiVersion=2.0.0&lang=en}"
DOC_REFERER="${DYNADOT_API_REFERER:-https://www.dynadot.com/domain/api-document}"
BASELINE_JSON="${DYNADOT_API_BASELINE:-docs/dynadot-api/latest.normalized}"
BASELINE_HTML="${DYNADOT_API_BASELINE_HTML:-docs/dynadot-api/latest.normalized.html}"
WORK_DIR="${DYNADOT_API_WORK_DIR:-target/dynadot-api-watch}"
RAW_PATH="$WORK_DIR/current.raw"
CURRENT_PATH="$WORK_DIR/current.normalized"
UPDATE_BASELINE="false"

if [[ "${1:-}" == "--update-baseline" ]]; then
  UPDATE_BASELINE="true"
fi

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Missing required command: $1" >&2
    exit 2
  fi
}

require_command curl
require_command diff
require_command perl

PYTHON_BIN=""
if command -v python3 >/dev/null 2>&1; then
  PYTHON_BIN="python3"
elif command -v python >/dev/null 2>&1; then
  PYTHON_BIN="python"
fi

mkdir -p "$WORK_DIR"

echo "Fetching Dynadot API documentation from $DOC_URL"
curl -fsSL \
  -A "dynadot4j-api-watch/1.0" \
  -H "Accept: application/json, text/html;q=0.9, text/plain;q=0.8, */*;q=0.1" \
  -H "Referer: $DOC_REFERER" \
  "$DOC_URL" \
  -o "$RAW_PATH"

# Detect the payload format. The contract endpoint returns JSON; the legacy
# documentation page returned an HTML Nuxt SPA (or, earlier, JSON).
FORMAT="html"
if command -v jq >/dev/null 2>&1 && jq -e . "$RAW_PATH" >/dev/null 2>&1; then
  FORMAT="json"
elif [[ -n "$PYTHON_BIN" ]] && "$PYTHON_BIN" -c 'import json, sys; json.load(open(sys.argv[1], encoding="utf-8", errors="replace"))' "$RAW_PATH" >/dev/null 2>&1; then
  FORMAT="json"
fi

if [[ "$FORMAT" == "json" ]]; then
  BASELINE_PATH="$BASELINE_JSON"
else
  BASELINE_PATH="$BASELINE_HTML"
fi

echo "Detected payload format: $FORMAT (baseline: $BASELINE_PATH)"

if [[ "$FORMAT" == "json" ]]; then
  if [[ -n "$PYTHON_BIN" ]]; then
    # Extract the contract and mask the live epoch timestamps embedded in the
    # response demos so consecutive runs compare equal.
    "$PYTHON_BIN" scripts/normalize-dynadot-contract.py "$RAW_PATH" "$CURRENT_PATH"
  else
    echo "Cannot normalize JSON payload: python is required to mask demo timestamps." >&2
    exit 2
  fi
elif [[ -n "$PYTHON_BIN" ]]; then
  # HTML fallback: strip volatile Nuxt bundles/hashes/UUIDs so the diff only
  # fires on real documentation changes.
  "$PYTHON_BIN" scripts/normalize-dynadot-html.py "$RAW_PATH" "$CURRENT_PATH"
else
  perl -0ne '
    s/\r\n?/\n/g;
    s/<script\b[^>]*>.*?<\/script>//gis;
    s/<style\b[^>]*>.*?<\/style>//gis;
    s/<!--.*?-->//gs;
    s/data-cfemail="[^"]*"/data-cfemail="<cfemail>"/gi;
    s/[?&](utm_[^=]+|drefid|cache|cb|_)=([^"\s&<>]+)/?/gi;
    s/\b[0-9]{10,13}\b/<timestamp>/g;
    s/[[:space:]]+/ /g;
    s/>[[:space:]]+</>\n</g;
    print;
  ' "$RAW_PATH" | perl -ne '
    s/^\s+//;
    s/\s+$//;
    next if $_ eq "";
    print "$_\n";
  ' > "$CURRENT_PATH"
fi

# Prepend the detected format so a source-format switch is visible as a single
# line instead of masquerading as a documentation change.
TMP_PATH="$CURRENT_PATH.tmp"
{
  echo "SOURCE: $FORMAT"
  cat "$CURRENT_PATH"
} > "$TMP_PATH"
mv "$TMP_PATH" "$CURRENT_PATH"

if [[ "$FORMAT" != "json" ]]; then
  perl -0pi -e 's/\b\d{13}\b/0/g' "$CURRENT_PATH"
fi

# Always write LF so the committed baseline is identical across platforms.
perl -pi -e 's/\r\n/\n/g' "$CURRENT_PATH"

if [[ "$UPDATE_BASELINE" == "true" ]]; then
  mkdir -p "$(dirname "$BASELINE_PATH")"
  cp "$CURRENT_PATH" "$BASELINE_PATH"
  echo "Updated Dynadot API baseline at $BASELINE_PATH"
  exit 0
fi

if [[ ! -f "$BASELINE_PATH" ]]; then
  echo "Dynadot API baseline not found: $BASELINE_PATH" >&2
  echo "Create it with: scripts/watch-dynadot-api.sh --update-baseline" >&2
  exit 2
fi

if diff -u "$BASELINE_PATH" "$CURRENT_PATH"; then
  echo "Dynadot API documentation matches the tracked baseline."
else
  echo "Dynadot API documentation changed." >&2
  echo "Review $CURRENT_PATH, update dynadot4j if needed, then run:" >&2
  echo "  scripts/watch-dynadot-api.sh --update-baseline" >&2
  exit 1
fi
