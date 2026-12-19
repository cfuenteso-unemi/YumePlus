/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.sources.UniversalAdd
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r54 item 33 (owner): "Add Website" — typing a movie website's address (emwbd.site) into Add anything
 * makes it a working source: its titles browse and search, a title opens, and a title plays in
 * Yumeiro's player. Removing it removes the source.
 *
 * Fail-before: on 0417eb7c Add anything answers "couldn't find an extension, repository, add-on or
 * server at that link". The file uses only names that exist on that commit (the website store is
 * reached by name) so the same test runs before and after. Skips only when the site itself can't be
 * reached from the machine.
 */
@RunWith(AndroidJUnit4::class)
class R54Item33WebsiteDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val tag = "MTDeviceTest"

    @Before fun grant() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        runCatching { ui.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS") }
        PlaybackDiagnostics.reset("")
    }

    private fun siteUp(): Boolean = runCatching {
        okhttp3.OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(25)).build()
            .newCall(okhttp3.Request.Builder().url(SITE).header("User-Agent", com.lagradost.cloudstream3.USER_AGENT).build())
            .execute().use { it.isSuccessful }
    }.getOrDefault(false)

    private fun websiteSources(): List<MainAPI> = ExtensionManager.providers().filter { it.sourcePlugin.orEmpty().startsWith("yumeiro-bridge:website:") }

    /** WebsiteSources.remove, by name, so this file also builds on the commit before item 33. */
    private fun removeSite(base: String) {
        val c = Class.forName("dev.asfakul.yumeiro.sources.websites.WebsiteSources")
        c.getMethod("remove", android.content.Context::class.java, String::class.java).invoke(c.getField("INSTANCE").get(null), ctx, base)
    }

    @Test fun addWebsiteBrowseSearchOpenPlayRemove() {
        assumeTrue("$SITE is unreachable from this machine", siteUp())
        rule.waitForIdle()
        dev.asfakul.yumeiro.online.OnboardingGate.release()
        ExtensionManager.start(ctx)

        // 1. Add anything with the bare address, as a user types it.
        val added = runBlocking { UniversalAdd.add(ctx, "emwbd.site") }
        Log.i(tag, "item33 add: ${added.getOrNull()?.kind} ${added.getOrNull()?.message} ${added.exceptionOrNull()?.message}")
        assertTrue("Add anything did not add emwbd.site: ${added.exceptionOrNull()?.message}", added.getOrNull()?.kind?.name == "WEBSITE")
        var api: MainAPI? = null
        rule.waitUntil(30_000) { api = websiteSources().firstOrNull { it.mainUrl.contains("emwbd.site") }; api != null }
        val site = api!!
        Log.i(tag, "item33 source: ${site.name} ${site.mainUrl} rows=${site.mainPage.map { it.name }}")

        // 2. Browse: the source's home rows have titles. 3. Search finds titles.
        val rows = runBlocking { OnlineRepository.home(site, force = true) }
        val items = rows.flatMap { it.items }
        Log.i(tag, "item33 rows: ${rows.map { "${it.title}=${it.items.size}" }}")
        assertTrue("no titles on the website's home rows: ${rows.map { it.title }}", items.size >= 4)
        val found = runBlocking { OnlineRepository.searchPage(site, "2026", 1) }
        Log.i(tag, "item33 search '2026': ${found.size} ${found.take(3).map { it.name }}")
        assertTrue("search found nothing", found.isNotEmpty())

        // 4. Open + play: a title reaches its first frame in Yumeiro's player (first rows' titles, up to 4).
        val tried = ArrayList<String>()
        var played = false
        for (item in items.distinctBy { it.url }.take(4)) {
            val detail = runCatching { runBlocking { OnlineRepository.load(site, item.url, force = true) } }
                .onFailure { tried += "${item.name}: load ${it.javaClass.simpleName} ${it.message?.take(80)}" }.getOrNull() ?: continue
            PlaybackDiagnostics.reset("")
            val at = android.os.SystemClock.elapsedRealtime()
            rule.runOnUiThread { OnlineSession.play(ctx, detail) }
            played = waitFirstFrame()
            val st = OnlineSession.state.value
            tried += "${item.name}: eps=${detail.episodes.values.sumOf { it.size }} firstFrame=$played in ${android.os.SystemClock.elapsedRealtime() - at}ms phase=${st?.phase} links=${st?.links?.size} " +
                "msg=${st?.message?.take(80)} uri=${PlaybackDiagnostics.state.value.uri.take(80)}"
            Log.i(tag, "item33 try: ${tried.last()}")
            if (played) break
        }
        assertTrue("no title of the website reached its first frame:\n" + tried.joinToString("\n"), played)
        rule.runOnUiThread { runCatching { OnlineSession.end() } }

        // 5. Remove: the source is gone.
        removeSite(site.mainUrl)
        rule.waitUntil(15_000) { websiteSources().none { it.mainUrl == site.mainUrl } }
        Log.i(tag, "item33 removed: ${site.name}")
    }

    private fun waitFirstFrame(): Boolean {
        val stamp = java.util.concurrent.atomic.AtomicBoolean(false)
        val watcher = Thread {
            while (!Thread.currentThread().isInterrupted) {
                if (PlaybackDiagnostics.state.value.firstFrame) { stamp.set(true); break }
                try { Thread.sleep(5) } catch (_: InterruptedException) { break }
            }
        }.apply { isDaemon = true; start() }
        val deadline = android.os.SystemClock.elapsedRealtime() + 150_000
        while (android.os.SystemClock.elapsedRealtime() < deadline && !stamp.get()) {
            if (OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED) break
            rule.waitForIdle()
            android.os.SystemClock.sleep(100)
        }
        watcher.interrupt()
        return stamp.get()
    }

    private companion object {
        const val SITE = "https://www.emwbd.site/"
    }
}
