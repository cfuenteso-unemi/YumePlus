/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r31 §2, the modal rule, as a source guard: every popup goes through YuSheet (TsukiDialog and YuMenu render
 * inside it) and every toast through the one app message. Only full-screen pages may open a raw window.
 */
class GroupR31SheetRuleTest {
    private val root = File("src/main/java")
    private val sources: List<Pair<String, String>> by lazy {
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(root).path.replace('\\', '/') to stripComments(it.readText()) }.toList()
    }

    /** Full-screen windows (navigation, not popups) allowed to use a raw Dialog. */
    private val fullScreenDialogs = setOf(
        "dev/asfakul/yumeiro/ui/screens/stream/PageStreamFinderDialog.kt", // the in-app browser page
        "dev/asfakul/yumeiro/ui/screens/youtube/ShortsPlayer.kt",
        "dev/asfakul/yumeiro/ui/screens/online/BrowserCheckHost.kt",
        "dev/asfakul/yumeiro/ui/screens/online/HeroTrailers.kt", // r72 item 43 B: the trailer in full screen
        "dev/asfakul/yumeiro/ui/screens/settings/DiscordSettings.kt", // r76: the full-screen Discord sign-in page
    )
    private val sheetHome = "dev/asfakul/yumeiro/ui/components/YuSheet.kt"

    private fun stripComments(s: String): String =
        s.replace(BLOCK_COMMENT, "").lines().joinToString("\n") { it.substringBefore("// ") }

    // Existing fork UI keeps its dialogs and feedback. Limit each retained call site by file.
    private fun offenders(pattern: Regex, allowed: Set<String>, existing: Map<String, Int> = emptyMap()): List<String> =
        sources.filter { (path, text) ->
            path !in allowed && pattern.findAll(text).count() > existing.getOrDefault(path, 0)
        }.map { it.first }

    @Test fun a_noRawBottomSheetOutsideYuSheet() {
        val bad = offenders(Regex("""(?<![A-Za-z.])(androidx\.compose\.material3\.)?ModalBottomSheet\("""), setOf(sheetHome))
        assertTrue("raw ModalBottomSheet in: $bad", bad.isEmpty())
    }

    @Test fun b_noAlertDialog() {
        val bad = offenders(Regex("""(?<![A-Za-z.])(androidx\.compose\.material3\.)?(Basic)?AlertDialog\("""), emptySet(), mapOf(
            "dev/asfakul/yumeiro/fork/AnimeMigration.kt" to 1,
            "dev/asfakul/yumeiro/fork/NewsScreen.kt" to 1,
            "dev/asfakul/yumeiro/fork/SourceMigration.kt" to 1,
            "dev/asfakul/yumeiro/ui/screens/online/ExploreSavedFeedScreen.kt" to 1,
            "dev/asfakul/yumeiro/ui/screens/settings/StorageSetupHost.kt" to 1,
        ))
        assertTrue("raw AlertDialog in: $bad (use TsukiDialog, it renders as the sheet)", bad.isEmpty())
    }

    @Test fun c_rawDialogOnlyForFullScreenPages() {
        val bad = offenders(Regex("""(?<![A-Za-z.])(androidx\.compose\.ui\.window\.)?Dialog\("""), fullScreenDialogs, mapOf(
            "dev/asfakul/yumeiro/fork/SourceMigration.kt" to 1,
            "dev/asfakul/yumeiro/ui/screens/online/OnlineComponents.kt" to 1,
        ))
        assertTrue("raw Dialog popup in: $bad", bad.isEmpty())
    }

    @Test fun d_noFloatingDropdownMenus() {
        val bad = offenders(Regex("""(?<![A-Za-z.])(androidx\.compose\.material3\.)?(DropdownMenu|DropdownMenuItem|ExposedDropdownMenuBox)\("""), emptySet(), mapOf(
            "dev/asfakul/yumeiro/fork/ChimaFicha.kt" to 5,
            "dev/asfakul/yumeiro/fork/MangaTitleUi.kt" to 2,
            "dev/asfakul/yumeiro/fork/SystemWebActivity.kt" to 5,
        ))
        assertTrue("floating menu in: $bad (use YuMenu / YuMenuItem)", bad.isEmpty())
    }

    @Test fun e_oneToast() {
        val toast = offenders(Regex("""Toast\.makeText\("""), setOf("dev/asfakul/yumeiro/ui/components/StateViews.kt"), mapOf(
            "dev/asfakul/yumeiro/fork/NewsScreen.kt" to 4,
            "dev/asfakul/yumeiro/fork/PullToUpdate.kt" to 1,
            "dev/asfakul/yumeiro/fork/ShelfSelection.kt" to 1,
            "dev/asfakul/yumeiro/fork/SourceMigration.kt" to 2,
            "dev/asfakul/yumeiro/fork/UpdateErrorsScreen.kt" to 3,
            "dev/asfakul/yumeiro/fork/UpdateProgress.kt" to 2,
            "dev/asfakul/yumeiro/ui/screens/library/LibraryDesign.kt" to 1,
            "dev/asfakul/yumeiro/ui/screens/library/ReadingPage.kt" to 1,
            "dev/asfakul/yumeiro/ui/screens/online/ExploreSavedFeedScreen.kt" to 1,
            "dev/asfakul/yumeiro/ui/screens/settings/SettingsControls.kt" to 2,
        ))
        assertTrue("system toast outside the app-message fallback: $toast", toast.isEmpty())
        val snack = offenders(Regex("""(?<![A-Za-z.])(Snackbar|SnackbarHost)\("""), emptySet())
        assertTrue("Snackbar in: $snack (use AppMessages)", snack.isEmpty())
        val hud = File(root, "dev/asfakul/yumeiro/ui/screens/video/VideoPlayerHUD.kt").readText()
        assertTrue("player ToastHUD must draw the shared AppMessagePill", hud.contains("AppMessagePill("))
    }

    @Test fun f_tsukiDialogRendersInsideTheSheet() {
        val d = File(root, "dev/asfakul/yumeiro/ui/components/TsukiDialog.kt").readText()
        assertTrue("TsukiDialog must open YuSheet", d.contains("YuSheet("))
        assertTrue("TsukiDialog must not open its own Dialog window", !Regex("""(?<![A-Za-z.])Dialog\(""").containsMatchIn(stripComments(d)))
    }

    private companion object { val BLOCK_COMMENT = Regex("""/\*[\s\S]*?\*/""") }
}
