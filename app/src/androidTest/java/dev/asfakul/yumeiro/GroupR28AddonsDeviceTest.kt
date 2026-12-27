/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.BackgroundUpdates
import dev.asfakul.yumeiro.sources.novel.NovelSources
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * R28 items 43 and 44, through the real app with a real (local) novel plugin repository:
 *  43) a plugin installed at 1.0.0 whose repository now lists 1.0.1 is updated by the app's own background check
 *      (the one that runs when the app comes to the front). Before, only CloudStream extensions ever updated.
 *  44) Settings search finds "Update add-ons automatically" and opens the Add-ons & libraries page; the plugin is
 *      listed there with its version; Roll back puts 1.0.0 back (code and version) and turns its automatic updates
 *      off; Check finds 1.0.2 and its Update button installs it; Delete removes it.
 * Log tag YuR28Addons; one line `GR28_ADDONS <check> PASS|FAIL` per check and `GR28_ADDONS_RESULT`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28AddonsDeviceTest {
    // Fixtures are served from MockWebServer on 127.0.0.1, which plugin / script requests otherwise refuse.
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(s: String) = Log.i("YuR28Addons", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun tap(tag: String) {
        runCatching { rule.onAllNodesWithTag(tag, true).onFirst().performScrollTo() }
        rule.waitForIdle(); FirstRun.tapVisible(rule, tag); rule.waitForIdle()
    }
    private fun until(ms: Long, cond: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(cond).getOrDefault(false) }; true }.getOrDefault(false)

    private lateinit var server: MockWebServer
    private lateinit var base: String
    @Volatile private var offered = "1.0.0"
    private val failed = ArrayList<String>()
    private fun check(name: String, ok: Boolean, detail: String = "") {
        log("GR28_ADDONS $name ${if (ok) "PASS" else "FAIL"} $detail")
        if (!ok) { failed += name; FirstRun.shot("gr28addons_fail_$name") }
    }

    private val id = "yuaddon_novel"
    private fun code(v: String) = "// YuAddon $v\nexports.default = { id: '$id', name: 'YuAddon Novel', version: '$v' };\n"
    private fun installedVersion() = NovelSources.plugin(id)?.version
    private fun codeText() = File(File(ctx.filesDir, "novel"), "$id.js").takeIf { it.isFile }?.readText()
    private val repo get() = "$base/plugins.min.json"

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                val v = offered
                val body = when {
                    path.endsWith("plugins.min.json") ->
                        """[{"id":"$id","name":"YuAddon Novel","site":"https://yuaddon.invalid","lang":"English","version":"$v","url":"$base/yuaddon-$v.js","iconUrl":""}]"""
                    path.startsWith("/yuaddon-") -> code(path.removePrefix("/yuaddon-").removeSuffix(".js"))
                    else -> return MockResponse.Builder().code(404).build()
                }
                return MockResponse.Builder().code(200).addHeader("Content-Type", if (path.endsWith(".json")) "application/json" else "application/javascript").body(body).build()
            }
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        FirstRun.toTabs(rule)
        NovelSources.ensureLoaded(ctx)
        runCatching { NovelSources.uninstall(ctx, id) }
    }

    @After fun tearDown() {
        runCatching { NovelSources.uninstall(ctx, id) }
        runCatching { NovelSources.removeRepo(ctx, repo) }
        runCatching { server.close() }
    }

    private fun tagStartingWith(prefix: String): String? = rule.onAllNodes(SemanticsMatcher("tag starts with $prefix") { n ->
        n.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }, true).fetchSemanticsNodes().firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.TestTag) }

    @Test fun updatesRollbackAndThePage() {
        // A plugin at 1.0.0 from a real repository.
        offered = "1.0.0"
        val added = runBlocking { NovelSources.addRepo(ctx, repo) }
        assertTrue("repository added: ${added.exceptionOrNull()}", added.isSuccess)
        val p1 = runBlocking { NovelSources.available(ctx) }.first { it.id == id }
        assertTrue("installed 1.0.0", runBlocking { NovelSources.install(ctx, p1) }.isSuccess && installedVersion() == "1.0.0")

        // 43: the repository moves on; the app's own background check (run when the app comes to the front) updates it.
        offered = "1.0.1"
        ctx.getSharedPreferences("yu_addons", android.content.Context.MODE_PRIVATE).edit().remove("last_auto").commit()
        var ran = false
        val until = System.currentTimeMillis() + 60_000
        while (!ran && System.currentTimeMillis() < until) {
            ran = runBlocking { BackgroundUpdates.run(ctx, System.currentTimeMillis() + 3_600_000L) } != null
            if (!ran) Thread.sleep(1_000)
        }
        check("bg_check_ran", ran)
        val auto = until(30_000) { installedVersion() == "1.0.1" }
        check("auto_update", auto && codeText()?.contains("YuAddon 1.0.1") == true, "version=${installedVersion()}")

        // 44: Settings search → Add-ons & libraries.
        FirstRun.toTabs(rule)
        tap("topbar_settings_action")
        until(20_000) { has("settings_layer_home") }
        if (!has("settings_search")) tap("settings_search_open")
        until(10_000) { has("settings_search") }
        rule.onAllNodesWithTag("settings_search", true).onFirst().performTextInput("Update add-ons automatically")
        rule.waitForIdle()
        val hit = until(15_000) { tagStartingWith("settings_hit_addons_") != null || has("settings_cat_addons") }
        check("search_finds_setting", hit, FirstRun.onScreen(rule).take(300))
        if (hit) {
            tap(tagStartingWith("settings_hit_addons_") ?: "settings_cat_addons")
            val page = until(20_000) { has("addons_page") }
            check("page_opens", page)
            check("auto_all_switch", has("addons_auto_all"))
            val row = "addons_item_novel_" + id.hashCode().toUInt().toString(16)
            val listed = until(20_000) { has(row) }
            // FirstRun.onScreen keeps only the first 15 texts, so the version is looked up by itself (run 46292085034).
            val shows = until(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("1.0.1", substring = true), true).fetchSemanticsNodes().isNotEmpty() }
            check("plugin_listed", listed && shows, FirstRun.onScreen(rule).take(300))
            FirstRun.shot("gr28addons_page")
            if (listed) {
                tap(row)
                val rb = until(10_000) { has("${row}_rollback") }
                check("rollback_offered", rb)
                if (rb) {
                    tap("${row}_rollback")
                    val back = until(20_000) { installedVersion() == "1.0.0" }
                    check("rollback", back && codeText()?.contains("YuAddon 1.0.0") == true, "version=${installedVersion()}")
                    val off = until(10_000) { ctx.getSharedPreferences("yu_addons", android.content.Context.MODE_PRIVATE).getStringSet("auto_off", emptySet()).orEmpty().any { it.endsWith(id) } }
                    check("rollback_turns_auto_off", off)
                }
                // Check → Update button → installed.
                offered = "1.0.2"
                tap("addons_check")
                val upd = until(30_000) { has("${row}_update") }
                check("check_finds_update", upd, FirstRun.onScreen(rule).take(300))
                if (upd) {
                    runCatching {
                        val n = rule.onAllNodesWithTag("${row}_update", true).fetchSemanticsNodes()
                        val r = rule.onAllNodes(androidx.compose.ui.test.isRoot(), true).fetchSemanticsNodes()
                        rule.runOnUiThread { log("update nodes=${n.size} bounds=${n.map { it.boundsInRoot }} roots=${r.map { it.size }}") }
                    }
                    // The "Rolled back" message pill sits over the bottom of the page for a few seconds and takes a
                    // tap there, as it does for a finger; with the item 66 hub above, Update is at the bottom
                    // (runs 51747822773, 51756378469: no job started). Wait for the message to close, as a user would.
                    until(15_000) { !has("app_message") }
                    tap("${row}_update")
                    check("update_button", until(30_000) { installedVersion() == "1.0.2" }, "version=${installedVersion()}")
                }
                FirstRun.shot("gr28addons_updated")
                if (!has("${row}_delete")) tap(row)
                if (until(5_000) { has("${row}_delete") }) {
                    tap("${row}_delete")
                    if (until(5_000) { has("addons_delete_confirm") }) tap("addons_delete_confirm")
                }
                check("delete", until(20_000) { installedVersion() == null })
            }
        }
        log("GR28_ADDONS_RESULT ${if (failed.isEmpty()) "PASS" else "FAIL $failed"}")
        assertTrue("failed: $failed", failed.isEmpty())
    }
}
