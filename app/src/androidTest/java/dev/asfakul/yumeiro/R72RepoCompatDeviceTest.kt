/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import dev.asfakul.yumeiro.online.BackgroundLoad
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.online.InstalledExtension
import dev.asfakul.yumeiro.online.RemoteExtension
import dev.asfakul.yumeiro.sources.UniversalAdd
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r72 item 41 (owner: repositories that work in CloudStream fail in Yumeiro). Real, widely used public CloudStream
 * repositories go through the app's own path: the pasted link (GitHub page, `cloudstreamrepo://`, raw repo.json) is
 * recognised, the repository is added, every plugin list is read, a few extensions are installed, their sources
 * register and are asked for their home page and a search. One line per source (tag YuR72Repo) says how far it got.
 *
 * What would be Yumeiro's fault is checked strictly: every repository lists, every chosen extension installs and
 * registers a source, and no source hits a missing CloudStream API (NoSuchMethod / NoClassDef / AbstractMethod).
 * A site that refuses CI's datacenter network is an outside reason, so home pages only need to answer for most.
 */
@RunWith(AndroidJUnit4::class)
class R72RepoCompatDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR72Repo", s)

    private class Result(val name: String, val home: Int, val search: Int, val err: String?, val engine: Boolean)

    private fun engineFault(t: Throwable?): Boolean {
        var e = t
        while (e != null) {
            if (e is LinkageError || e is ClassNotFoundException || e is AbstractMethodError) return true
            e = e.cause
        }
        return false
    }

    private suspend fun walk(api: MainAPI): Result {
        var home = 0
        var hits = -1
        var fault: Throwable? = null
        val t0 = System.currentTimeMillis()
        val ok = withTimeoutOrNull(WALK_MS) {
            runCatching {
                home = api.mainPage.take(4).sumOf { mp ->
                    runCatching { api.getMainPage(1, MainPageRequest(mp.name, mp.data, false))?.items.orEmpty().sumOf { it.list.size } }
                        .onFailure { if (fault == null) fault = it }.getOrDefault(0)
                }
                for (q in listOf("Avengers", "Naruto", "news")) {
                    hits = runCatching { api.search(q, 1)?.items?.size ?: 0 }.onFailure { if (fault == null) fault = it }.getOrDefault(-2)
                    if (hits > 0) break
                }
            }.onFailure { fault = it }
        }
        val err = if (ok == null) "timeout" else fault?.let { "${it.javaClass.simpleName}: ${it.message?.take(140)}" }
        log("R72_SRC ${api.name} home=$home search=$hits ${System.currentTimeMillis() - t0}ms err=$err")
        return Result(api.name, home, hits, err, engineFault(fault))
    }

    private fun pick(items: List<RemoteExtension>): List<RemoteExtension> = items
        .filter { it.status == 1 && it.tvTypes.none { t -> t.equals("NSFW", true) } }
        .sortedByDescending { r -> r.tvTypes.count { it in VIDEO_TYPES } }
        .take(PER_REPO)

    @Test fun popularRepositoriesInstallAndAnswer(): Unit = runBlocking {
        // As with an open, settled screen: plugins that build WebViews are otherwise held back on purpose (r48/r50).
        BackgroundLoad.testBackground = false
        BackgroundLoad.testSettled = true
        ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
        // The forms people paste, recognised before anything is added.
        for (link in PASTED) {
            val kind = runCatching { UniversalAdd.detect(ctx, link).getOrThrow().kind }.getOrNull()
            log("R72_DETECT $link → $kind")
            assertTrue("$link is a CloudStream repository ($kind)", kind == UniversalAdd.Kind.CS_REPO)
        }
        val installed = ArrayList<InstalledExtension>()
        val added = ArrayList<String>()
        val results = ArrayList<Result>()
        val problems = ArrayList<String>()
        try {
            for (url in REPOS) {
                val repo = runCatching { ExtensionManager.addRepository(ctx, url) }
                    .onFailure { problems += "add $url: ${it.message}" }.getOrNull() ?: continue
                added += repo.url
                val items = runCatching { ExtensionSources.repoPlugins(repo.url, force = true).second }.getOrDefault(emptyList())
                log("R72_REPO ${repo.name} lists=${repo.pluginLists.size} plugins=${items.size}")
                if (items.isEmpty()) { problems += "no plugins listed: ${repo.name}"; continue }
                for (remote in pick(items)) {
                    val ext = runCatching { ExtensionManager.install(ctx, remote, ExtensionReview.Mode.AUTO) }
                        .onFailure { problems += "install ${remote.name}: ${it.javaClass.simpleName} ${it.message}"; log("R72_INSTALL_FAIL ${remote.name} $it") }
                        .getOrNull() ?: continue
                    installed += ext
                    ExtensionManager.ensureLoaded(ctx)
                    val apis = ExtensionManager.providers().filter { ExtensionManager.extensionOf(it)?.key == ext.key }
                    log("R72_INSTALL ${repo.name} ${ext.name} v${ext.version} sources=${apis.map { it.name }}")
                    val info = ExtensionManager.state.value.info(ext.key)
                    // A tool plugin (MegaProvider adds repositories) loads cleanly and registers no source.
                    if (apis.isEmpty() && info?.loaded == true && info.error == null) { log("R72_UTILITY ${ext.name}"); continue }
                    if (apis.isEmpty()) { problems += "no source registered: ${ext.name} ($info)"; continue }
                    apis.take(2).forEach { results += walk(it) }
                }
            }
        } finally {
            BackgroundLoad.testBackground = null
            BackgroundLoad.testSettled = null
            installed.forEach { runCatching { ExtensionManager.uninstall(ctx, it.key) } }
            added.forEach { runCatching { ExtensionManager.removeRepository(ctx, it) } }
        }
        val answered = results.count { it.home > 0 || it.search > 0 }
        val engine = results.filter { it.engine }
        log("R72_REPO_SUMMARY repos=${added.size}/${REPOS.size} installed=${installed.size} sources=${results.size} answered=$answered engine=${engine.map { it.name + ": " + it.err }} problems=$problems")
        assertTrue("every repository adds and lists: $problems", problems.isEmpty())
        assertTrue("no missing CloudStream API: ${engine.map { it.name + ": " + it.err }}", engine.isEmpty())
        assertTrue("most sources answer ($answered of ${results.size})", results.isNotEmpty() && answered * 2 >= results.size)
    }

    private companion object {
        const val WALK_MS = 75_000L
        const val PER_REPO = 2
        val VIDEO_TYPES = setOf("Movie", "TvSeries", "Anime", "AnimeMovie", "Live", "Documentary", "AsianDrama", "Cartoon")
        val REPOS = listOf(
            "https://raw.githubusercontent.com/recloudstream/extensions/master/repo.json",
            "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/repo.json",
            "https://raw.githubusercontent.com/SaurabhKaperwan/CSX/builds/CS.json",
            "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/CNC.json",
            // Kekik (archived 2025, every builds/*.cs3 now 404) stays in PASTED for detection only.
            "https://raw.githubusercontent.com/CakesTwix/cloudstream-extensions-uk/master/repo.json",
            "https://raw.githubusercontent.com/self-similarity/MegaRepo/builds/repo.json",
        )
        val PASTED = listOf(
            "https://github.com/keyiflerolsun/Kekik-cloudstream",
            "cloudstreamrepo://raw.githubusercontent.com/SaurabhKaperwan/CSX/builds/CS.json",
            "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/repo.json",
        )
    }
}
