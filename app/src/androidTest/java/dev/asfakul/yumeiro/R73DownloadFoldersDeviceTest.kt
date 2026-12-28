/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.semantics.getOrNull
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.PhoneCopy
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelDetails
import dev.asfakul.yumeiro.sources.novel.NovelOffline
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern
import java.util.zip.ZipInputStream

/**
 * r73 item 52 (StreamLah #39): a download folder of the person's own, sorted by category and title.
 *  a. Settings → Downloads shows "Download folder" (default Movies/Yumeiro); "Choose a folder" opens the system
 *     folder picker, a real folder is picked there (UiAutomator) and the row shows it;
 *  b. a Permanent anime episode's phone copy lands in <folder>/Anime/<Title>/<episode>.mp4 (real PhoneCopy, real
 *     Storage Access Framework), the app copy is removed, and deleting the download deletes that file;
 *  c. a saved manga chapter is also written as <folder>/Manga/<Title>/0001 - <Chapter>.cbz holding its pages, and a
 *     saved novel chapter as <folder>/Novels/<Title>/0001 - <Chapter>.html;
 *  d. "Use the default" goes back to Movies/Yumeiro/Anime/<Title>.
 * Log tag R73DF: R73DF_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73DownloadFoldersDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val dev by lazy { UiDevice.getInstance(inst) }
    private val dirName = "YuTest52"
    private val base = "/sdcard/Download/$dirName"
    private val title = "Yu R73 Folder Show"

    private val pid = "yu_r73_df_manga"
    private val manga = MangaItem(pid, "yur73df://m", "Yu R73 Folder Manga", null)
    private val chapter = MangaChapter("yur73df://m/1", "Into the Woods", 1f)
    private val plugin = "yu_r73_df_plugin"
    private val novelCh = NovelChapter("The First Night", "/yur73df/n/1", 1.0, null)
    private val novel = NovelDetails(plugin, "/yur73df/n", "Yu R73 Folder Novel", null, "Yu Author", "Ongoing", "summary", listOf("Fantasy"), listOf(novelCh))

    private fun log(s: String) = Log.i("R73DF", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun textOf(tag: String): String = runCatching {
        rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes()[0].config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
    }.getOrDefault("")
    private fun wait(what: String, ms: Long = 20_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { runCatching(cond).getOrDefault(false) }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r73df_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) {
        FirstRun.scrollTo(rule, tag)
        val n = rule.onAllNodesWithTag(tag, true)[0]
        runCatching { n.performScrollTo() }
        if (Edition.isTv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick()
        rule.waitForIdle()
    }
    // The test shell (UiAutomation) passes quotes as they are, so a path with spaces can't be named in a command:
    // list the nearest folder without spaces recursively and read the wanted folder out of that.
    private fun entries(path: String): Map<String, Long> {
        val parts = path.split('/')
        val top = parts.takeWhile { ' ' !in it }.joinToString("/")
        val out = mutableMapOf<String, Long>()
        var dir = ""
        FirstRun.shell("ls -lR $top").lines().forEach { line ->
            if (line.endsWith(":") && line.startsWith("/")) { dir = line.dropLast(1); return@forEach }
            if (dir != path || line.isBlank() || line.startsWith("total")) return@forEach
            val f = line.trim().split(Regex("\\s+"), limit = 8)
            if (f.size == 8) out[f[7]] = f[4].toLongOrNull() ?: -1L
        }
        return out
    }
    private fun ls(path: String) = entries(path).keys.sorted().joinToString("\n")
    private fun sizeOf(path: String) = entries(path.substringBeforeLast('/'))[path.substringAfterLast('/')] ?: -1L

    @Before fun setUp() {
        FirstRun.grant()
        resetFolder()
        FirstRun.shell("rm -rf $base"); FirstRun.shell("mkdir -p $base")
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
    }

    @After fun tearDown() {
        runCatching { resetFolder() }
        runCatching { MangaOffline.delete(ctx, pid, chapter.url) }
        runCatching { runBlocking { NovelOffline.deleteBook(ctx, plugin, novel.path) } }
        runCatching { OnlineDownloads.delete(ctx, "yu_r73_df_ep") }
        FirstRun.shell("rm -rf $base")
        FirstRun.shell("find /sdcard/Movies/Yumeiro/Anime -maxdepth 1 -name ${title.replace(' ', '?')} -exec rm -rf {} +")
    }

    /** Picks [base] in the system folder picker (DocumentsUI) that "Choose a folder" opened. */
    private fun pickInSystemPicker() {
        val ui = Pattern.compile("com\\.(google\\.)?android\\.documentsui")
        val opened = dev.wait(Until.hasObject(By.pkg(ui)), 20_000)
        // Some TV images ship without a folder picker; the app then says it couldn't use a folder (manual TV check).
        if (!opened && Edition.isTv) org.junit.Assume.assumeTrue("no system folder picker on this TV image", false)
        assertTrue("the system folder picker opened", opened)
        dev.waitForIdle()
        if (!dev.wait(Until.hasObject(By.text(dirName)), 4_000)) {
            // Not opened at Downloads: the roots drawer → Downloads.
            dev.findObject(By.desc(Pattern.compile("(?i)show roots|open navigation drawer|navigate up")))?.click()
            dev.wait(Until.hasObject(By.text(Pattern.compile("(?i)downloads?"))), 5_000)
            dev.findObjects(By.text(Pattern.compile("(?i)downloads?"))).lastOrNull()?.click()
        }
        val folder = dev.wait(Until.findObject(By.text(dirName)), 10_000)
        assertTrue("$dirName in the picker", folder != null)
        folder!!.click(); dev.waitForIdle()
        dev.wait(Until.hasObject(By.text(Pattern.compile("(?i)$dirName"))), 5_000)
        val use = dev.wait(Until.findObject(By.text(Pattern.compile("(?i)use this folder|select"))), 10_000)
        assertTrue("the picker's Use this folder button", use != null)
        use!!.click()
        val allow = dev.wait(Until.findObject(By.text(Pattern.compile("(?i)allow"))), 10_000)
        assertTrue("the picker's Allow button", allow != null)
        allow!!.click()
        dev.wait(Until.hasObject(By.pkg(ctx.packageName)), 10_000)
        rule.waitForIdle()
    }

    private fun png(c: Int): ByteArray {
        val b = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it); b.recycle() }.toByteArray()
    }
    private val provider = object : MangaProvider {
        override val id = pid
        override val name = "Yu R73 folder source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(pid, url, manga.title, null, "Yu", "desc")
        override suspend fun chapters(url: String) = listOf(chapter)
        override suspend fun pages(chapterUrl: String) = (0 until 3).map { MangaPageRef(it, "$chapterUrl/p$it", "yur73df://img/$it") }
        override suspend fun image(page: MangaPageRef) = MangaImage(png(listOf(Color.RED, Color.GREEN, Color.BLUE)[page.index % 3]), "image/png")
    }

    private fun episode(): OnlineDownloads.Item = OnlineDownloads.Item(
        id = "yu_r73_df_ep", title = title, api = "Yu Ext", titleUrl = "yur73df://show", episodeLabel = "E5", posterUrl = null, posterHeaders = emptyMap(),
        url = "", isHls = false, headers = emptyMap(), kind = OnlineDownloads.Kind.EPISODE, status = OnlineDownloads.Status.DONE,
        folder = "$title-(Yu Ext)", fileName = "S01E05 Romance Dawn.mp4", keep = true,
    ).also { it.setCategory("Anime") }

    @Test fun downloadFolderSortsByCategoryAndTitle() {
        // a. the row, the system picker, the picked folder shown
        FirstRun.openSettingsCategory(rule, "downloads")
        wait("Downloads page") { has("settings_page_downloads") }
        FirstRun.scrollTo(rule, "setting_download_folder_value")
        wait("the Download folder row") { has("setting_download_folder_value") }
        assertTrue("default shown: ${textOf("setting_download_folder_value")}", textOf("setting_download_folder_value").contains("Movies/Yumeiro"))
        tap("setting_download_folder_pick")
        pickInSystemPicker()
        wait("the row shows the picked folder") { textOf("setting_download_folder_value").contains("Download/$dirName") }
        assertTrue("write permission kept", usable())
        log("R73DF_RESULT a PASS ${textOf("setting_download_folder_value")}")

        // b. a Permanent anime episode → <folder>/Anime/<Title>/
        OnlineDownloads.ensureLoaded(ctx)
        val item = episode()
        val app = OnlineDownloads.fileOf(ctx, item)
        app.writeBytes(ByteArray(64 * 1024) { (it % 251).toByte() })
        val uri = PhoneCopy.ensure(ctx, item, app)
        assertTrue("phone copy made", uri != null)
        val epDir = "$base/Anime/$title"
        val listed = ls(epDir)
        log("episode folder: $listed")
        assertTrue("the episode in Anime/<Title>: $listed", listed.contains("S01E05 Romance Dawn.mp4"))
        assertEquals("the whole file", (64 * 1024).toLong(), sizeOf("$epDir/S01E05 Romance Dawn.mp4"))
        assertTrue("the app copy is removed", !app.exists())
        assertTrue("deleting removes the file", deleteDoc(uri!!))
        assertTrue("file gone: ${ls(epDir)}", !ls(epDir).contains("Romance Dawn"))
        log("R73DF_RESULT b PASS")

        // c. manga CBZ and novel HTML
        runBlocking { MangaOffline.save(ctx, provider, manga, chapter) }
        val mDir = "$base/Manga/${manga.title}"
        val mList = ls(mDir)
        assertTrue("the chapter CBZ: $mList", mList.contains("0001 - Into the Woods.cbz"))
        val cbz = ctx.contentResolver.query(
            android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(root()!!, android.provider.DocumentsContract.getTreeDocumentId(root()!!)),
            null, null, null, null)?.use { it.count } ?: 0
        assertTrue("category folders listed through the picked tree ($cbz)", cbz >= 2)
        val bytes = sizeOf("$mDir/0001 - Into the Woods.cbz")
        assertTrue("the CBZ has data ($bytes)", bytes > 300)
        // Read it back through the app's own access to the tree and count the pages.
        val doc = treeChild(listOf("Manga", manga.title, "0001 - Into the Woods.cbz"))
        val entries = ctx.contentResolver.openInputStream(doc)!!.use { s -> ZipInputStream(s).use { z -> generateSequence { z.nextEntry }.map { it.name }.toList() } }
        assertEquals("three pages in order", listOf("0001.png", "0002.png", "0003.png"), entries)
        runBlocking { NovelOffline.save(ctx, novel, novelCh) { "<p>Yu R73 saved novel text</p>" } }
        val nList = ls("$base/Novels/${novel.name}")
        assertTrue("the novel chapter: $nList", nList.contains("0001 - The First Night.html"))
        assertTrue("its text", ctx.contentResolver.openInputStream(treeChild(listOf("Novels", novel.name, "0001 - The First Night.html")))!!.use { String(it.readBytes()) }.contains("Yu R73 saved novel text"))
        log("R73DF_RESULT c PASS")

        // d. back to the default
        tap("setting_download_folder_reset")
        wait("default again") { textOf("setting_download_folder_value").contains("Movies/Yumeiro") }
        assertTrue(root() == null)
        val item2 = episode()
        val app2 = OnlineDownloads.fileOf(ctx, item2)
        app2.writeBytes(ByteArray(32 * 1024) { 7 })
        val uri2 = PhoneCopy.ensure(ctx, item2, app2)
        assertTrue("MediaStore copy made", uri2 != null)
        val mv = ls("/sdcard/Movies/Yumeiro/Anime/$title")
        log("default folder: $mv")
        assertTrue("Movies/Yumeiro/Anime/<Title>: $mv", mv.contains("S01E05 Romance Dawn.mp4"))
        deleteDoc(uri2!!)
        log("R73DF_RESULT d PASS")
        log("RESULT PASS")
    }

    // The test reaches the app only through what a person can see and through the files, so it builds (and fails
    // for the right reason) on the code from before item 52 too.
    private fun root(): android.net.Uri? = ctx.getSharedPreferences("download_settings", Context.MODE_PRIVATE)
        .getString("folder_uri", null)?.takeIf { it.isNotBlank() }?.let(android.net.Uri::parse)
    private fun usable(): Boolean = root()?.let { r -> ctx.contentResolver.persistedUriPermissions.any { it.uri == r && it.isWritePermission } } ?: false
    private fun resetFolder() {
        runCatching {
            val c = Class.forName("dev.asfakul.yumeiro.online.download.DownloadFolders")
            c.getMethod("reset", Context::class.java).invoke(c.getField("INSTANCE").get(null), ctx)
        }
    }
    private fun deleteDoc(uri: android.net.Uri): Boolean = runCatching {
        if (android.provider.DocumentsContract.isDocumentUri(ctx, uri)) android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, uri)
        else ctx.contentResolver.delete(uri, null, null) > 0
    }.getOrDefault(false)
    /** The title's type as the download keeps it (set the way a download from an anime title sets it). */
    private fun OnlineDownloads.Item.setCategory(type: String) {
        javaClass.getDeclaredField("category").apply { isAccessible = true }.set(this, type)
    }

    /** The document at [path] under the picked folder, found by name. */
    private fun treeChild(path: List<String>): android.net.Uri {
        val tree = root()!!
        var id = android.provider.DocumentsContract.getTreeDocumentId(tree)
        for (name in path) {
            val kids = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
            id = ctx.contentResolver.query(kids, arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)!!.use { c ->
                var found: String? = null
                while (c.moveToNext()) if (c.getString(1) == name) found = c.getString(0)
                found
            } ?: throw AssertionError("$name not in the picked folder")
        }
        return android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id)
    }
}
