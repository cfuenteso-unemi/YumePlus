#!/usr/bin/env bash
# 22-Dec item 74 D: the module tree rules, checked in CI (Code style job).
#   - a core module (core-*) never depends on :app, a feature module (feature-*) or another module's internals;
#     core modules may depend on other core modules only;
#   - a feature module (feature-*) never depends on another feature module;
#   - no dependency cycles between core modules;
#   - core module sources never import Android or app UI (they stay pure).
set -euo pipefail
cd "$(dirname "$0")/../.."
fail=0
deps() { sed -n 's/.*project("\(:[a-z0-9-]*\)").*/\1/p' "$1/build.gradle.kts" 2>/dev/null | sort -u; }
for m in core-* feature-*; do
  [ -f "$m/build.gradle.kts" ] || continue
  for d in $(deps "$m"); do
    case "$m:$d" in
      core-*::core-*) ;;
      core-*:*) echo "::error file=$m/build.gradle.kts::core module $m depends on $d (core modules depend on core modules only)"; fail=1 ;;
      feature-*::feature-*) echo "::error file=$m/build.gradle.kts::feature $m depends on feature $d"; fail=1 ;;
      feature-*::app) echo "::error file=$m/build.gradle.kts::feature $m depends on :app"; fail=1 ;;
    esac
  done
done
# Cycles among core modules (depth-first walk).
visit() { local m=$1 path=$2; for d in $(deps "$m"); do d=${d#:}; case " $path " in *" $d "*) echo "::error::module cycle: $path $d"; fail=1; continue;; esac; visit "$d" "$path $d"; done; }
for m in core-*; do [ -d "$m" ] && visit "$m" "$m"; done
for m in core-*; do
  [ -d "$m/src/main" ] || continue
  if hits=$(grep -rnE '^import (android\.|androidx\.|dev\.asfakul\.yumeiro\.ui\.)' "$m/src/main"); then
    echo "::error::$m must stay pure (no Android or UI imports):"; echo "$hits"; fail=1
  fi
done
[ "$fail" = 0 ] && echo "module rules: OK ($(ls -d core-* feature-* 2>/dev/null | tr '\n' ' '))"
exit $fail
