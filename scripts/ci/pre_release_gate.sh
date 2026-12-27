#!/usr/bin/env bash
# r52 B4 (P3): the complete suite before a Stable release, as one verdict. Dispatches the existing workflows on REF,
# waits for them, prints a table and exits 1 unless every run concluded "success". Nothing is built or published here.
#   CI                 ci.yml (build, unit tests, lint, detekt/ktlint, gitleaks, malware scan)
#   Security           codeql.yml (CodeQL, OSV shipping gate, MobSF, published-release verification)
#   Device regression  device-check.yml weekly=true (API 36 x2, API 33 low-RAM x2, Android TV 34, leak check,
#                      upgrade from the previous Stable release)
#   TV minSdk          device-check.yml tv=true tv_api=24
#   Reliability        22-Dec item 77: R77ReliabilityDeviceTest on both phones and Android TV 34 (20 cold + 20 warm
#                      starts, rotation, theme, language, monkey, airplane, low memory, 5 profiles x 20 switches)
# Usage: pre_release_gate.sh <branch> [--dry-run]     needs gh with actions:write on the repository.
set -euo pipefail
REF=${1:?branch}; DRY=${2:-}
REPO=${GITHUB_REPOSITORY:-siamform/yumeiro}
POLL=${GATE_POLL_S:-120}; LIMIT_S=${GATE_LIMIT_S:-21000}   # 5 h 50 min: under a hosted job's 6 h cap
CHECKS=(
  "CI|ci.yml|-f review_apk=false"
  "Security|codeql.yml|"
  "Device regression|device-check.yml|-f weekly=true"
  "TV minSdk|device-check.yml|-f tv=true -f tv_api=24"
  "Reliability phones|device-check.yml|-f test=dev.asfakul.yumeiro.R77ReliabilityDeviceTest"
  "Reliability TV|device-check.yml|-f test=dev.asfakul.yumeiro.R77ReliabilityDeviceTest -f tv=true -f tv_api=34"
)
start=$(date -u +%Y-%m-%dT%H:%M:%SZ)
declare -A RUN
for c in "${CHECKS[@]}"; do
  IFS='|' read -r name wf args <<<"$c"
  echo "dispatch: $name -> $wf --ref $REF $args"
  [ "$DRY" = --dry-run ] && continue
  # shellcheck disable=SC2086
  gh workflow run "$wf" -R "$REPO" --ref "$REF" $args
  id=""
  for _ in $(seq 1 30); do   # the run shows up a few seconds after the dispatch
    sleep 5
    id=$(gh run list -R "$REPO" --workflow "$wf" --branch "$REF" --event workflow_dispatch --limit 10 \
      --json databaseId,createdAt -q "[.[] | select(.createdAt >= \"$start\")] | map(.databaseId) | map(tostring) | join(\" \")" |
      tr ' ' '\n' | grep -vxF -f <(printf '%s\n' "${RUN[@]:-}") | sort -n | head -1 || true)
    [ -n "$id" ] && break
  done
  [ -n "$id" ] || { echo "::error::no run appeared for $name ($wf)"; exit 1; }
  RUN[$name]=$id; echo "  run $id"
done
[ "$DRY" = --dry-run ] && exit 0
waited=0
while :; do
  open=0
  for c in "${CHECKS[@]}"; do
    IFS='|' read -r name _ _ <<<"$c"
    s=$(gh run view "${RUN[$name]}" -R "$REPO" --json status -q .status); [ "$s" = completed ] || open=$((open + 1))
  done
  [ "$open" = 0 ] && break
  [ "$waited" -ge "$LIMIT_S" ] && { echo "::error::$open check(s) still running after ${LIMIT_S}s"; break; }
  sleep "$POLL"; waited=$((waited + POLL))
done
fail=0
echo "## Pre-release gate: $REF"; echo; echo "| Check | Run | Result |"; echo "|---|---|---|"
for c in "${CHECKS[@]}"; do
  IFS='|' read -r name _ _ <<<"$c"
  r=$(gh run view "${RUN[$name]}" -R "$REPO" --json status,conclusion,url -q '"\(.status) \(.conclusion) \(.url)"')
  read -r st co url <<<"$r"
  [ "$st" = completed ] && [ "$co" = success ] || fail=1
  echo "| $name | [${RUN[$name]}]($url) | ${co:-$st} |"
done
echo; [ "$fail" = 0 ] && echo "Verdict: PASS (every check green)" || echo "Verdict: FAIL (a Stable release needs every check green)"
exit "$fail"
