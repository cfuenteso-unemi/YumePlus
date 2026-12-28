/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.ThumbUpOffAlt
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.intel.Interest
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * 22-Dec item 58 (manga and novels): the title page's Interested / Not interested entry for books, where a cover's
 * long press already means Save. The same rows and Undo as the video title page; the label says the current choice.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun InterestEntry(t: InterestTarget, tag: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val snap by Interest.state.collectAsState()
    remember(t.key) { Interest.snapshot(context) }
    val state = snap.mark(t.kind, t.key)?.state
    var open by remember { mutableStateOf(false) }
    val label = when (state) {
        Interest.State.INTERESTED -> tr(R.string.fb_interested, "Interested")
        Interest.State.NOT_INTERESTED -> tr(R.string.fb_not_interested, "Not interested")
        null -> tr(R.string.fb_interested, "Interested") + " / " + tr(R.string.fb_not_interested, "Not interested")
    }
    dev.asfakul.yumeiro.ui.components.GlassOutlinedButton(
        onClick = { open = true }, shape = yuRound(20), contentPadding = PaddingValues(horizontal = 14.dp),
        modifier = modifier.testTag(tag),
    ) {
        Icon(
            when (state) { Interest.State.NOT_INTERESTED -> Icons.Default.VisibilityOff; Interest.State.INTERESTED -> Icons.Default.ThumbUp; null -> Icons.Default.ThumbUpOffAlt },
            null, tint = if (state == Interest.State.INTERESTED) SpotifyGreen else TextPrimary,
        )
        Spacer(Modifier.width(8.dp))
        Text(label, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (open) dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = { open = false }) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).testTag(tag + "_sheet")) {
            Text(t.title.replace('\n', ' '), color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            InterestRows(t) { open = false }
        }
    }
}
