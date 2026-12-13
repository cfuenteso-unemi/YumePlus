#!/usr/bin/env bash
# r51 P1 item 4: verify a PUBLISHED GitHub release as users download it.
#
#   scripts/verify-release-assets.sh <tag> [--expect-sums <SHA256SUMS.txt built by the release job>] [--dir <dir>]
#                                          [--offline]   (check files already in --dir; used by the negative tests)
#
# Downloads every asset of <tag> from GitHub and fails unless:
#   1. SHA256SUMS.txt exists, lists every .apk asset, and every listed file is an asset (no extra, no missing file);
#   2. every APK matches its SHA256SUMS.txt line (sha256sum -c);
#   3. with --expect-sums: the published SHA256SUMS.txt equals the one the release job built (what was built is
#      exactly what is served);
#   4. every APK passes `apksigner verify` and its signer is exactly the release certificate pinned in
#      .github/release-signing-cert.sha256 (one signer, no other certificate);
#   5. every APK is package dev.asfakul.yumeiro, not debuggable, and all APKs share one versionCode/versionName.
# Needs: gh (GH_TOKEN), sha256sum, Android build-tools (apksigner, aapt2) via $ANDROID_HOME or $BUILD_TOOLS.
# Reads public data only; uses no signing key or secret.
set -euo pipefail

TAG=${1:?usage: verify-release-assets.sh <tag> [--expect-sums FILE] [--dir DIR]}; shift
EXPECT_SUMS= DIR= OFFLINE=0
while [ $# -gt 0 ]; do
  case $1 in
    --expect-sums) EXPECT_SUMS=$(realpath "$2"); shift 2 ;;
    --dir) DIR=$2; shift 2 ;;
    --offline) OFFLINE=1; shift ;;
    *) echo "unknown argument: $1" >&2; exit 2 ;;
  esac
done
ROOT=$(cd "$(dirname "$0")/.." && pwd)
REPO=${GITHUB_REPOSITORY:-siamform/yumeiro}
EXPECTED_CERT=$(tr -d '[:space:]' < "$ROOT/.github/release-signing-cert.sha256")
PACKAGE=dev.asfakul.yumeiro
if [ -z "${BUILD_TOOLS:-}" ]; then
  BUILD_TOOLS="${ANDROID_HOME:?set ANDROID_HOME or BUILD_TOOLS}/build-tools/$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -1)"
fi
APKSIGNER="$BUILD_TOOLS/apksigner" AAPT2="$BUILD_TOOLS/aapt2"
[ -x "$APKSIGNER" ] && [ -x "$AAPT2" ] || { echo "apksigner/aapt2 not found in $BUILD_TOOLS" >&2; exit 2; }

DIR=${DIR:-$(mktemp -d)}
mkdir -p "$DIR"; cd "$DIR"
FAIL=0
err() { echo "::error::$TAG: $*"; FAIL=1; }

if [ "$OFFLINE" -eq 0 ]; then
  echo "Downloading assets of $REPO $TAG into $DIR"
  gh release download "$TAG" -R "$REPO" --clobber -p '*.apk' -p 'SHA256SUMS.txt'
fi
[ -f SHA256SUMS.txt ] || { echo "::error::$TAG has no SHA256SUMS.txt asset"; exit 1; }

# 1. The list and the assets are the same set.
LISTED=$(awk '{sub(/^\*/, "", $2); print $2}' SHA256SUMS.txt | sort)
ASSETS=$(ls -1 *.apk 2>/dev/null | sort)
[ -n "$ASSETS" ] || err "release has no .apk asset"
for f in $(comm -13 <(echo "$LISTED") <(echo "$ASSETS")); do err "$f is published but not in SHA256SUMS.txt"; done
for f in $(comm -23 <(echo "$LISTED") <(echo "$ASSETS")); do err "$f is in SHA256SUMS.txt but not published"; done

# 2. Checksums.
sha256sum -c SHA256SUMS.txt || err "SHA256SUMS.txt check failed"

# 3. Published sums == sums the release job built.
if [ -n "$EXPECT_SUMS" ]; then
  diff <(sort "$EXPECT_SUMS") <(sort SHA256SUMS.txt) || err "published SHA256SUMS.txt differs from the one the release job built"
fi

# 4 + 5. Signature, certificate, package, debuggable, one version.
VERSIONS=
for apk in $ASSETS; do
  if ! OUT=$("$APKSIGNER" verify --verbose --print-certs "$apk" 2>&1); then
    err "$apk fails apksigner verify"; echo "$OUT" | tail -5; continue
  fi
  # Not anchored to "Signer #N": release 49067407985 (v2.6.4) read no certificate with the runner's latest
  # build-tools while build-tools 35 printed "Signer #1 certificate SHA-256 digest:" for the same files. The build
  # step's unanchored match found the certificate on that runner. "public key SHA-256 digest" lines don't match.
  CERTS=$(echo "$OUT" | grep -E 'certificate SHA-256 digest:' | awk '{print $NF}' | sort -u || true)
  if [ "$CERTS" != "$EXPECTED_CERT" ]; then
    err "$apk signer certificate(s) [$(echo $CERTS)] != pinned release certificate $EXPECTED_CERT"
    echo "$OUT" | grep -iE 'signer|scheme|digest' | head -20
  fi
  BADGING=$("$AAPT2" dump badging "$apk")
  PKG_LINE=$(echo "$BADGING" | grep -m1 '^package:')
  echo "$PKG_LINE" | grep -q "name='$PACKAGE' " || err "$apk is not $PACKAGE ($PKG_LINE)"
  echo "$BADGING" | grep -q 'application-debuggable' && err "$apk is debuggable"
  VERSIONS+="$(echo "$PKG_LINE" | grep -o "versionCode='[0-9]*' versionName='[^']*'" || true)"$'\n'
  echo "ok  $apk  cert=$(echo $CERTS)  $(echo "$PKG_LINE" | grep -o "versionCode='[0-9]*'")"
done
[ "$(echo -n "$VERSIONS" | sort -u | wc -l)" -le 1 ] || err "APKs carry different versions: $(echo -n "$VERSIONS" | sort -u | tr '\n' ' ')"

if [ "$FAIL" -ne 0 ]; then echo "Release $TAG: VERIFICATION FAILED"; exit 1; fi
echo "Release $TAG: $(echo "$ASSETS" | wc -l) APKs verified (SHA256SUMS, apksigner, certificate $EXPECTED_CERT, $PACKAGE, not debuggable)"
