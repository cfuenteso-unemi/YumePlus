#!/usr/bin/env bash
# r54 (YTG Cloud account tests): the real test account's Telegram session, sourced by scripts/device-check.sh.
#
#  - r54_phone: puts TG_TEST_PHONE into the app's private files (run-as), never on a command line or in a log.
#  - r54_relay_watch: while R54CloudSessionProbeDeviceTest waits for the login code, marks "r54 waiting for c" as a
#    commit status, then takes the value from a commit status "r54-relay-c" whose description is the value sealed with
#    PROBE_SEAL_KEY (posted by field-probe.yml's relay job from the temporary TG_LOGIN_CODE secret) and hands it to the
#    test through the app's private files. r57 SEC4: the 2-step password is never relayed.
#  - r54_export: seals the exported session with PROBE_SEAL_KEY and writes it into the TG_TEST_SESSION_1..3 secrets
#    with the TG_SESSION_WRITER token. The session never goes to a log, an artifact or a commit.
#  - r54_restore: before an account test, opens TG_TEST_SESSION_1..3 and gives it to the app (TgSessionKit.restore).
# Only content-free lines are printed (states, sizes, part counts).

R54P=dev.asfakul.yumeiro.debug

r54_signal() { # $1 state $2 description (content-free); prints whether the status was really posted
  local posted="not posted (no GH_TOKEN/GITHUB_SHA)"
  if [ -n "${GH_TOKEN:-}" ] && [ -n "${GITHUB_SHA:-}" ]; then
    if gh api -X POST "repos/$GITHUB_REPOSITORY/statuses/$GITHUB_SHA" -f state="$1" -f context="r54-cloud/${GITHUB_RUN_ID:-0}" \
      -f description="$2" > /dev/null 2>&1; then posted="posted"; else posted="NOT posted (gh api failed)"; fi
  fi
  echo "R54 signal $1 $2: $posted"
}

# r54 (17 Dec): proves early in the job that the "waiting for c" mark can be posted AND read back, before the app
# asks for anything (run 50038028793 never showed one).
r54_signal_check() {
  local seen=""
  r54_signal pending "r54 watcher up"
  seen=$(gh api "repos/$GITHUB_REPOSITORY/commits/$GITHUB_SHA/statuses?per_page=20" \
    --jq "[.[] | select(.context == \"r54-cloud/${GITHUB_RUN_ID:-0}\")][0].description // \"\"" 2> /dev/null || true)
  echo "R54 status read back: ${seen:-NOTHING}"
}

r54_put() { # $1 local file -> files/$2 of the app (private; no copy in /data/local/tmp)
  adb shell run-as "$R54P" mkdir -p files > /dev/null 2>&1
  adb exec-in run-as "$R54P" sh -c "cat > files/$2" < "$1"
}

r54_seal() { openssl enc -aes-256-cbc -pbkdf2 -iter 200000 -salt -pass env:PROBE_SEAL_KEY; }
r54_unseal() { openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -pass env:PROBE_SEAL_KEY; }

r54_tmp() { umask 077; mktemp "${RUNNER_TEMP:-/tmp}/r54.XXXXXX"; }
r54_rm() { shred -u "$1" 2> /dev/null || rm -f "$1"; }

r54_phone() {
  local f; f=$(r54_tmp)
  printf '%s' "${TG_TEST_PHONE:-}" > "$f"
  r54_put "$f" r54phone; r54_rm "$f"
  echo "R54 phone given to the app: $([ -n "${TG_TEST_PHONE:-}" ] && echo yes || echo 'NO (secret empty)')"
}

