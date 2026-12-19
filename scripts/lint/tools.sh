#!/usr/bin/env bash
# Pinned, checksum-verified lint tools (downloaded once into .lint-tools/, which is git-ignored).
# Hashes are the ones Maven Central publishes for these exact files (detekt: .sha256; ktlint: .sha1 cross-checked,
# SHA-256 pinned here). A mismatch stops the run.
set -euo pipefail
DETEKT_VERSION=1.23.8
DETEKT_SHA256=3afe89a11120303c73c9bdda3d8fe558dd9070a6937d27819ddc04b275381245
KTLINT_VERSION=2.0.0
KTLINT_SHA256=e1c8a7ca9432485887e9f788e272a949f08b3a0c26fb5f3cef49697cb46e4b1f
TOOLS_DIR="${LINT_TOOLS_DIR:-$(git rev-parse --show-toplevel)/.lint-tools}"
mkdir -p "$TOOLS_DIR"

# r59: Google's Maven Central mirror first (Central answers GitHub runners with HTTP 429 under load, CI 50234016261),
# then Central itself. Same files; the pinned SHA-256 below is checked whichever host served them.
MIRRORS="https://maven-central.storage-download.googleapis.com/maven2 https://repo1.maven.org/maven2"
fetch() { # maven2-relative path, file, sha256
  local path=$1 out="$TOOLS_DIR/$2" sum=$3 m
  if [ ! -f "$out" ] || ! echo "$sum  $out" | sha256sum -c --status -; then
    rm -f "$out.part"
    for m in $MIRRORS; do curl -sSfL --retry 3 -o "$out.part" "$m/$path" && break; rm -f "$out.part"; done
    echo "$sum  $out.part" | sha256sum -c --quiet - || { echo "checksum mismatch for $2" >&2; rm -f "$out.part"; exit 1; }
    mv "$out.part" "$out"
  fi
  echo "$out"
}
detekt_jar() { fetch "io/gitlab/arturbosch/detekt/detekt-cli/$DETEKT_VERSION/detekt-cli-$DETEKT_VERSION-all.jar" "detekt-cli-$DETEKT_VERSION-all.jar" "$DETEKT_SHA256"; }
ktlint_jar() { fetch "io/github/ktlint/core/ktlint-cli/$KTLINT_VERSION/ktlint-cli-$KTLINT_VERSION-all.jar" "ktlint-cli-$KTLINT_VERSION-all.jar" "$KTLINT_SHA256"; }
