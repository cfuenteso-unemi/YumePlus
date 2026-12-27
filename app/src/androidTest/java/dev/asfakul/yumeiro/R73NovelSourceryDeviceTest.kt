/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r73 item 48 on a phone / TV emulator: the NovelSourcery repository (Mihon-format novel extensions, the format
 * Tsundoku reads) works from the Novel section.
 *
 * Live, against https://github.com/NovelSourcery/extensions:
 *  1. Adding it in Novels → Novel sources succeeds and the repository is listed there, not on the Mihon page.
 *  2. Adding it on the Mihon page is refused with a pointer to Novels (it is not a manga repository).
 *  3. Its extensions are offered in Novels' Available list; installing them does not fail with
 *     "Not a Tachiyomi extension" (the owner's report) and they show in Novels' installed sources.
 *  4. At least one installed source reads: a list of novels, a novel's chapters, a chapter's text.
 * Only public calls used by the Novel screens are made (the same calls on the old build show the failure).
 * Log tag R73NS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73NovelSourceryDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R73NS", s)
    private val repo = "https://github.com/NovelSourcery/extensions"
    private val installed = ArrayList<String>()

    @After
    fun cleanUp() {
        installed.forEach { id -> runCatching { NovelSources.uninstall(ctx, id) } }
        runCatching { NovelSources.state.value.repos.filter { "NovelSourcery" in it }.forEach { NovelSources.removeRepo(ctx, it) } }
    }

    @Test
    fun novelSourceryRepositoryWorksFromNovels(): Unit = runBlocking {
        NovelSources.ensureLoaded(ctx)
        runCatching { TachiyomiExtensions.reload(ctx) }

        // 1. Added from Novels.
        val added = NovelSources.addRepo(ctx, repo)
        log("addRepo(novels): ${added.getOrNull()} ${added.exceptionOrNull()?.message}")
        assertTrue("Novels refused the NovelSourcery repository: ${added.exceptionOrNull()?.message}", added.isSuccess && added.getOrThrow() > 100)
        val saved = NovelSources.state.value.repos.firstOrNull { "NovelSourcery" in it }
        log("novel repos: ${NovelSources.state.value.repos}")
        assertTrue("The repository isn't listed in Novels", saved != null)
        val mihon = TachiyomiExtensions.state.value.repos.filter { it.kind == TachiyomiExtensions.Kind.MANGA && "NovelSourcery" in it.url }
        assertTrue("The novel repository shows on the Mihon (manga) page: $mihon", mihon.isEmpty())

        // 2. Refused on the Mihon page, with a pointer to Novels.
        val asManga = TachiyomiExtensions.addRepo(ctx, repo, TachiyomiExtensions.Kind.MANGA)
        log("addRepo(mihon): ${asManga.getOrNull()} ${asManga.exceptionOrNull()?.message}")
        assertFalse("The Mihon page took a novel repository", asManga.isSuccess)
        assertTrue("The Mihon page doesn't say where it goes: ${asManga.exceptionOrNull()?.message}", asManga.exceptionOrNull()?.message.orEmpty().contains("Novels"))
        assertTrue(TachiyomiExtensions.state.value.repos.none { it.kind == TachiyomiExtensions.Kind.MANGA && "NovelSourcery" in it.url })

        // 3. Offered and installable in Novels.
        val available = NovelSources.available(ctx)
        val offered = available.filter { "novelextension" in it.id }
        log("available: ${available.size}, novelSourcery=${offered.size}")
        assertTrue("Novels offers no NovelSourcery extensions", offered.size > 100)
        val wanted = listOf("Project Gutenberg", "Royal Road", "Kakuyomu", "Calibre")
        val candidates = wanted.mapNotNull { n -> offered.firstOrNull { it.name == n } }
        assertTrue("Expected extensions missing from the list: ${offered.take(20).map { it.name }}", candidates.size >= 3)
        for (p in candidates.take(3)) {
            val r = NovelSources.install(ctx, p)
            log("install ${p.name} (${p.id}): ${if (r.isSuccess) "ok" else r.exceptionOrNull()?.message}")
            // NovelSourcery's extensions need Android 8 (minSdk 26): on an older device the install must say so, and
            // nothing else can be checked there (TV api24 run 51608593636 said only "Not a valid APK").
            val why = r.exceptionOrNull()?.message.orEmpty()
            if (r.isFailure && android.os.Build.VERSION.SDK_INT < 26) {
                assertTrue("an older Android is named as the reason: $why", why.startsWith("This extension needs Android"))
                log("R73NS_RESULT SKIP $why")
                org.junit.Assume.assumeTrue("${p.name} needs a newer Android than this device: $why", false)
            }
            assertTrue("Installing ${p.name} failed: $why", r.isSuccess)
            installed += p.id
            assertTrue("${p.name} isn't in Novels' installed sources", NovelSources.state.value.installed.any { it.id == p.id })
        }
        val apkKinds = TachiyomiExtensions.state.value.installed.filter { "novelextension" in it.pkg }
        log("loaded: " + apkKinds.joinToString { "${it.name}/${it.kind}/lib=${it.lib}/trusted=${it.trusted}/sources=${it.sources}/err=${it.error}" })
        assertTrue(apkKinds.size >= 3 && apkKinds.all { it.error == null && it.trusted && it.sources > 0 })

        // 4. One of them reads: list → details → chapter text.
        var read = false
        val why = ArrayList<String>()
        for (id in installed) {
            val ok = withTimeoutOrNull(120_000) {
                runCatching {
                    val list = NovelSources.popular(ctx, id, 1)
                    require(list.isNotEmpty()) { "empty popular list" }
                    var lastWhy = ""
                    for (n in list.take(3)) {
                        val d = runCatching { NovelSources.details(ctx, id, n.path) }.onFailure { lastWhy = "details: ${it.message}" }.getOrNull() ?: continue
                        val ch = d.chapters.firstOrNull() ?: run { lastWhy = "no chapters"; null } ?: continue
                        val html = runCatching { NovelSources.chapterHtml(ctx, id, ch.path) }.onFailure { lastWhy = "chapter: ${it.message}" }.getOrNull() ?: continue
                        val text = html.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
                        log("$id read '${n.name}' → ${d.chapters.size} chapters, '${ch.name}' ${text.length} chars: ${text.take(120)}")
                        if (text.length > 200) return@runCatching true
                        lastWhy = "chapter text too short (${text.length})"
                    }
                    error(lastWhy)
                }.onFailure { why += "$id: ${it.message}" }.getOrDefault(false)
            } ?: false.also { why += "$id: timed out" }
            if (ok) { read = true; break }
        }
        log("read=$read ${why.joinToString(" | ")}")
        assertTrue("No NovelSourcery source read a chapter: $why", read)
        log("RESULT PASS")
    }
}
