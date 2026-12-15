# Yumeiro v2.8.0 — Pre-Release Architecture & Diagnostics Analysis

## 1. Diagnostic Log Analysis (`yumeiro-diagnostics-20261215-173742.txt`)

- **Cloudflare Challenges (`CloudflareBlockedException`)**: Observed on mirror domains (`entrepeliculasyseries.nz`, `uhdmovies.ceo`, `manhwa-latino.com`). Handled via built-in WebView fallback (`SystemWebActivity`).
- **Redirect Loops (`ProtocolException: Too many follow-up requests`)**: Detected on some video hosters (e.g. `pelisflixhd1.online`).
- **Source Timeouts (`SocketTimeoutException` / "Esta fuente ha tardado demasiado")**: Heavy scrapers (`DeTodoPeliculas`, `MonosChinos`) occasionally exceed limits during background collection. Mitigated by removing artificial long waits (`PREFERRED_WAIT_MS`) and allowing parallel fast collection.

---

## 2. Chimahon-Inspired Features & Architecture Adapted to Yumeiro

- **Complete Library Sorting Parity**: Implemented all 10 sorting modes (Alphabetical, Total Chapters, Last Read, Last Checked, Unread Count, Latest Chapter, Fetch Date, Date Added, Tracker Score, Random) for Manga, Anime, and Novels.
- **Vertical Continuous Reader Zoom & Fit-Width**: Added `webtoonFitWidth` setting in `MangaReaderPrefs` and toggle in settings sheet, paired with centered width scaling (`wrapContentWidth` + `fillMaxWidth`) to allow pinch-to-zoom and custom scaling without vertical clipping.
- **Yumix Long-Press Action Sheet**: Long-pressing any catalog item in Yumix opens `PosterActionsSheet` with the direct **"Ver ficha técnica y capítulos"** action button styled with Yumeiro's Material 3 glass tokens (`GlassFill`, `SpotifyGreen`, `yuRound`).
- **Instant Source Loading**: Removed blocking latency windows in `OnlineSession.kt` so video streams and source aggregation start instantly.

---

## 3. v2.8.0 Release Readiness

- **Version Bump**: `version.properties` updated to `VERSION_NAME=2.8.0` (`VERSION_CODE=45`).
- **Stability**: Clean compilation across all modules (`:app`, `:benchmark`, `:build-logic`).
