#!/usr/bin/env bash
# r51 P2 item 7: MobSF static analysis of APKs through a local MobSF container's REST API.
#
#   MOBSF_URL=http://127.0.0.1:8000 MOBSF_API_KEY=<per-run random key> scripts/mobsf-scan.sh <out-dir> <apk>...
#
# For each APK: upload, scan (synchronous), save report.json + scorecard.json, and append a summary (security
# score, high/warning findings) to $GITHUB_STEP_SUMMARY. Report-only: findings never fail the job (see
# main-repo-docs/docs/quality/SECURITY-SCANS.md for triage); a scan that cannot run does fail it.
# The API key only exists inside this job's throw-away container; no repository secret is used.
set -euo pipefail
OUT=${1:?usage: mobsf-scan.sh <out-dir> <apk>...}; shift
: "${MOBSF_URL:?}" "${MOBSF_API_KEY:?}"
mkdir -p "$OUT"
api() { # endpoint, curl args...
  local ep=$1; shift
  curl -sS --fail-with-body --max-time 3000 -H "Authorization: $MOBSF_API_KEY" "$MOBSF_URL/api/v1/$ep" "$@"
}
for apk in "$@"; do
  name=$(basename "$apk")
  echo "== $name ($(du -h "$apk" | cut -f1))"
  HASH=$(api upload -F "file=@$apk" | python3 -c 'import json,sys; print(json.load(sys.stdin)["hash"])')
  echo "uploaded, hash $HASH; scanning (can take 10+ minutes)"
  START=$(date +%s)
  api scan --data "hash=$HASH" > /dev/null
  echo "scanned in $(( $(date +%s) - START )) s"
  api report_json --data "hash=$HASH" > "$OUT/$name.report.json"
  api scorecard --data "hash=$HASH" > "$OUT/$name.scorecard.json"
  python3 - "$OUT/$name.scorecard.json" "$name" <<'PY' | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"
import json, sys
s = json.load(open(sys.argv[1]))
def items(k):
    return s.get(k) or []
print(f"### MobSF: {sys.argv[2]}")
print(f"Security score {s.get('security_score', '?')}/100, grade {s.get('grade', '?')}: "
      f"{len(items('high'))} high, {len(items('warning'))} warning, {len(items('info'))} info, "
      f"{len(items('secure'))} secure, {len(items('hotspot'))} hotspot")
for level in ("high", "warning"):
    for f in items(level):
        print(f"- **{level}** {f.get('title', '?')} ({f.get('section', '')})")
print()
PY
done
