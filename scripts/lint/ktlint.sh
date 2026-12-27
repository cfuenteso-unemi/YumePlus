#!/usr/bin/env bash
# ktlint, check-only (never formats). Rules: .editorconfig. Fails only on findings in lines this change adds or
# edits compared with BASE (default: merge-base with origin/main), so existing code never blocks a change.
# Usage: scripts/lint/ktlint.sh [BASE_REF]      Report: build/lint/ktlint.json (whole scope, for the summary)
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
source scripts/lint/tools.sh
JAR=$(ktlint_jar)
BASE=${1:-$(git merge-base HEAD origin/main)}
mkdir -p build/lint
# Exit code 1 only means "findings"; the decision is made on changed lines below.
java -jar "$JAR" --relative --reporter=json,output=build/lint/ktlint.json \
  'app/src/*/java/dev/asfakul/**/*.kt' 'benchmark/src/**/*.kt' 'core-*/src/**/*.kt' 'build-logic/src/**/*.kt' '**/*.gradle.kts' '!**/build/**' \
  > build/lint/ktlint.log 2>&1 || true
[ -s build/lint/ktlint.json ] || { echo "ktlint produced no report:"; cat build/lint/ktlint.log; exit 2; }
python3 .github/scripts/changed_lines.py --base "$BASE" --ktlint build/lint/ktlint.json
