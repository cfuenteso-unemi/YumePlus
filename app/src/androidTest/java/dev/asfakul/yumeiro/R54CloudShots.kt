/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.asfakul.yumeiro.ui.screens.downloads.CloudPick
import dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt
import dev.asfakul.yumeiro.ui.theme.ThemeMode
import dev.asfakul.yumeiro.ui.theme.ThemeSettings

/**
 * r54 (root + media_designer, 17 Dec): the six YTG Cloud marketing shots, taken by R54CloudLiveDeviceTest while the
 * real account is signed in. Tsuki Night, names r54m_phone_tsukinight_<name>, the same steps as
 * R54MarketingShotsDeviceTest (branch claude-opus-5.5-r54-shots). Best effort: a missed screen is logged, never thrown.
 */
internal class R54CloudShots(private val rule: AndroidComposeTestRule<*, *>, private val ctx: Context, private val log: (String) -> Unit) {
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitTag(tag: String, ms: Long) = runCatching { rule.waitUntil(ms) { has(tag) } }.isSuccess
    private fun pause(ms: Long) { val until = SystemClock.uptimeMillis() + ms; runCatching { rule.waitUntil(ms + 5_000) { SystemClock.uptimeMillis() > until } } }
    private fun back() { FirstRun.shell("input keyevent 4"); pause(1_000) }
    private fun tap(t: String) { FirstRun.clickTag(rule, t); pause(1_500) }
    private fun leaveTo(tag: String) = repeat(4) { if (!has(tag)) back() }
    private fun scrollShow(tag: String) { FirstRun.scrollTo(rule, tag); runCatching { rule.onAllNodesWithTag(tag, true)[0].performScrollTo() }; pause(1_200) }
    private fun open(text: String) = runCatching { rule.onAllNodesWithText(text, useUnmergedTree = true)[0].performClick() }.also { pause(2_500) }

    private fun snap(name: String, shows: Boolean) {
        rule.waitForIdle()
        FirstRun.shot("r54m_phone_tsukinight_$name")
        log("R54M_SHOT phone_tsukinight_$name ${if (shows) "ok" else "missing"}")
    }

    private fun step(name: String, block: () -> Unit) = runCatching(block).onFailure {
        log("R54M_SHOT phone_tsukinight_$name error ${it.javaClass.simpleName}: ${it.message?.take(200)}")
    }

    private fun settingsCat(cat: String) {
        if (!has("settings_home")) { FirstRun.clickTag(rule, "nav_tab_settings"); waitTag("settings_home", 15_000) }
        FirstRun.scrollTo(rule, "settings_cat_$cat"); FirstRun.tapVisible(rule, "settings_cat_$cat"); pause(2_000)
    }

    fun all() {
        val before = ThemeSettings.mode.value
        FirstRun.shell("cmd uimode night yes")
        rule.runOnUiThread { ThemeSettings.setMode(ctx, ThemeMode.DARK) }
        FirstRun.toTabs(rule, 120_000)
        FirstRun.dismissPrompts(rule)
        try {
            cloud()
            step("telegram_accounts") {
                settingsCat("telegram"); pause(2_500)
                if (has("tg_accounts")) scrollShow("tg_accounts")
                snap("telegram_accounts", has("tg_accounts"))
                leaveTo("settings_home")
            }
            step("download_ytg_cloud") { popup() }
        } finally {
            rule.runOnUiThread { DownloadPrompt.dismiss(); ThemeSettings.setMode(ctx, before) }
            FirstRun.shell("cmd uimode night no")
        }
    }

    private fun cloud() = step("cloud") {
        settingsCat("ytg_cloud")
        if (!waitTag("ytg_cloud", 15_000)) { rule.runOnUiThread { dev.asfakul.yumeiro.cloud.CloudNav.openSettings() }; waitTag("ytg_cloud", 15_000) }
        pause(1_500)
        if (has("cloud_tab_settings")) tap("cloud_tab_settings")
        snap("cloud_settings", has("cloud_settings"))
        tap("cloud_tab_files")
        if (has("cloud_files")) open("Anime")
        snap("cloud_folders", has("cloud_files"))
        open("Solo Leveling")
        snap("cloud_files", has("cloud_files"))
        tap("cloud_tab_insights")
        snap("cloud_insights", has("cloud_insights"))
        leaveTo("settings_home")
    }

    /** The download popup for a Solo Leveling episode with YTG Cloud picked and its folder fields shown; nothing starts. */
    private fun popup() {
        val r = DownloadPrompt.Request(
            type = DownloadPrompt.Type.EPISODES, title = "Solo Leveling", what = "Episode 1", count = 1, folder = "Solo Leveling",
            quality = "1080p", sizeBytes = 1_420L * 1024 * 1024, defaultKeep = false, alwaysAsk = true, facts = listOf("Sub", "HiAnime"),
            start = { "shot only" },
        )
        rule.runOnUiThread { DownloadPrompt.ask(ctx, r) }
        runCatching { rule.waitUntil(15_000) { has("download_mode_cloud") } }
        scrollShow("download_mode_cloud")
        if (has("download_mode_cloud")) {
            tap("download_mode_cloud")
            rule.runOnUiThread { CloudPick.update { copy(folder = "Anime/Solo Leveling") } }
            pause(1_500)
            scrollShow("download_cloud_fields")
        }
        snap("download_ytg_cloud", has("download_cloud_fields"))
        rule.runOnUiThread { DownloadPrompt.dismiss(); CloudPick.update { copy(on = false) } }
        Log.i("YuCloudLive", "R54M popup dismissed, nothing queued")
    }
}
