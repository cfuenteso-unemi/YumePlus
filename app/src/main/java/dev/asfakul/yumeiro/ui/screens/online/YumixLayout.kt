/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r48 item 4 (regression since 2.5.0): long-pressing the logo opened Home customization; when Yumix became the home
 * page (r31) the old Home screen and its "Customize home" sheet went away, and nothing replaced them. Yumix's own
 * sections can now be turned on or off from the logo (long press, or the TV Menu key on it).
 * The cover flow (hero) always stays: the page would otherwise open on nothing.
 */
object YumixLayout {
    private const val PREFS = "yumix_layout"
    private const val KEY = "hidden_v1"
    private val _hidden = MutableStateFlow<Set<String>>(emptySet())
    val hidden: StateFlow<Set<String>> = _hidden.asStateFlow()
    @Volatile private var loaded = false

    /** Asks from the top bar (long press on the logo); the Yumix page shows the sheet. */
    val asks = MutableStateFlow(0)
    fun ask() { asks.value = asks.value + 1 }

    /** Switchable sections in page order: key to label. */
    val sections get() = listOf(
        "deck" to tr(R.string.yumix_section_cards, "Yumix cards"),
        "continue" to tr(R.string.continue_watching, "Continue watching"),
        "latest" to tr(R.string.latest_episodes, "Latest episodes"),
        "upcoming" to tr(R.string.coming_up, "Coming up"),
        "for_you" to tr(R.string.for_you_2, "For you"),
        "picks" to tr(R.string.fresh_from_your_sources, "Fresh from your sources"),
        "discover" to tr(R.string.discover, "Discover"),
        "mylist" to tr(R.string.my_list, "My List"),
        "favorites" to tr(R.string.favorites, "Favorites"),
        "shelves" to tr(R.string.yumix_section_shelves, "Shelves from your extensions"),
        "youtube" to tr(R.string.youtube, "YouTube"),
        "ytmusic" to tr(R.string.youtube_music, "YouTube Music"),
        "explore" to tr(R.string.yumix_section_explore, "More to explore"),
    )

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        _hidden.value = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty().toSet()
    }

    fun toggle(c: Context, key: String) {
        load(c)
        val next = if (key in _hidden.value) _hidden.value - key else _hidden.value + key
        _hidden.value = next
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, next).apply()
    }

    /** Pure → unit tested. */
    fun shows(hidden: Set<String>, key: String): Boolean = key !in hidden

    internal fun resetForTests() { _hidden.value = emptySet(); loaded = false; asks.value = 0 }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun YumixCustomizeSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    remember(context) { YumixLayout.load(context); 0 }
    val hidden by YumixLayout.hidden.collectAsState()
    val p = LocalMtPalette.current
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 16.dp).testTag("yumix_customize_sheet"),
        ) {
            Text(tr(R.string.customize_home, "Customize home"), style = dev.asfakul.yumeiro.ui.theme.SectionTitleStyle, color = p.textPrimary)
            Text(
                tr(R.string.yumix_customize_hint, "Turn sections on or off. Long-press the YumePlus logo to come back here."),
                style = MaterialTheme.typography.bodySmall, color = p.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            YumixLayout.sections.forEach { (key, label) ->
                val on = YumixLayout.shows(hidden, key)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(yuRound(12))
                        .clickable(role = Role.Switch) { YumixLayout.toggle(context, key) }
                        .testTag("yumix_customize_$key").padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, style = MaterialTheme.typography.bodyLarge, color = p.textPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = on, onCheckedChange = { YumixLayout.toggle(context, key) }, colors = dev.asfakul.yumeiro.ui.theme.yumeSwitchColors())
                }
            }
        }
    }
}
