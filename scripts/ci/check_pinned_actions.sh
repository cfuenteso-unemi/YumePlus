#!/usr/bin/env bash
# r52 B2: every third-party action in .github is pinned to a full commit SHA (a moved tag cannot change
# what runs). Local actions (./...) and docker:// images are not covered here.
set -euo pipefail
cd "$(dirname "$0")/../.."
bad=$(grep -rnE '^\s*-?\s*uses:\s*[^ ./][^ ]*@' .github | grep -vE 'uses:\s*[^ ]+@[0-9a-f]{40}(\s|$)' | grep -v 'docker://' || true)
if [ -n "$bad" ]; then
  echo "::error::actions not pinned to a commit SHA:"; echo "$bad"; exit 1
fi
echo "pinned-actions: all $(grep -rhE '^\s*-?\s*uses:' .github | grep -vc 'uses:\s*\./') action references pinned"
