#!/usr/bin/env python3
"""R28-24: fills the interface translations of every shipped language (tools/l10n/locales.py).

Runs on GitHub Actions only (.github/workflows/l10n-translate.yml) with the GEMINI_API_KEYS (several, comma separated) or GEMINI_API_KEY secret; the key is read
from the environment and never printed or written. Incremental: strings a language already has are kept as they are
(reviewed text is never overwritten); only missing ones are asked for.

Quality steps, in order:
  1. a per-language glossary of the app's core terms is made first and sent with every batch, so "Library",
     "Source", "Extension", "Watch later"... read the same on every screen;
  2. strings go in batches with their resource name (a context hint) and the app's description;
  3. every answer is checked: same placeholders (%1$s, %d, %%), same line breaks, product names kept, not empty.
     A string that fails is asked again once on its own; if it fails again it stays missing, so the app shows the
     English text (never a key or a broken format).

Usage: ai_translate.py <tag>[,<tag>...]   writes app/src/main/res/<dir>/strings.xml and plurals.xml
"""
import http.client
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from locales import LOCALES, PLURALS, by_tag, lang_of  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app/src/main/res"
API = "https://generativelanguage.googleapis.com/v1beta"
MODELS = [m for m in os.environ.get("L10N_MODELS", "auto").split(",") if m]
BATCH_CHARS = int(os.environ.get("L10N_BATCH_CHARS", "3500"))
THINKING = os.environ.get("L10N_THINKING", "low")
# Free-tier keys allow 5 requests a minute per model: keep at least this many seconds between two requests.
MIN_GAP = float(os.environ.get("L10N_MIN_GAP", "0"))

APP = (
    "Yumeiro is an Android app (phones and Android TV) for watching anime, movies and TV, listening to music, "
    "reading manga and novels, YouTube and Telegram media, with add-on extensions and source repositories. "
    "The text is its user interface: buttons, menus, settings, dialogs, notifications, player controls, errors, tips."
)
KEEP = [
    "Yumeiro", "Yumix", "Tsuki", "Washi", "MTFinder", "Anime4K", "YouTube", "YouTube Music", "Telegram", "Reddit",
    "Stremio", "Aniyomi", "Mihon", "CloudStream", "Mangayomi", "Tachiyomi", "TMDB", "AniList", "MyAnimeList", "Trakt",
    "Gemini", "Chromecast", "Dolby", "GitHub", "Google", "Android", "Kitsu", "Simkl", "SubSource", "OpenSubtitles",
    "Jellyfin", "Plex", "Kodi", "Cinemeta", "Real-Debrid", "Wi-Fi", "Bluetooth", "HDR", "Opus", "Vorbis", "FLAC",
]
GLOSSARY_TERMS = [
    "Home", "Library", "Downloads", "Settings", "Search", "Profile", "Extensions", "Extension", "Repository",
    "Repositories", "Source", "Sources", "Server", "Episode", "Episodes", "Season", "Chapter", "Subtitles", "Audio",
    "Quality", "Watch later", "Favorites", "History", "Continue watching", "Queue", "Playlist", "Shorts", "Channel",
    "Channels", "Live TV", "Anime", "Movies", "TV Shows", "Manga", "Novels", "Music", "Videos", "Discover", "For you",
    "Picture-in-picture", "Autoplay", "Install", "Update", "Retry", "Cancel", "Done", "Open", "Play", "Pause",
    "Resume", "Next", "Back", "Sign in", "Backup", "Restore", "Notifications", "Incognito", "Equalizer", "Shuffle",
    "Repeat", "Lyrics", "Cast", "Vault", "Assistant", "Market", "Tracker", "Offline", "Online", "Device",
]


def bare(v):
    return v.strip("\u0001")


def rewrap(orig, t):
    return "\u0001" + t + "\u0001" if orig.startswith("\u0001") else t


def log(*a):
    print(*a, flush=True)


# ---------- Android string resources ----------

def decode(s):
    """Android escapes -> plain text (\\n stays the two-character token so it can be checked and kept).
    A value wrapped in plain quotes (kept spaces) is marked with \u0001 at both ends so [encode] wraps it again."""
    if len(s) >= 2 and s[0] == '"' and s[-1] == '"' and s[-2] != "\\":
        return "\u0001" + decode(s[1:-1]) + "\u0001"
    out, i = [], 0
    while i < len(s):
        c = s[i]
        if c == "\\" and i + 1 < len(s):
            n = s[i + 1]
            if n in "'\"@?\\":
                out.append(n); i += 2; continue
            out.append(c + n); i += 2; continue
        out.append(c); i += 1
    return "".join(out)


