/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.tracking

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.tracking.MangaBaka
import dev.asfakul.yumeiro.tracking.MangaBakaApi
import dev.asfakul.yumeiro.tracking.MangaBakaRules
import dev.asfakul.yumeiro.tracking.TrackerLists
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * r75 Q1: MangaBaka's own fields in the tracking sheet: score (in the person's steps), volumes, start and finish
 * dates. They are read from the entry and sent only when changed here ([MangaBakaRules.Extra]); [onChange] gets null
 * when nothing differs (or a typed date is not a date).
 */
@Composable
internal fun MangaBakaExtras(seriesId: String, entry: TrackerLists.Entry?, onChange: (MangaBakaRules.Extra?) -> Unit) {
    val context = LocalContext.current
    var base by remember(seriesId, entry) { mutableStateOf<MangaBakaRules.Entry?>(null) }
    LaunchedEffect(seriesId, entry) {
        base = try {
            withContext(Dispatchers.IO) { MangaBakaApi.entry(context, NetworkClient.get(context), seriesId) }
        } catch (c: CancellationException) { throw c } catch (_: Exception) { null }
    }
    val b = base
    val steps = MangaBaka.steps()
    var score by remember(b) { mutableIntStateOf(b?.rating ?: 0) }
    var volume by remember(b) { mutableIntStateOf(b?.volume?.toInt() ?: 0) }
    var start by remember(b) { mutableStateOf(b?.start.orEmpty()) }
    var finish by remember(b) { mutableStateOf(b?.finish.orEmpty()) }
    fun report() {
        val s = MangaBakaRules.dateOrBlank(start); val f = MangaBakaRules.dateOrBlank(finish)
        if (s == null || f == null) { onChange(null); return }
        val x = MangaBakaRules.Extra(
            volume = volume.takeIf { it != (b?.volume?.toInt() ?: 0) },
            rating = score.takeIf { it != (b?.rating ?: 0) },
            start = s.takeIf { it != b?.start.orEmpty() },
            finish = f.takeIf { it != b?.finish.orEmpty() },
        )
        onChange(x.takeIf { it != MangaBakaRules.Extra() })
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.mb_score, "Score"), color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(if (score > 0) "$score / 100" else tr(R.string.mb_no_score, "No score"), color = TextPrimary, fontSize = 13.sp, modifier = Modifier.testTag("mb_score_value"))
        }
        Slider(
            value = score.toFloat(), onValueChange = { score = MangaBakaRules.snapScore(it.toInt(), steps); report() },
            valueRange = 0f..100f, steps = (100 / steps - 1).coerceAtLeast(0),
            colors = SliderDefaults.colors(thumbColor = SpotifyGreen, activeTrackColor = SpotifyGreen),
            modifier = Modifier.fillMaxWidth().testTag("mb_score"),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.mb_volumes, "Volumes"), color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = { volume = (volume - 1).coerceAtLeast(0); report() }, enabled = volume > 0, modifier = Modifier.testTag("mb_vol_minus")) {
                Icon(Icons.Default.Remove, "−", tint = TextPrimary)
            }
            Text(volume.toString(), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.testTag("mb_volume"))
            IconButton(onClick = { volume = (volume + 1).coerceAtMost(9999); report() }, modifier = Modifier.testTag("mb_vol_plus")) {
                Icon(Icons.Default.Add, "+", tint = TextPrimary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateField(tr(R.string.mb_start, "Started"), start, "mb_start", Modifier.weight(1f)) { start = it; report() }
            DateField(tr(R.string.mb_finish, "Finished"), finish, "mb_finish", Modifier.weight(1f)) { finish = it; report() }
        }
    }
}

@Composable
private fun DateField(label: String, value: String, tag: String, modifier: Modifier, onValue: (String) -> Unit) {
    val bad = MangaBakaRules.dateOrBlank(value) == null
    OutlinedTextField(
        value = value, onValueChange = { onValue(it.filter { c -> c.isDigit() || c == '-' }.take(10)) }, singleLine = true, isError = bad,
        label = { Text(label) }, placeholder = { Text(tr(R.string.mb_date_hint, "YYYY-MM-DD"), color = TextTertiary) },
        modifier = modifier.testTag(tag),
    )
}
