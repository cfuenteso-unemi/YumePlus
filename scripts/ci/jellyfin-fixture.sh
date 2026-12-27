#!/usr/bin/env bash
# r72 item 47: a real Jellyfin server for R72JellyfinDeviceTest (no fake API). It starts the official Jellyfin image
# (pinned by digest) on the runner, or a local Jellyfin build when JF_BIN is set, then sets it up through Jellyfin's
# own REST API: the first-run wizard, two video libraries, a collection, a video playlist, an M3U tuner and an XMLTV
# guide whose programmes cover "now". The emulator reaches it at 10.0.2.2:8096.
#
# The account is a throwaway admin on a server that lives only for this job and listens on the runner; its
# password is not a secret and protects nothing.
set -euo pipefail

JF_IMAGE="jellyfin/jellyfin:12.4@sha256:fea863d0cd9ec445985d9c75fc6ed64e38a1d2766cf0c250a33d553f4fc1b771"
ROOT="${JF_ROOT:-/tmp/jf-fixture}"
CLIP="${JF_CLIP:-app/src/androidTest/assets/yumeiro_test_clip.mp4}"
BASE="http://127.0.0.1:8096"
USER_NAME="yumeiro"
USER_PW="yumeiro-ci"
CLIP_PORT=8099

mkdir -p "$ROOT"/{config,cache,data,log}
M="$ROOT/media"
mkdir -p "$M/movies/Yumeiro Alpha (2020)" "$M/movies/Yumeiro Beta (2021)" "$M/clips/Yumeiro Clip One"
cp "$CLIP" "$M/movies/Yumeiro Alpha (2020)/Yumeiro Alpha (2020).mp4"
cp "$CLIP" "$M/movies/Yumeiro Beta (2021)/Yumeiro Beta (2021).mp4"
cp "$CLIP" "$M/clips/Yumeiro Clip One/Yumeiro Clip One.mp4"
cp "$CLIP" "$M/live.mp4"

# Live TV: two channels that play the clip from a plain HTTP server (Jellyfin folds channels with the same address
# into one, hence ?ch=), and a guide with a programme on now.
cat > "$M/live.m3u" <<EOF
#EXTM3U
#EXTINF:-1 tvg-id="yu.one" tvg-name="Yumeiro One" group-title="Yumeiro",Yumeiro One
http://127.0.0.1:$CLIP_PORT/live.mp4?ch=1
#EXTINF:-1 tvg-id="yu.two" tvg-name="Yumeiro Two" group-title="Yumeiro",Yumeiro Two
http://127.0.0.1:$CLIP_PORT/live.mp4?ch=2
EOF
t() { date -u -d "@$1" +%Y%m%d%H%M%S; }
NOW=$(date -u +%s); H=$((NOW - NOW % 3600))
{
  echo '<?xml version="1.0" encoding="UTF-8"?>'
  echo '<tv generator-info-name="yumeiro-ci">'
  echo '<channel id="yu.one"><display-name>Yumeiro One</display-name></channel>'
  echo '<channel id="yu.two"><display-name>Yumeiro Two</display-name></channel>'
  for ch in one two; do
    for i in -2 -1 0 1 2 3 4 5; do
      s=$((H + i * 3600)); e=$((s + 3600))
      echo "<programme start=\"$(t $s) +0000\" stop=\"$(t $e) +0000\" channel=\"yu.$ch\"><title>Yumeiro ${ch^} Hour $((i + 3))</title><desc>CI guide entry</desc></programme>"
    done
  done
  echo '</tv>'
} > "$M/guide.xml"

(cd "$M" && nohup python3 -m http.server "$CLIP_PORT" --bind 127.0.0.1 > "$ROOT/log/clip-http.log" 2>&1 &)

if [ -n "${JF_BIN:-}" ]; then
  MP="$M"
  nohup "$JF_BIN/jellyfin" --datadir "$ROOT/data" --cachedir "$ROOT/cache" --configdir "$ROOT/config" --logdir "$ROOT/log" \
    --nowebclient ${JF_FFMPEG:+--ffmpeg "$JF_FFMPEG"} > "$ROOT/log/server.out" 2>&1 &
else
  MP="/media"
  docker run -d --name yumeiro-jellyfin --network host -v "$ROOT/config:/config" -v "$ROOT/cache:/cache" \
    -v "$M:/media:ro" "$JF_IMAGE" > /dev/null
fi

# Jellyfin can answer once while it is still starting and then stop for a moment (run 51542694378, api33): wait
# for three answers in a row, two seconds apart, before setting it up.
ok=0
for _ in $(seq 1 150); do
  if curl -sf "$BASE/System/Info/Public" > /dev/null 2>&1; then ok=$((ok + 1)); [ "$ok" -ge 3 ] && break; else ok=0; fi
  sleep 2
done
if [ "$ok" -lt 3 ]; then
  echo "JF_FIXTURE server did not start"
  docker logs --tail 80 yumeiro-jellyfin 2>&1 | sed 's/^/JF_FIXTURE log: /' || true
  tail -n 80 "$ROOT/log/server.out" 2>/dev/null | sed 's/^/JF_FIXTURE log: /' || true
  exit 1
fi
echo "JF_FIXTURE server $(curl -s "$BASE/System/Info/Public" | python3 -c 'import json,sys;print(json.load(sys.stdin).get("Version","?"))' 2>/dev/null || true)"