def encode(s):
    if s.startswith("\u0001") and s.endswith("\u0001") and len(s) >= 2:
        return '"' + encode(s[1:-1]) + '"'
    s = s.replace("\u0001", "")
    s = s.replace("\\", "\\\\")
    # the tokens \n \t \uXXXX the model was told to keep come back as real escapes
    s = re.sub(r"\\\\(n|t|u[0-9a-fA-F]{4})", r"\\\1", s)
    s = s.replace("'", "\\'").replace('"', '\\"')
    if s[:1] in "@?":
        s = "\\" + s
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def read_strings(path):
    if not path.exists():
        return {}
    root = ET.parse(path).getroot()
    return {e.get("name"): (e.text or "") for e in root.findall("string") if e.get("translatable") != "false"}


def xml_text(v):
    """A value read back by ElementTree, escaped again for writing (the inverse of what parsing undid)."""
    return v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def read_plurals(path):
    if not path.exists():
        return {}
    root = ET.parse(path).getroot()
    return {p.get("name"): {i.get("quantity"): (i.text or "") for i in p.findall("item")} for p in root.findall("plurals")}


def write_strings(path, order, values, note):
    path.parent.mkdir(parents=True, exist_ok=True)
    lines = ['<?xml version="1.0" encoding="utf-8"?>', f"<!-- {note} -->", "<resources>"]
    for k in order:
        if k in values:
            lines.append(f'    <string name="{k}">{values[k]}</string>')
    lines.append("</resources>")
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def write_plurals(path, values, note):
    lines = ['<?xml version="1.0" encoding="utf-8"?>', f"<!-- {note} -->", "<resources>"]
    for name, forms in values.items():
        lines.append(f'    <plurals name="{name}">')
        for q, t in forms.items():
            lines.append(f'        <item quantity="{q}">{t}</item>')
        lines.append("    </plurals>")
    lines.append("</resources>")
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


# ---------- checks ----------

PH = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[sdfxXc%]")


def placeholders(s):
    return sorted(PH.findall(s))


def check(en, tr):
    """Why [tr] cannot ship as the translation of [en], or None."""
    if not tr or not tr.strip():
        return "empty"
    if placeholders(en) != placeholders(tr):
        return f"placeholders {placeholders(en)} != {placeholders(tr)}"
    if en.count("\\n") != tr.count("\\n"):
        return "line breaks"
    for k in KEEP:
        if re.search(r"\b" + re.escape(k) + r"\b", en) and k not in tr:
            return f"name {k}"
    if en.startswith("\u0001") != tr.startswith("\u0001"):
        return "kept spaces"
    if re.search(r"<\s*/?\s*string|name=", tr):
        return "markup"
    return None


# ---------- model ----------

AUTH = ["header", "query", "bearer"]


class AllSpent(Exception):
    """Every model is out of its daily quota on every key: the run stops instead of cycling for hours (run 51654426704)."""


class Quota(Exception):
    pass


state = {"auth": 0, "model": 0, "key": 0, "dead": set(), "spent": set(), "save": lambda new: None}


def keys():
    """Every Gemini key given: GEMINI_API_KEYS (comma or line separated) first, then GEMINI_API_KEY; each asked once.
    A key that is refused or out of quota hands the work to the next one, so one dead key never stops a run."""
    raw = os.environ.get("GEMINI_API_KEYS", "") + "," + os.environ.get("GEMINI_API_KEY", "")
    return list(dict.fromkeys(k.strip() for k in raw.replace("\n", ",").split(",") if k.strip()))


def next_key(why):
    """Moves to the next key that was not refused (fresh auth form). False when none is left for this model."""
    for i in range(state["key"] + 1, len(keys())):
        if i not in state["dead"]:
            log(f"  key {state['key'] + 1} {why}, trying key {i + 1} of {len(keys())}")
            state["key"] = i; state["auth"] = 0
            return True
    return False


