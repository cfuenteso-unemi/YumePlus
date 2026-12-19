#!/usr/bin/env bash
# r56 SEC3: checks that none of the repository's Actions secret VALUES appears anywhere in this repository's git
# objects (every fetched branch, tag and pull-request head, commit messages included). gitleaks finds secret-shaped
# strings; this finds the exact values the owner uses, whatever their shape.
#
# Prints only the secret NAME and PASS / FOUND plus the paths of files that contain a value; never a value, a slice
# of one or a hash of one. Secrets are read from the environment variables named in SECRET_NAMES. An empty variable
# (fork pull request, secret not set) is skipped. Values shorter than MIN_LEN are skipped (they would match by chance).
set -euo pipefail

MIN_LEN=${MIN_LEN:-8}
names=${SECRET_NAMES:?set SECRET_NAMES to a space-separated list of environment variable names}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
umask 077

# Every object once: blobs (file contents in every version) and commits / tags (messages). Pack files are read as
# git stores them, so a value that was committed and later removed is still found.
git cat-file --batch-all-objects --batch-check='%(objectname) %(objecttype)' |
  awk '$2 == "blob" || $2 == "commit" || $2 == "tag" { print $1 }' > "$work/objects"
git cat-file --batch < "$work/objects" > "$work/all"
echo "Scanned $(wc -l < "$work/objects") objects ($(du -h "$work/all" | cut -f1))."

# One needle per line in $work/needles for secret $1: the value itself, plus the parts of structured secrets that
# are secret on their own (a service-account JSON's private_key_id and a line of its key; a key file's body lines;
# each key of a comma / newline separated list; a phone number with and without "+").
needles() {
  local name=$1 value=$2
  : > "$work/needles"
  case "$name" in
    *SERVICE_ACCOUNT_JSON)
      printf '%s' "$value" | jq -r '.private_key_id // empty' >> "$work/needles" 2>/dev/null || true
      printf '%s' "$value" | jq -r '.private_key // empty' 2>/dev/null | grep -v -- '-----' | sed -n '2p;10p' >> "$work/needles" || true
      ;;
    *DEPLOY_KEY|*KEYSTORE_BASE64)
      printf '%s\n' "$value" | grep -v -- '-----' | tr -d '\r' | awk 'length($0) >= 40 { print substr($0, 1, 40) }' | sed -n '1p;3p' >> "$work/needles"
      ;;
    *_KEYS)
      printf '%s' "$value" | tr ',; ' '\n\n\n' | tr -d '\r' >> "$work/needles"
      ;;
    *PHONE*)
      local digits=${value//[^0-9]/}
      # International form with and without "+", and the last 10 digits (the local form without the country code).
      printf '%s\n%s\n%s\n' "$digits" "+$digits" "${digits: -10}" >> "$work/needles"
      ;;
    *)
      printf '%s\n' "$value" >> "$work/needles"
      ;;
  esac
  # Trim, drop short / empty needles, one each.
  sed -i 's/^[[:space:]]*//; s/[[:space:]]*$//' "$work/needles"
  awk -v m="${min:-$MIN_LEN}" 'length($0) >= m' "$work/needles" | sort -u > "$work/needles.ok"
}

found=0
for name in $names; do
  # A short number (Telegram api_id) only counts as a whole word, so it doesn't match inside longer numbers.
  word=""; min=$MIN_LEN
  case "$name" in *API_ID) word="-w"; min=5 ;; esac
  value=${!name-}
  if [ -z "$value" ]; then echo "SKIP  $name (not available to this run)"; continue; fi
  needles "$name" "$value"
  if [ ! -s "$work/needles.ok" ]; then echo "SKIP  $name (shorter than $min characters)"; continue; fi
  if grep -a -q $word -F -f "$work/needles.ok" "$work/all"; then
    found=1
    echo "::error::FOUND $name: its value is in this repository's history."
    # Where: the paths of files at branch tips that hold it (history-only hits are named by the line above).
    git for-each-ref --format='%(refname)' refs/heads refs/remotes refs/tags refs/pull 2>/dev/null | sort -u | while read -r ref; do
      git grep -l $word -F -f "$work/needles.ok" "$ref" -- 2>/dev/null | sed "s|^|      at |" || true
    done | sort -u | head -50
  else
    echo "PASS  $name"
  fi
done
exit "$found"
