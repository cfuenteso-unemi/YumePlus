/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/** Which rows of the online-video settings to show (FINAL-47: each part lives on its own page). */
enum class OnlinePart { ADULT, SKIP, SUBTITLES, TMDB }

/**
 * 18+ content (Settings → Profiles, it is per profile), intro skip and subtitle search (both on
 * Settings → Subtitles & intros) and the TMDB key (Settings → Title pages). One composable so the dialogs and state
 * stay in one place.
 */
@Composable
fun OnlineSettingsCard(part: OnlinePart) {
    val context = LocalContext.current
    remember { OnlineSettings.init(context); true }
    val adult by OnlineSettings.adult.collectAsState()
    val skip by OnlineSettings.skipIntro.collectAsState()
    val auto by OnlineSettings.autoSkip.collectAsState()
    val lang by OnlineSettings.subtitleLang.collectAsState()
    val osKey by OnlineSettings.openSubtitlesKey.collectAsState()
    val subdlKey by OnlineSettings.subdlKey.collectAsState()
    val subsourceKey by OnlineSettings.subsourceKey.collectAsState()
    val tmdbKey by OnlineSettings.tmdbKey.collectAsState()
    var confirmAdult by remember { mutableStateOf(false) }
    var adultMainCheck by remember { mutableStateOf(false) }
    // PR-1: with the main profile locked, another profile turns 18+ on only after the main profile's lock.
    if (adultMainCheck) (context as? android.app.Activity)?.let { act ->
        dev.asfakul.yumeiro.profiles.Profiles.find(context, dev.asfakul.yumeiro.profiles.Profiles.DEFAULT)?.let { main ->
            dev.asfakul.yumeiro.ui.screens.profiles.UnlockProfileDialog(act, main, title = "${main.name}'s lock is needed for 18+",
                onDismiss = { adultMainCheck = false }, onUnlocked = { adultMainCheck = false; confirmAdult = true })
        }
    }
    var edit by remember { mutableStateOf<String?>(null) }

    if (confirmAdult) TsukiDialog(
        tone = dev.asfakul.yumeiro.ui.components.DialogTone.WARNING,
        onDismissRequest = { confirmAdult = false },
        title = { Text(stringResource(R.string.show_18_content)) },
        text = { Text(stringResource(R.string.adult_extensions_and_titles_will_appear)) },
        confirmButton = { TextButton(onClick = { OnlineSettings.setAdult(context, true); confirmAdult = false }, modifier = Modifier.testTag("adult_confirm")) { Text(stringResource(R.string.im_18_or_older)) } },
        dismissButton = { TextButton(onClick = { confirmAdult = false }) { Text(stringResource(R.string.cancel)) } },
    )

    // B19: the SubDL key is checked with SubDL before it's saved (same form as the Tracking page).
    if (edit == "subdl") SubDlKeyDialog(onDismiss = { edit = null }) { edit = null }
    // R28 item 51: the default subtitle language is picked from every language (search or by country), not typed as a code.
    if (edit == "lang") dev.asfakul.yumeiro.ui.components.LanguagePickerDialog(
        title = tr(R.string.subtitle_search_language, "Subtitle search language"), selected = lang, onDismiss = { edit = null },
    ) { code -> OnlineSettings.setSubtitleLang(context, code); edit = null }
    edit?.takeIf { it != "subdl" && it != "lang" }?.let { which ->
        var text by remember(which) { mutableStateOf(when (which) { "os" -> osKey; "subdl" -> subdlKey; "subsource" -> subsourceKey; "tmdb" -> tmdbKey; else -> lang }) }
        // r75: a TMDB key is saved only in a form TMDB issues (blank = Yumeiro Cloud's shared key again).
        val wrongTmdb = which == "tmdb" && text.isNotBlank() && !dev.asfakul.yumeiro.network.TmdbKey.valid(text.trim())
        TsukiDialog(
            onDismissRequest = { edit = null },
            title = { Text(when (which) { "os" -> tr(R.string.opensubtitles_api_key, "OpenSubtitles API key"); "subdl" -> tr(R.string.subdl_api_key, "SubDL API key"); "subsource" -> tr(R.string.subsource_api_key, "SubSource API key"); "tmdb" -> tr(R.string.tmdb_api_key, "TMDB API key"); else -> tr(R.string.subtitle_language, "Subtitle language") }) },
            text = {
                Column {
                    Text(when (which) {
                        "os" -> tr(R.string.free_key_sign_up_at_opensubtitles, "Free key: sign up at opensubtitles.com, open Consumers, create one and paste its API key. Used only to search subtitles.")
                        "subdl" -> tr(R.string.free_key_sign_in_at_subdl, "Free key: sign in at subdl.com, open your account panel and copy the API key. Used only to search and download subtitles.")
                        "subsource" -> tr(R.string.free_key_sign_in_at_subsource, "Free key: sign in at subsource.net, open your profile and create an API key. Used only to search and download subtitles.")
                        "tmdb" -> tr(R.string.tmdb_api_key_hint, "Optional. Free key: sign in at themoviedb.org, open Settings → API and copy the API key (v3) or the read access token. With it, titles and Nuvio sources ask TMDB with your key instead of YumePlus Cloud's shared one. Leave empty to use the shared key.")
                        else -> tr(R.string.two_letter_code_e_g_en, "Two-letter code, e.g. en, bn, hi, es, ar (pt-br for Brazilian Portuguese).")
                    }, color = TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(text, { text = it }, singleLine = true, isError = wrongTmdb, modifier = Modifier.fillMaxWidth().testTag("setting_key_field"))
                    if (wrongTmdb) Text(tr(R.string.tmdb_api_key_wrong, "This doesn't look like a TMDB key: the API key has 32 letters and digits, the token starts with eyJ."),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).testTag("setting_key_error"))
                }
            },
            confirmButton = {
                TextButton(enabled = !wrongTmdb, onClick = {
                    when (which) {
                        "os" -> OnlineSettings.setOpenSubtitlesKey(context, text)
                        "subdl" -> OnlineSettings.setSubdlKey(context, text)
                        "subsource" -> OnlineSettings.setSubsourceKey(context, text)
                        "tmdb" -> OnlineSettings.setTmdbKey(context, text)
                        else -> OnlineSettings.setSubtitleLang(context, text.trim().lowercase().take(5).ifBlank { "en" })
                    }
                    edit = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { edit = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    SettingsCard {
        when (part) {
            OnlinePart.ADULT -> {
                SettingsToggleRow(tr(R.string.show_18_content_2, "Show 18+ content"), tr(R.string.adult_extensions_and_titles_for_the, "Adult extensions and titles, for the profile you are using. Off by default."), adult, { on ->
                    if (!on) OnlineSettings.setAdult(context, false)
                    else if (dev.asfakul.yumeiro.profiles.Profiles.needsMainUnlock(context)) adultMainCheck = true
                    else confirmAdult = true
                }, "setting_adult")
                if (adult) {
                    val priv by OnlineSettings.adultPrivate.collectAsState()
                    SettingsToggleRow(tr(R.string.keep_18_activity_private, "Keep 18+ activity private"), "18+ titles you watch are saved quietly: they never show in Home, feeds, suggestions or Continue watching. Find them with search", priv,
                        { OnlineSettings.setAdultPrivate(context, it) }, "setting_adult_private")
                }
            }
            OnlinePart.SKIP -> {
                SettingsToggleRow(tr(R.string.skip_intros_outros, "Skip intros & outros"), tr(R.string.community_times_aniskip_for_anime_introdb_2, "Community times: AniSkip for anime, IntroDB for shows and movies. Off: intros play and no button shows"), skip, { OnlineSettings.setSkipIntro(context, it) }, "setting_skip_intro")
                // r48 item 12: the player's quick-skip button (for titles with no community times).
                val quick by OnlineSettings.quickSkipSec.collectAsState()
                Text(tr(R.string.quick_skip_length, "Quick skip button"), color = TextPrimary, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                Text(tr(R.string.quick_skip_length_hint, "When no intro times are known, the player offers a button that jumps ahead this far."), color = TextTertiary, fontSize = 12.sp)
                SecondsChoice(quick, OnlineSettings.QUICK_SKIP_CHOICES, 5, 600, "setting_quick_skip",
                    label = { tr(R.string.quick_skip_seconds, "+%1\$d s", it) }) { OnlineSettings.setQuickSkip(context, it) } // r50 item 12: any length (42 s, 85 s, …)
                if (skip) SettingsToggleRow(tr(R.string.skip_automatically, "Skip automatically"), if (auto) tr(R.string.jumps_past_them_by_itself_same, "Jumps past them by itself (same as Skip intros in the player)") else tr(R.string.shows_a_skip_button_instead, "Shows a Skip button instead"), auto, { OnlineSettings.setAutoSkip(context, it) }, "setting_auto_skip")
            }
            OnlinePart.SUBTITLES -> {
                ValueRow(tr(R.string.subtitle_search_language, "Subtitle search language"), dev.asfakul.yumeiro.l10n.WorldLanguages.name(lang), "setting_subtitle_lang") { edit = "lang" }
                Text(stringResource(R.string.subtitle_sites_all_free_use_any), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                ValueRow(tr(R.string.opensubtitles_api_key, "OpenSubtitles API key"), when { osKey.isNotBlank() -> tr(R.string.your_key, "Your key"); dev.asfakul.yumeiro.online.subtitles.OpenSubtitles.builtIn -> tr(R.string.built_in, "Built-in"); else -> tr(R.string.not_set, "Not set") }) { edit = "os" }
                ValueRow(tr(R.string.subdl_api_key_title, "SubDL API key"), if (subdlKey.isBlank()) tr(R.string.not_set, "Not set") else dev.asfakul.yumeiro.online.subtitles.SubDL.account() ?: tr(R.string.set, "Set")) { edit = "subdl" }
                ValueRow(tr(R.string.subsource_api_key, "SubSource API key"), if (subsourceKey.isBlank()) tr(R.string.not_set, "Not set") else tr(R.string.set, "Set")) { edit = "subsource" }
            }
            OnlinePart.TMDB -> {
                ValueRow(tr(R.string.tmdb_api_key, "TMDB API key"), if (tmdbKey.isBlank()) tr(R.string.tmdb_shared_key, "YumePlus Cloud (shared)") else tr(R.string.your_key, "Your key"), "setting_tmdb_key") { edit = "tmdb" }
                Text(tr(R.string.tmdb_api_key_note, "Optional. Your own free key keeps titles loading when the shared key is busy."), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun ValueRow(title: String, value: String, tag: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 15.sp)
            Text(value, color = TextTertiary, fontSize = 12.sp)
        }
        TextButton(onClick = onClick) { Text(stringResource(R.string.change)) }
    }
}
