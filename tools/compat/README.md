# Extension compatibility scan (r75 bundle parity)

An extension that works in its own app (CloudStream, Aniyomi, Mihon) must work in Yumeiro too. Extensions are
compiled against their app's classes and libraries and link to them at runtime, so a class or method the app ships
but Yumeiro doesn't (or that R8 renamed or removed in Yumeiro's minified release) breaks the extension with
`NoClassDefFoundError` / `NoSuchMethodError`. This scan finds those gaps before users do.

| File | Role |
|---|---|
| `dexrefs.py` | Reads the dex files in an APK / .cs3: classes a host defines, references a plugin makes. No dependencies. |
| `collect.py` | Downloads every extension the in-app market lists (`extensions` data branch: `index.json`, `sources.json`). |
| `linkscan.py` | Checks each plugin's references against the Yumeiro APK and, with `--ref`, the competitor APK. |
| `.github/workflows/compat-scan.yml` | Manual run: Yumeiro release × CloudStream, Aniyomi, Mihon latest releases. Report only. |

## Reading the report

- `yumeiro_only_refs` / `yumeiro_only_plugins`: resolved by the competitor, not by Yumeiro. **These are bugs to fix.**
- `broken_plugins`: every unresolved reference, including ones broken in the competitor too (the plugin's own
  problem, e.g. a library its app dropped).
- Android framework classes are assumed present; a member lookup that leaves both the host and the plugin
  (e.g. into an unknown library) is not counted.

## Running locally

```sh
python3 tools/compat/collect.py cloudstream /tmp/cs            # or aniyomi / mihon; --limit N for a quick check
python3 tools/compat/linkscan.py --host Yumeiro.apk --ref cloudstream.apk --index /tmp/cs/index.json --out cs.json
```

Scan a release (R8-minified) APK: a debug build keeps every class and hides R8 gaps.

## Fix pattern (what r75 did)

1. A library the competitor bundles and Yumeiro doesn't (e.g. Cronet, libarchive, image decoder): add the same
   free, licence-compatible library, keep its packages in `app/proguard-rules.pro`, add a NOTICE entry and a device
   test that loads it from the release build.
2. A competitor API Yumeiro stubs (e.g. Aniyomi `TorrentUtils`): implement it on Yumeiro's own engine, keeping the
   exact JVM signatures the extensions call (check with `dexrefs.py`).
3. App-internal classes of the competitor (CloudStream `CS3IPlayer`, `HomeViewModel`, subtitle API): shimming them
   is a redesign. Ask the owner first.

The r75 baseline (Yumeiro 2.7.2): CloudStream 864 plugins, 14 unresolved, 9 Yumeiro-only (Media3 + CloudStream
internals, Cronet, AesHelper, Guava); Aniyomi: `TorrentUtils.getTorrentInfo(String, String)` (3 plugins); Mihon: none.
See the session's BUNDLE_PARITY.md in the docs repository for the full list and what was fixed.