def next_model(why, body, spent=False):
    """Daily quota is per model and key: the next model still in quota starts again from the first key not refused.
    spent=True records that the current model is out of daily quota on every key, so it is never asked again."""
    if spent:
        state["spent"].add(state["model"])
    live = [i for i in range(len(keys())) if i not in state["dead"]]
    left = [m for m in range(len(MODELS)) if m not in state["spent"] and m != state["model"]]
    if not live or not left:
        if len(state["spent"]) >= len(MODELS) or not live:
            raise AllSpent("every model is out of its daily quota on every key (free quota resets at midnight Pacific)")
        return False
    nxt = min((m for m in left if m > state["model"]), default=left[0])
    state["model"] = nxt; state["key"] = live[0]; state["auth"] = 0
    log(f"  {why}, switching to {MODELS[nxt]} from key {live[0] + 1}")
    if THINKING and MODELS[nxt].startswith("gemini-3"):
        body["generationConfig"]["thinkingConfig"] = {"thinkingLevel": THINKING}
    else:
        body["generationConfig"].pop("thinkingConfig", None)
    return True


def ask(prompt, want_json=True, tries=10):
    body = {
        "contents": [{"role": "user", "parts": [{"text": prompt}]}],
        "generationConfig": {"temperature": 0.2, "responseMimeType": "application/json" if want_json else "text/plain"},
    }
    # Gemini 3 models think at length by default: one 9000-character batch took over 10 minutes and came back cut off.
    # A low thinking level answers the same batch shape in about 10 s with the same wording quality on spot checks.
    if THINKING and MODELS[state["model"]].startswith("gemini-3"):
        body["generationConfig"]["thinkingConfig"] = {"thinkingLevel": THINKING}
    delay = 8
    attempt, switches = -1, 0
    # Moving to another key, auth form or model is not a retry: with 9 keys and 3 models the retry budget would run
    # out on switches alone and the free Flash quota would never be reached. Switches are bounded on their own.
    while attempt + 1 < tries and switches <= len(keys()) * len(MODELS) * len(AUTH):
        attempt += 1
        wait = state.get("last", 0) + MIN_GAP - time.time()
        if wait > 0:
            time.sleep(wait)
        state["last"] = time.time()
        key = keys()[state["key"]]
        model = MODELS[state["model"]]
        url = f"{API}/models/{model}:generateContent"
        headers = {"Content-Type": "application/json"}
        how = AUTH[state["auth"]]
        if how == "header":
            headers["x-goog-api-key"] = key
        elif how == "query":
            url += "?key=" + urllib.parse.quote(key, safe="")
        else:
            headers["Authorization"] = "Bearer " + key
        req = urllib.request.Request(url, data=json.dumps(body).encode(), headers=headers, method="POST")
        try:
            with urllib.request.urlopen(req, timeout=300) as r:
                data = json.loads(r.read())
            if attempt == 0 and not state.get("said"):
                state["said"] = True; log(f"  credential accepted as {how}, model {model}")
            text = "".join(p.get("text", "") for p in data["candidates"][0]["content"]["parts"])
            return json.loads(text) if want_json else text
        except urllib.error.HTTPError as e:
            msg = e.read().decode("utf-8", "replace")[:4000]  # the quota id ("...PerDay...") sits past the first 400 chars
            if e.code in (400, 401, 403) and state["auth"] + 1 < len(AUTH) and ("API key" in msg or "UNAUTHENTICATED" in msg or "credential" in msg.lower()):
                state["auth"] += 1
                log(f"  credential not accepted as {how}, trying {AUTH[state['auth']]}")
                attempt -= 1; switches += 1; continue
            refused = e.code in (400, 401, 403) and ("API key" in msg or "UNAUTHENTICATED" in msg or "credential" in msg.lower())
            if refused:
                state["dead"].add(state["key"])  # a blocked key stays blocked: never ask it again this run
                if next_key("not accepted") or next_model(f"no key left for {model}", body):
                    attempt -= 1; switches += 1; continue
            daily = e.code == 429 and ("PerDay" in msg or "per day" in msg.lower())
            if daily and (next_key(f"used up its daily {model} quota") or next_model(f"daily quota of {model} used up on every key", body, spent=True)):
                attempt -= 1; switches += 1; continue
            if e.code in (429, 500, 502, 503, 504) and len(MODELS) > 1 and attempt % 2 == 1:
                # Busy or per-minute limit twice in a row: move to the next model (round robin) instead of giving up.
                left = [m for m in range(len(MODELS)) if m not in state["spent"]] or [state["model"]]
                state["model"] = min((m for m in left if m > state["model"]), default=left[0])
                log(f"  {model} HTTP {e.code} twice, rotating to {MODELS[state['model']]}")
                if THINKING and MODELS[state["model"]].startswith("gemini-3"):
                    body["generationConfig"]["thinkingConfig"] = {"thinkingLevel": THINKING}
                else:
                    body["generationConfig"].pop("thinkingConfig", None)
                time.sleep(4); continue
            if e.code in (429, 500, 502, 503, 504):
                log(f"  {model} HTTP {e.code}, waiting {delay}s")
                time.sleep(delay); delay = min(delay * 2, 120); continue
            raise RuntimeError(f"{model} HTTP {e.code}: {msg}")
        # r75: a dropped connection ("Remote end closed connection without response" = http.client.RemoteDisconnected,
        # a ConnectionError, not a URLError) is as temporary as a timeout; it ended es-419 in run 51782828063.
        except (KeyError, IndexError, json.JSONDecodeError, TimeoutError, urllib.error.URLError,
                http.client.HTTPException, ConnectionError) as e:
            log(f"  {model} bad answer ({type(e).__name__}), retrying")
            time.sleep(delay); delay = min(delay * 2, 120)
    raise Quota("no answer after retries")


