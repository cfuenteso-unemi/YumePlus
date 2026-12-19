/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

/**
 * r62 item 28a: how long the player waits in BUFFERING before its loading circle shows. A saved file is read from
 * the device: a jump is normally back in well under half a second, and a circle flashing for 200 ms reads as
 * "still loading" (owner's words). A stream shows it at once, as before: there a wait is real and worth showing.
 */
object SpinnerRule {
    const val LOCAL_DELAY_MS = 450L

    fun delayMs(network: Boolean): Long = if (network) 0L else LOCAL_DELAY_MS
}
