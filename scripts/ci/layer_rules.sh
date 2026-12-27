#!/usr/bin/env bash
# 22-Dec item 74 C/D: layer rules inside :app until the feature modules exist (architecture/MODULES.md in yumeiro-docs).
#   - Presentation (ui/) makes no HTTP calls and opens no database: no okhttp3, HttpURLConnection, Room or
#     android.database imports. Allowed: ui/image/ImageHttp.kt, the image loader's own HTTP setup (it only configures
#     the shared client for Coil; a move to :core-network is step 1 of the next update).
#   - Data-side packages (data, network, cache, backup, sync, tracking, stats, meta) hold no UI: no Compose and no
#     dev.asfakul.yumeiro.ui imports.
# Run: scripts/ci/layer_rules.sh  (CI: Code style job). Exit 1 on a new break.
set -euo pipefail
cd "$(dirname "$0")/../.."
src=app/src/main/java/dev/asfakul/yumeiro
fail=0
allow_ui_http='ui/image/ImageHttp.kt'
hits=$(grep -rnE '^import (okhttp3\.|java\.net\.HttpURLConnection|androidx\.room\.|android\.database\.)' "$src/ui" | grep -v "$allow_ui_http" || true)
if [ -n "$hits" ]; then
  echo "::error::UI code makes HTTP or database calls (move them to the data / network layer):"; echo "$hits"; fail=1
fi
for d in data network cache backup sync tracking stats meta; do
  [ -d "$src/$d" ] || continue
  hits=$(grep -rnE '^import (androidx\.compose\.|dev\.asfakul\.yumeiro\.ui\.)' "$src/$d" || true)
  if [ -n "$hits" ]; then echo "::error::data-side package '$d' imports UI:"; echo "$hits"; fail=1; fi
done
[ "$fail" = 0 ] && echo "layer rules: OK"
exit $fail
