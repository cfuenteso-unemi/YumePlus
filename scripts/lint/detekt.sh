#!/usr/bin/env bash
# detekt on Yumeiro's own Kotlin code (vendored Tachiyomi/Aniyomi/CloudStream API code is left as upstream has it).
# Usage: scripts/lint/detekt.sh [--create-baseline]   Reports: build/lint/detekt.{txt,sarif}
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
source scripts/lint/tools.sh
JAR=$(detekt_jar)
INPUTS="app/src/main/java/dev/asfakul,benchmark/src,build-logic/src,core-common/src,core-error/src,core-circuit-breaker/src,core-diagnostics/src,core-metrics/src,core-network/src"
mkdir -p build/lint
ARGS=(--input "$INPUTS" --excludes '**/build/**' --config config/detekt/detekt.yml --build-upon-default-config
      --baseline config/detekt/baseline.xml --parallel)
if [ "${1:-}" = "--create-baseline" ]; then
  java -Xmx3g -jar "$JAR" "${ARGS[@]}" --create-baseline
  echo "Baseline written: config/detekt/baseline.xml"; exit 0
fi
java -Xmx3g -jar "$JAR" "${ARGS[@]}" --report txt:build/lint/detekt.txt --report sarif:build/lint/detekt.sarif
