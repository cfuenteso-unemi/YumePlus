/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r73 item 51 (StreamLah #36): the player's Mute button (for Live TV adverts). Pressed, the sound goes off and the
 * button shows Unmute; it stays muted through the next episode or channel until it is pressed again (not across a
 * restart of the app). The player's volume is the only thing changed, so the sleep timer's fade keeps working: while
 * muted its volume steps are held at 0. Main thread.
 */
object PlayerMute {
    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on.asStateFlow()

    /** The volume to give the player for a wanted [v] (the sleep timer's fade, or 1). Pure. */
    fun volumeFor(v: Float, muted: Boolean = _on.value): Float = if (muted) 0f else v

    fun set(muted: Boolean, player: Player?) {
        _on.value = muted
        runCatching { player?.volume = if (muted) 0f else VideoSleepTimer.wantedVolume() }
    }

    fun toggle(player: Player?) = set(!_on.value, player)

    /** A player that starts a new video (next episode, another channel) keeps the mute. */
    fun applyTo(player: Player) { if (_on.value) runCatching { player.volume = 0f } }

    /** Tests only. */
    internal fun resetForTest() { _on.value = false }
}
