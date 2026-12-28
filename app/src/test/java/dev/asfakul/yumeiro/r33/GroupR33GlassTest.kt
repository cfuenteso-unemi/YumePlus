/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.asfakul.yumeiro.ui.theme.AccentGlass
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.ui.theme.Palettes
import dev.asfakul.yumeiro.ui.theme.withAccent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r33 item 27: one liquid glass; buttons / tabs on the dynamic theme colour; cards glass. */
class GroupR33GlassTest {
    private val themes = listOf(Palettes.Dark, Palettes.Light, Palettes.Afterglow, Palettes.Morning, Palettes.Noon, Palettes.Afternoon, Palettes.Evening, Palettes.Midnight)
    private val main = File("src/main/java/dev/asfakul/yumeiro")
    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f; val lb = b.luminance() + 0.05f
        return maxOf(la, lb) / minOf(la, lb)
    }

    @Test fun a_accentGlassFollowsTheThemeColourAndKeepsTextReadable() {
        for (base in themes) for (tone in AccentTone.entries) {
            val p = base.withAccent(tone)
            val fill = AccentGlass.fill(p)
            assertTrue("fill is the accent", fill.red == p.accent.red && fill.green == p.accent.green && fill.blue == p.accent.blue)
            assertTrue("see-through", fill.alpha in 0.08f..0.25f)
            val c = contrast(p.textPrimary, AccentGlass.over(p))
            assertTrue("text on accent glass ${tone.name} dark=${p.isDark}: $c", c >= 4.5f)
        }
    }

    @Test fun b_everyOutlinedButtonIsTheOneGlassButton() {
        val bare = Regex("(?<![\\w.])OutlinedButton\\(")
        main.walkTopDown().filter { it.extension == "kt" && it.name != "GlassButtons.kt" }.forEach { f ->
            val s = f.readText()
            assertFalse("${f.name} calls Material's OutlinedButton directly", s.contains("androidx.compose.material3.OutlinedButton("))
            if (bare.containsMatchIn(s)) assertTrue("${f.name} must import the glass button", s.contains("import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton"))
        }
        val g = File(main, "ui/components/GlassButtons.kt").readText()
        assertTrue(g.contains("AccentGlass.fill(p)") && g.contains("AccentGlass.rim(p)"))
    }

    @Test fun c_cardsAreGlassNotSolid() {
        val solidCard = Regex("""\.clip\(yuRound\(\d+\)\)\.background\(p\.surfaceContainer(High)?\)\s*\n?\s*\.(padding|clickable|testTag|combinedClickable)""")
        for (path in listOf("ui/screens/sites/WebSitesScreen.kt", "ui/screens/sites/TelegramLibraryUi.kt", "ui/screens/sites/TelegramChannelScreen.kt",
            "ui/screens/sites/RedditScreen.kt", "ui/screens/intel/ForYou.kt")) {
            val s = File(main, path).readText()
            assertFalse("$path still has a solid card", solidCard.containsMatchIn(s))
            assertTrue("$path uses the glass", s.contains(".glass(yuRound("))
        }
        // Tabs: the segmented track is glass and the selected pill is the accent.
        val tabs = File(main, "ui/components/YuTabs.kt").readText()
        assertTrue(tabs.contains("AccentGlass.fill(p)") && tabs.contains("background(p.accent)"))
        assertTrue(File(main, "ui/components/Pills.kt").readText().contains("else dev.asfakul.yumeiro.ui.theme.AccentGlass.fill(p)"))
    }
}
