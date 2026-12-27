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

    private fun offenders(pattern: Regex, allowed: Set<String>): List<String> =
        sources.filter { (path, text) -> path !in allowed && pattern.containsMatchIn(text) }.map { it.first }

    @Test fun a_noRawBottomSheetOutsideYuSheet() {
        val bad = offenders(Regex("""(?<![A-Za-z.])(androidx\.compose\.material3\.)?ModalBottomSheet\("""), setOf(sheetHome))
        assertTrue("raw ModalBottomSheet in: $bad", bad.isEmpty())
    }

    @Test fun b_noAlertDialog() {
        val bad = offenders(Regex("""(?<![A-Za-z.])(androidx\.compose\.material3\.)?(Basic)?AlertDialog\("""), emptySet())
        assertTrue("raw AlertDialog in: $bad (use TsukiDialog, it renders as the sheet)", bad.isEmpty())
    }

    @Test fun c_rawDialogOnlyForFullScreenPages() {
        val bad = offenders(Regex("""(?<![A-Za-z.])(androidx\.compose\.ui\.window\.)?Dialog\("""), fullScreenDialogs)
        assertTrue("raw Dialog popup in: $bad", bad.isEmpty())
    }

    @Test fun d_noFloatingDropdownMenus() {
        val bad = offenders(Regex("""(?<![A-Za-z.])(androidx\.compose\.material3\.)?(DropdownMenu|DropdownMenuItem|ExposedDropdownMenuBox)\("""), emptySet())
        assertTrue("floating menu in: $bad (use YuMenu / YuMenuItem)", bad.isEmpty())
    }

    @Test fun e_oneToast() {
        val toast = offenders(Regex("""Toast\.makeText\("""), setOf("dev/asfakul/yumeiro/ui/components/StateViews.kt"))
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
