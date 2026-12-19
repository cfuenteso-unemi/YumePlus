/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.player.PlaybackTimings
import dev.asfakul.yumeiro.player.SpinnerRule
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import kotlinx.coroutines.delay

/**
 * The player's loading circle (same look as before). r62 item 28a: a saved file is usually back within a few hundred
 * ms, so its circle only shows when it is not ([SpinnerRule]); a jump in a downloaded video does not flash "loading".
 * What the person saw is reported to [PlaybackTimings].
 */
@Composable
internal fun BufferingCircle(buffering: Boolean, network: Boolean, key: Any, modifier: Modifier = Modifier) {
    var up by remember(key) { mutableStateOf(false) }
    LaunchedEffect(buffering, key) {
        if (buffering) { delay(SpinnerRule.delayMs(network)); up = true } else up = false
    }
    LaunchedEffect(up) { PlaybackTimings.spinner(up) }
    if (up && buffering) {
        CircularProgressIndicator(modifier = modifier.size(54.dp).testTag("video_buffering"), color = SpotifyGreen, strokeWidth = 3.dp)
    }
}