def rules(lang_name):
    return (
        f"{APP}\n\nYou are a professional software localiser and a native speaker of {lang_name}. "
        "Write natural, idiomatic interface text a native speaker would expect in a polished app, not word-for-word. "
        "Keep it as short as the English (buttons and labels must fit), use the usual conventions of major apps in "
        "this language (Android, YouTube, Netflix) and a consistent, friendly, polite register.\n"
        "Hard rules:\n"
        "- Keep every placeholder exactly as written (%1$s, %2$d, %d, %s, %%); you may move it within the sentence.\n"
        "- Keep the two-character sequence \\n exactly where a line break is meant.\n"
        f"- Keep these product and service names unchanged, in Latin letters: {', '.join(KEEP)}.\n"
        "- Keep symbols, arrows, bullets (·, ›, →, ✓) and emoji. Keep units and codes (4K, 1080p, HDR, MB, GB).\n"
        "- Text written in ALL CAPS in English stays in capitals if the script has capitals.\n"
        "- The key (resource name) is a hint about where the text appears; do not translate the key.\n"
    )


def glossary(tag, name):
    p = rules(name) + (
        f"\nGive the {name} words this app should use for these core interface terms, as one JSON object "
        "{english: translation}. Pick the words used by major apps in this language.\n" + json.dumps(GLOSSARY_TERMS))
    g = ask(p)
    return {k: v for k, v in g.items() if isinstance(v, str)}


def batches(items):
    cur, size = [], 0
    for k, v in items:
        if cur and size + len(v) + len(k) > BATCH_CHARS:
            yield cur; cur, size = [], 0
        cur.append((k, v)); size += len(v) + len(k) + 8
    if cur:
        yield cur


def translate_full(tag, name, en, have, gloss):
    en_dec = {k: decode(v) for k, v in en.items()}
    todo = [(k, en_dec[k]) for k in en if k not in have]
    log(f"{tag}: {len(have)} kept, {len(todo)} to translate")
    out, failed = {}, []
    g = "\nGlossary for consistency (use these words):\n" + json.dumps(gloss, ensure_ascii=False)
    for n, chunk in enumerate(batches(todo), 1):
        wrapped = {k: v for k, v in chunk}
        src = {k: bare(v) for k, v in chunk}
        p = rules(name) + g + (
            f"\n\nTranslate every value of this JSON object into {name}. Answer with one JSON object with exactly "
            "the same keys and the translations as values.\n" + json.dumps(src, ensure_ascii=False))
        res = ask(p)
        for k, v in src.items():
            t = res.get(k) if isinstance(res, dict) else None
            why = check(v, t) if isinstance(t, str) else "missing"
            if why:
                failed.append((k, v, why))
            else:
                out[k] = rewrap(wrapped[k], t)
        state["save"]({k: encode(v) for k, v in out.items()})
        log(f"  batch {n}: {len(chunk)} strings, {len(failed)} failed so far")
    for k, v, why in failed:
        p = rules(name) + g + (
            f"\n\nTranslate this one interface string into {name}. Earlier answer was rejected: {why}. "
            'Answer as JSON {"t": "..."}.\nKey: ' + k + "\nEnglish: " + json.dumps(v, ensure_ascii=False))
        try:
            t = ask(p).get("t")
        except AllSpent:
            raise
        except Exception:
            t = None
        if isinstance(t, str) and not check(v, t):
            out[k] = rewrap(en_dec[k], t)
        else:
            log(f"  left in English: {k} ({why})")
    return {k: encode(v) for k, v in out.items()}


