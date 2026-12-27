# libmpv (mpv-android-lib)

Yumeiro bundles **mpv-android-lib** (`io.github.abdallahmehiz:mpv-android-lib` 0.2.2,
https://github.com/abdallahmehiz/mpv-android-lib) as its second playback engine.

- Wrapper (Kotlin/Java): MIT.
- Native libraries (libmpv with FFmpeg, libass, FreeType, HarfBuzz, libplacebo): GPL builds, distributed with Yumeiro
  under GPL-3.0 (full text: `/LICENSE`). Sources: https://github.com/mpv-player/mpv, https://ffmpeg.org,
  https://github.com/libass/libass, https://freetype.org, https://github.com/harfbuzz/harfbuzz and the build scripts in
  the mpv-android-lib repository.

## Modification

`libmpv.so` (every ABI) is changed at build time by `build-logic/.../LibmpvHarfbuzzFix.kt`: the string
`hb_version_atleast` that FreeType's autofitter passes to `dlsym(RTLD_DEFAULT, …)` (in `.rodata`) is renamed to
`yu_hb_disabled_r70` (same length). FreeType then never loads another HarfBuzz at run time; on Android 7 it used to pick
up the platform's private libharfbuzz_ng and crash. No other byte changes. Applied on every build from the upstream
artifact; no modified binary is stored in git.
