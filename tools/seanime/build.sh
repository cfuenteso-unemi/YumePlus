#!/usr/bin/env bash
# r72 item 44: rebuilds app/src/main/assets/js/seanime_ts.js from the pinned Sucrase release (see package.json).
# Usage: bash tools/seanime/build.sh   (needs Node 18+ and network for npm ci / npm install)
set -euo pipefail
cd "$(dirname "$0")"
npm install --no-audit --no-fund --silent
out=../../app/src/main/assets/js/seanime_ts.js
{
  echo '/*'
  echo ' * Built by tools/seanime/build.sh for Yumeiro (r72 item 44) from Sucrase 3.35.1 — MIT — https://github.com/alangpierce/sucrase'
  echo ' * Bundled with its dependencies: @jridgewell/gen-mapping, @jridgewell/trace-mapping, @jridgewell/resolve-uri,'
  echo ' * @jridgewell/sourcemap-codec, lines-and-columns (MIT) and ts-interface-checker (Apache-2.0).'
  echo ' * License texts: licenses/Sucrase-MIT.txt and licenses/Apache-2.0.txt. Do not edit by hand.'
  echo ' */'
  npx esbuild entry.js --bundle --minify --platform=neutral --format=iife --target=es2020 --main-fields=main,module --log-level=error
} > "$out"
echo "wrote $out ($(wc -c < "$out") bytes)"