def translate_variant(tag, name, base_name, en, base, have):
    todo = [(k, decode(base[k])) for k in en if k in base and k not in have]
    log(f"{tag}: checking {len(todo)} {base_name} strings for regional wording")
    out = {}
    for n, chunk in enumerate(batches(todo), 1):
        src = {k: {"en": bare(decode(en[k])), "base": bare(v)} for k, v in chunk}
        p = rules(name) + (
            f"\n\nEach value below has the English text and the {base_name} translation the app already uses. "
            f"Return a JSON object with ONLY the keys whose text a native user from this region ({name}) would "
            "clearly expect worded differently (vocabulary, spelling, usual app terms); give the regional text as the "
            "value. Leave out every key where the existing text is already natural there. Return {} if none.\n"
            + json.dumps(src, ensure_ascii=False))
        res = ask(p)
        for k, t in (res.items() if isinstance(res, dict) else []):
            if k in src and isinstance(t, str) and t != src[k]["base"] and not check(src[k]["en"], t):
                out[k] = rewrap(decode(base[k]), t)
        state["save"]({k: encode(v) for k, v in out.items()})
        log(f"  batch {n}: {len(out)} regional strings so far")
    return {k: encode(v) for k, v in out.items()}


def translate_translit(tag, name, base_name, en, base, have):
    todo = [(k, decode(base[k])) for k in en if k in base and k not in have]
    log(f"{tag}: writing {len(todo)} strings in Latin letters")
    out = {}
    for n, chunk in enumerate(batches(todo), 1):
        src = {k: {"en": bare(decode(en[k])), "text": bare(v)} for k, v in chunk}
        p = rules(name) + (
            f"\n\nWrite each {base_name} text below in {name}: the way people really type it on a Latin keyboard in "
            "chats and apps (no diacritics, no academic transliteration). English loanwords go back to their English "
            "spelling (use the English text to recognise them). Answer with one JSON object, same keys, the Latin "
            "text as values.\n" + json.dumps(src, ensure_ascii=False))
        res = ask(p)
        for k, t in (res.items() if isinstance(res, dict) else []):
            if k in src and isinstance(t, str) and not check(src[k]["en"], t) and not re.search(r"[^\x00-\u024F\u2000-\u2BFF\u1E00-\u1EFF]", t):
                out[k] = rewrap(decode(base[k]), t)
        state["save"]({k: encode(v) for k, v in out.items()})
        log(f"  batch {n}: {len(out)} done")
    return {k: encode(v) for k, v in out.items()}


def translate_plurals(tag, name, en_pl, have):
    forms = PLURALS.get(lang_of(tag)) or PLURALS.get(tag.split("-")[0]) or ["one", "other"]
    missing = {k: v for k, v in en_pl.items() if k not in have}
    if not missing:
        return have
    src = {k: {q: decode(t) for q, t in v.items()} for k, v in missing.items()}
    p = rules(name) + (
        f"\n\nThese are counted strings (%d is the number). Give the {name} text for each of these CLDR plural forms: "
        f"{forms}. Answer as JSON {{name: {{form: text}}}}.\n" + json.dumps(src, ensure_ascii=False))
    res = ask(p)
    out = dict(have)
    for k, v in (res.items() if isinstance(res, dict) else []):
        # each form keeps the English placeholders (%d, %1$d, or %1$s with %2$d); a fixed ["%d"] dropped six of nine
        want = sorted(placeholders(src[k].get("other", ""))) if k in src else None
        if k in missing and isinstance(v, dict) and all(isinstance(v.get(q), str) and sorted(placeholders(v[q])) == want for q in forms):
            out[k] = {q: encode(v[q]) for q in forms}
    return out


def key_shape():
    """Logs only whether the secret looks like a Gemini API key (never any of its characters)."""
    log(f"keys given: {len(keys())}")
    k = (keys() or [""])[0]
    kind = "AI Studio (AIza)" if k.startswith("AIza") else "auth key (AQ.)" if k.startswith("AQ.") else "OAuth token" if k.startswith("ya29.") else "other"
    log(f"credential form: {kind}")
    log(f"key present: {bool(k)}, looks like an AI Studio key: {k.startswith('AIza') and len(k) == 39}, "
        f"has spaces or line breaks inside: {any(c.isspace() for c in k)}")


