/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout

/**
 * r62 item 28a: the screen under the full-screen player is kept (composition, scroll, website tabs, PageKeep WebViews)
 * but not placed, so it is not drawn and cannot take focus. The open player is opaque (black, or the docked watch
 * page), so nothing visible changes.
 *
 * r58's api36 logcat: while a downloaded video played, the home page (YumixCoverFlow → PosterImage) kept drawing
 * behind it — frames of 0.9–3.2 s on the main thread, which was most of the "slow seek". The decorative tickers were
 * already paused by PlayingNow.covered (r34); this stops the rest of the page's draw and layout passes.
 */
fun Modifier.notPlacedWhen(covered: Boolean): Modifier = if (!covered) this else layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    layout(p.width, p.height) { /* kept, not placed: not drawn, not focusable */ }
}