AUTH='MediaBrowser Client="yumeiro-ci", Device="runner", DeviceId="yumeiro-ci-fixture", Version="1"'
j() { curl -sS --fail-with-body -H "Authorization: $AUTH${TOKEN:+, Token=\"$TOKEN\"}" -H 'Content-Type: application/json' "$@"; }
TOKEN=""
# The wizard: the first user only exists after GET /Startup/User.
for _ in $(seq 1 30); do j "$BASE/Startup/Configuration" > /dev/null 2>&1 && break; sleep 2; done
j -X POST "$BASE/Startup/Configuration" -d '{"UICulture":"en-US","MetadataCountryCode":"US","PreferredMetadataLanguage":"en"}' > /dev/null
j "$BASE/Startup/User" > /dev/null 2>&1 || true
j -X POST "$BASE/Startup/User" -d "{\"Name\":\"$USER_NAME\",\"Password\":\"$USER_PW\"}" > /dev/null
j -X POST "$BASE/Startup/RemoteAccess" -d '{"EnableRemoteAccess":true,"EnableAutomaticPortMapping":false}' > /dev/null
j -X POST "$BASE/Startup/Complete" > /dev/null
LOGIN=$(j -X POST "$BASE/Users/AuthenticateByName" -d "{\"Username\":\"$USER_NAME\",\"Pw\":\"$USER_PW\"}")
TOKEN=$(echo "$LOGIN" | python3 -c 'import json,sys;print(json.load(sys.stdin)["AccessToken"])')
UID_=$(echo "$LOGIN" | python3 -c 'import json,sys;print(json.load(sys.stdin)["User"]["Id"])')

q() { python3 -c "import urllib.parse,sys;print(urllib.parse.quote(sys.argv[1]))" "$1"; }
j -X POST "$BASE/Library/VirtualFolders?name=Movies&collectionType=movies&paths=$(q "$MP/movies")&refreshLibrary=true" -d '{"LibraryOptions":{}}' > /dev/null
j -X POST "$BASE/Library/VirtualFolders?name=Clips&collectionType=homevideos&paths=$(q "$MP/clips")&refreshLibrary=true" -d '{"LibraryOptions":{}}' > /dev/null
# The scan that adding a library starts can miss the files when a second library is added straight after it.
j -X POST "$BASE/Library/Refresh" > /dev/null

ids() { j "$BASE/Users/$UID_/Items?Recursive=true&IncludeItemTypes=$1&SortBy=SortName" | python3 -c 'import json,sys;print(",".join(i["Id"] for i in json.load(sys.stdin)["Items"]))'; }
MOVIES=""
for _ in $(seq 1 60); do
  MOVIES=$(ids Movie); CLIPS=$(ids Video)
  [ "$(echo "$MOVIES" | tr ',' '\n' | grep -c .)" -ge 2 ] && [ -n "$CLIPS" ] && break
  sleep 3
done
[ -n "$MOVIES" ] || { echo "JF_FIXTURE library scan found no movies"; exit 1; }
echo "JF_FIXTURE movies=$(echo "$MOVIES" | tr ',' '\n' | grep -c .) clips=$(echo "$CLIPS" | tr ',' '\n' | grep -c .)"

j -X POST "$BASE/Collections?name=$(q 'Yumeiro Saga')&ids=$MOVIES" > /dev/null
FIRST=${MOVIES%%,*}
j -X POST "$BASE/Playlists" -d "{\"Name\":\"Yumeiro Night\",\"Ids\":[\"$FIRST\",\"${CLIPS%%,*}\"],\"UserId\":\"$UID_\",\"MediaType\":\"Video\"}" > /dev/null
echo "JF_FIXTURE collection=$(ids BoxSet | tr ',' '\n' | grep -c .) playlist=$(ids Playlist | tr ',' '\n' | grep -c .)"

j -X POST "$BASE/LiveTv/TunerHosts" -d "{\"Type\":\"m3u\",\"Url\":\"$MP/live.m3u\",\"FriendlyName\":\"Yumeiro CI\",\"ImportFavoritesOnly\":false,\"AllowHWTranscoding\":false,\"EnableStreamLooping\":false,\"TunerCount\":0}" > /dev/null
j -X POST "$BASE/LiveTv/ListingProviders?validateListings=false&validateLogin=false" -d "{\"Type\":\"xmltv\",\"Path\":\"$MP/guide.xml\",\"EnableAllTuners\":true}" > /dev/null
TASK=$(j "$BASE/ScheduledTasks?isHidden=false" | python3 -c 'import json,sys;print(next(t["Id"] for t in json.load(sys.stdin) if t.get("Key")=="RefreshGuide"))')
j -X POST "$BASE/ScheduledTasks/Running/$TASK" > /dev/null
P=0
for _ in $(seq 1 60); do
  P=$(j "$BASE/LiveTv/Programs?UserId=$UID_&HasAired=false&Limit=50" | python3 -c 'import json,sys;print(len(json.load(sys.stdin).get("Items",[])))' || echo 0)
  [ "$P" -gt 0 ] && break
  sleep 3
done
CH=$(j "$BASE/LiveTv/Channels?UserId=$UID_" | python3 -c 'import json,sys;print(len(json.load(sys.stdin).get("Items",[])))')
echo "JF_FIXTURE channels=$CH programmes=$P"
[ "$CH" -ge 2 ] && [ "$P" -gt 0 ] || { echo "JF_FIXTURE live TV not ready"; exit 1; }
echo "JF_FIXTURE ready"