def pick_models():
    """The newest Gemini text models this key may call: Pro first (best wording), then Flash as the fallback."""
    data = None
    for i, k in enumerate(keys()):
        req = urllib.request.Request(f"{API}/models?pageSize=200", headers={"x-goog-api-key": k})
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                data = json.loads(r.read())
            state["key"] = i  # start the run on the first key that is accepted
            break
        except urllib.error.HTTPError as e:
            log(f"listing models with key {i + 1}: HTTP {e.code} {e.read().decode('utf-8', 'replace')[:300]}")
    if data is None:
        return ["gemini-2.5-flash"]
    names = [m["name"].split("/")[-1] for m in data.get("models", [])
             if "generateContent" in m.get("supportedGenerationMethods", [])]
    log("models offered: " + ", ".join(n for n in names if n.startswith("gemini")))

    def ver(n):
        m = re.match(r"gemini-(\d+(?:\.\d+)?)-(pro|flash)(-preview)?(-\d\d-\d\d)?$", n)
        return (float(m.group(1)), 0 if m.group(3) else 1) if m else None
    pros = sorted((n for n in names if ver(n) and "-pro" in n), key=ver, reverse=True)
    flashes = sorted((n for n in names if ver(n) and "-flash" in n), key=ver, reverse=True)
    return (pros[:1] + flashes[:2]) or ["gemini-2.5-flash"]


def main():
    key_shape()
    global MODELS
    if MODELS == ["auto"]:
        MODELS[:] = pick_models()
    log("using: " + ", ".join(MODELS))
    tags = [t for a in sys.argv[1:] for t in a.split(",") if t]
    en = read_strings(RES / "values/strings.xml")
    en_pl = read_plurals(RES / "values/plurals.xml")
    for tag in tags:
        tag, d, kind, base_tag, name = by_tag(tag)
        if kind in ("source", "spelling"):
            log(f"{tag}: {kind}, nothing to ask"); continue
        folder = RES / d
        # Kept strings go back into the file as they were in it: ElementTree hands back &, < and > unescaped,
        # and writing those raw broke seven files (values-ar/strings.xml "Friends & Family", 2026-11-29).
        have = {k: xml_text(v) for k, v in read_strings(folder / "strings.xml").items()}
        def save(new, folder=folder, have=have):
            have.update(new)
            write_strings(folder / "strings.xml", list(en), have, note)
        state["save"] = save
        note = f"R28-24: {name} ({tag}). Made by tools/l10n/ai_translate.py; reviewed strings are kept on rerun."
        try:
            if kind == "full":
                gloss_path = ROOT / f"tools/l10n/glossary/{tag}.json"
                if gloss_path.exists():
                    gloss = json.loads(gloss_path.read_text(encoding="utf-8"))
                else:
                    gloss = glossary(tag, name)
                    gloss_path.parent.mkdir(parents=True, exist_ok=True)
                    gloss_path.write_text(json.dumps(gloss, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
                new = translate_full(tag, name, en, have, gloss)
            else:
                base = read_strings(RES / by_tag(base_tag)[1] / "strings.xml")
                bname = by_tag(base_tag)[4]
                new = (translate_variant if kind == "variant" else translate_translit)(tag, name, bname, en, base, have)
            have.update(new)
            if have:
                write_strings(folder / "strings.xml", list(en), have, note)
            if kind != "variant":
                pl = translate_plurals(tag, name, en_pl, {k: {q: xml_text(t) for q, t in v.items()} for k, v in read_plurals(folder / "plurals.xml").items()})
                if pl:
                    write_plurals(folder / "plurals.xml", pl, note)
            log(f"{tag}: {len(have)} strings written ({len(en)} in English)")
        except AllSpent as e:  # nothing more can be asked today: keep what is done and end the run now
            log(f"{tag}: stopped ({e}); what is done so far was written; the run ends here")
            if have:
                write_strings(folder / "strings.xml", list(en), have, note)
            break
        except Exception as e:  # quota or a broken answer: keep what is done, go on with the next language
            log(f"{tag}: stopped ({e}); what is done so far was written")
            if have:
                write_strings(folder / "strings.xml", list(en), have, note)


if __name__ == "__main__":
    main()