# r54 (17 Dec): a subshell body with set +eu. In run 50038028793 "local k since ..." left since unset, set -u
# (device-check.sh) killed the watcher on its first read and the app waited for a code nobody could hand over.
r54_relay_watch() ( # background; ends when killed
  set +eu
  local k="" since="" blob="" v="" f="" used=""
  echo "R54 relay watcher started"
  while :; do
    k=$(adb exec-out run-as "$R54P" cat files/r54want 2> /dev/null | tr -dc 'c' | head -c1)
    if [ -z "$k" ]; then since=""; sleep 5; continue; fi
    if [ -z "$since" ]; then since=$(date -u -d '-2 minutes' +%Y-%m-%dT%H:%M:%SZ); r54_signal pending "r54 waiting for $k"; fi
    blob=$(gh api "repos/$GITHUB_REPOSITORY/commits/$GITHUB_SHA/statuses?per_page=100" \
      --jq "[.[] | select(.context == \"r54-relay-$k\" and .created_at > \"$since\")][0].description // \"\"" 2> /dev/null)
    if [ -n "$blob" ] && [ "$blob" != "$used" ]; then
      used=$blob
      v=$(printf '%s' "$blob" | base64 -d 2> /dev/null | r54_unseal 2> /dev/null) || v=""
      case "$v" in
        "$k:"?*)
          f=$(r54_tmp); printf '%s' "${v#*:}" > "$f"; r54_put "$f" "r54got_$k"; r54_rm "$f"; v=""
          r54_signal success "r54 got $k"; since="" ;;
        *) r54_signal pending "r54 relay for $k could not be opened" ;;
      esac
    fi
    sleep 5
  done
)

r54_export() {
  local f d n i p
  f=$(r54_tmp)
  adb exec-out run-as "$R54P" cat files/r54session.out > "$f" 2> /dev/null
  adb shell run-as "$R54P" rm -f files/r54session.out > /dev/null 2>&1
  if [ ! -s "$f" ]; then r54_rm "$f"; echo "R54 export: no session to export"; return 1; fi
  d=$(mktemp -d "${RUNNER_TEMP:-/tmp}/r54s.XXXXXX")
  r54_seal < "$f" | base64 -w0 | split -b 45000 -d -a1 - "$d/part"
  r54_rm "$f"
  n=$(ls "$d" | wc -l)
  echo "R54 export: sealed session in $n part(s)"
  if [ "$n" -gt 3 ]; then echo "R54 export: too big for 3 secrets"; rm -rf "$d"; return 1; fi
  if [ -z "${TG_SESSION_WRITER:-}" ]; then echo "R54 export: no TG_SESSION_WRITER token, session dropped"; rm -rf "$d"; return 1; fi
  i=1
  for p in "$d"/part*; do
    if GH_TOKEN="$TG_SESSION_WRITER" gh secret set "TG_TEST_SESSION_$i" -R "$GITHUB_REPOSITORY" < "$p" > /dev/null 2>&1; then echo "R54 export: TG_TEST_SESSION_$i set"; else echo "R54 export: TG_TEST_SESSION_$i NOT set"; fi
    i=$((i + 1))
  done
  # A smaller session later leaves no stale tail behind.
  while [ "$i" -le 3 ]; do GH_TOKEN="$TG_SESSION_WRITER" gh secret delete "TG_TEST_SESSION_$i" -R "$GITHUB_REPOSITORY" > /dev/null 2>&1 || true; i=$((i + 1)); done
  rm -rf "$d"
  r54_signal success "r54 session stored"
}

r54_restore() {
  local all f
  all="${TG_TEST_SESSION_1:-}${TG_TEST_SESSION_2:-}${TG_TEST_SESSION_3:-}"
  if [ -z "$all" ] || [ -z "${PROBE_SEAL_KEY:-}" ]; then echo "R54 session: none (TG_TEST_SESSION_* not set)"; return 0; fi
  f=$(r54_tmp)
  if printf '%s' "$all" | base64 -d 2> /dev/null | r54_unseal > "$f" 2> /dev/null && [ -s "$f" ]; then
    r54_put "$f" r54session.bin; echo "R54 session: given to the app"
  else
    echo "R54 session: could not be opened"
  fi
  r54_rm "$f"
}

r54_cleanup() { adb shell run-as "$R54P" rm -f files/r54session.bin files/r54session.out files/r54phone files/r54want files/r54got_c files/r54got_p > /dev/null 2>&1 || true; }
