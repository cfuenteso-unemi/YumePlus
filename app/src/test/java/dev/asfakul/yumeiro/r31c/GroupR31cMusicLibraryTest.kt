/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.asfakul.yumeiro.ui.components.MTTopBar
import dev.asfakul.yumeiro.ui.components.SourceSheet
import dev.asfakul.yumeiro.ui.components.TopPageAction
import dev.asfakul.yumeiro.ui.icons.HugeIcons
import dev.asfakul.yumeiro.ui.screens.music.MusicMode
import dev.asfakul.yumeiro.ui.screens.music.musicSourceOptions
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** r31 corrections items 3 and 4: Music defaults to online audio with an Online / Offline sheet; Library Tools sheet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class GroupR31cMusicLibraryTest {
    @get:Rule val rule = createComposeRule()
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun src(rel: String) = (java.io.File(rel).takeIf { it.exists() } ?: java.io.File("app/$rel")).readText()

    @Test fun a_musicOpensOnOnlineAudioAndBackReturnsThere() {
        assertEquals(MusicMode.ONLINE, MusicMode.defaultFor(online = true))
        assertEquals(MusicMode.DEVICE, MusicMode.defaultFor(online = false))
        assertEquals(MusicMode.ONLINE, MusicMode.follow(MusicMode.MIX, online = true, picked = null))
        assertEquals(MusicMode.ONLINE, MusicMode.backTo(MusicMode.DEVICE, online = true))
        assertEquals(MusicMode.ONLINE, MusicMode.backTo(MusicMode.MIX, online = true))
        assertNull(MusicMode.backTo(MusicMode.ONLINE, online = true))
    }

    @Test fun b_sheetOffersOnlineThenOffline() {
        val o = musicSourceOptions(3, online = true)
        assertEquals(listOf("online", "device", "mix"), o.map { it.key })
        assertEquals("Online", o[0].title)
        assertEquals("Offline", o[1].title)
    }

    @Test fun c_pageActionReplacesSettingsAndOpensItsSheet() {
        var picked = ""
        rule.setContent {
            MTPlayerTheme {
                var open by remember { mutableStateOf(false) }
                MTTopBar(
                    title = "Music", searchQuery = "", onSearchQueryChange = {}, onInboxClick = {},
                    pageAction = TopPageAction(HugeIcons.Wifi01, "Play music from", "music_source_action") { open = true },
                )
                if (open) SourceSheet("Play music from", musicSourceOptions(0, true), "online", { picked = it; open = false }, { open = false }, "music_source_sheet")
            }
        }
        rule.waitForIdle()
        assertEquals("no page repeats Settings", 0, count("topbar_settings_action"))
        assertEquals(1, count("music_source_action"))
        rule.onNodeWithTag("music_source_action", true).performClick(); rule.waitForIdle()
        assertEquals("the icon opens the one sheet", 1, count("music_source_sheet"))
        rule.onNodeWithTag("music_source_device", true).performClick(); rule.waitForIdle()
        assertEquals("device", picked)
        assertEquals("picking closes the sheet", 0, count("music_source_sheet"))
    }

    @Test fun d_libraryToolsLiveInTheToolsSheetNotOnThePage() {
        val lib = src("src/main/java/dev/asfakul/yumeiro/ui/screens/library/LibraryScreen.kt")
        val overview = lib.substringAfter("// Main Library Overview")
        assertFalse("the tools grid is still on the Library page", "shortcuts = libraryShortcuts(" in overview)
        assertTrue("the Tools sheet opens from the Tools icon", "LibraryToolsSheet(" in lib && "LibraryTools.asks" in lib)
        val app = src("src/main/java/dev/asfakul/yumeiro/ui/screens/MTPlayerApp.kt")
        assertTrue("Library has a Tools action", "\"library_tools_action\"" in app && "LibraryTools.ask()" in app)
        // r36 B10 (owner): with Settings unpinned from the dock, the top bar offers it; never both, never on TV.
        val settings = app.lines().firstOrNull { "onSettingsClick =" in it }.orEmpty()
        assertTrue("Settings on the top bar only when the dock has no Settings", settings.isEmpty() || ("barItems.none" in settings && "LocalTvMode" in settings))
        assertFalse("a second (Scaffold) dock for sub-pages", "bottomBar = {" in app)
        assertTrue("Reading wears the tabs' top nav as a bar page",
            "if (readingOnBar)" in app && "pageTopBar(readingTitle)" in app && "null -> tr(R.string.reading" in app)
    }
}
