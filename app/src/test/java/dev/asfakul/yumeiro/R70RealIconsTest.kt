/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import dev.asfakul.yumeiro.profiles.ProfileFaces
import dev.asfakul.yumeiro.ui.components.LogoUrls
import dev.asfakul.yumeiro.ui.screens.online.ExtensionLogos
import dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 22-Dec item 6 (owner, 2026-12-23): "use real icon not the text/first letter as icon; if there is no icon,
 * download logo images". Fail-before: `%exact_size%` stays in the address, the extension shelf shows a
 * two-letter monogram for every ecosystem, and letters are drawn as icons across the UI.
 */
class R70RealIconsTest {
    @Test fun cloudStreamSizePlaceholdersAreFilled() {
        assertEquals("https://r.example/i-64-64.png", ExtensionLogos.pick("https://r.example/i-%size%-%exact_size%.png", null))
        assertEquals("https://r.example/a-128.png", LogoUrls.sized("https://r.example/a-%exact_size%.png", 128))
    }

    @Test fun candidatesAreOwnIconThenSiteIconThenFavicon() {
        assertEquals(
            listOf("https://r.example/a-128.png", "https://www.google.com/s2/favicons?domain=site.example&sz=128", "https://site.example/favicon.ico"),
            LogoUrls.candidates("https://r.example/a-%size%.png", "https://site.example/anime"),
        )
        assertEquals(listOf("https://www.google.com/s2/favicons?domain=10.0.2.2&sz=64", "http://10.0.2.2:8080/favicon.ico"), LogoUrls.candidates(" ", "http://10.0.2.2:8080/x", 64))
        assertTrue(LogoUrls.candidates(null, "not a url").isEmpty())
        assertTrue(LogoUrls.candidates("file:///x.png", "https://").isEmpty())
        assertEquals("site.example", LogoUrls.hostOf("https://site.example/a"))
        assertNull(LogoUrls.hostOf("ftp://x"))
    }

    /** Every ecosystem whose project still publishes a logo has it; the rest draw a glyph, never a monogram. */
    @Test fun ecosystemsHaveTheirRealLogo() {
        val gone = setOf(ExtensionShelf.Provider.MANGAYOMI, ExtensionShelf.Provider.SORA, ExtensionShelf.Provider.LEGADO, ExtensionShelf.Provider.HIKARI, ExtensionShelf.Provider.WEBSITE)
        for (p in ExtensionShelf.Provider.entries) {
            if (p in gone) assertNull(p.name, p.logo)
            else assertTrue("${p.name}: ${p.logo}", p.logo?.startsWith("https://") == true)
        }
    }

    /** Source guard: no screen draws a title's / name's first letters as its icon any more. */
    @Test fun noLetterIconsInTheUi() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val letter = Regex("""\.take\([12]\)\.uppercase\(\)""")
        val hits = File(root, "dev/asfakul/yumeiro/ui").walkTopDown().filter { it.isFile && it.extension == "kt" }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (letter.containsMatchIn(l)) "${f.name}:${i + 1}" else null } }.toList()
        assertTrue("letter icons: $hits", hits.isEmpty())
        val shelf = File(root, "dev/asfakul/yumeiro/ui/screens/online/ExtensionShelfUi.kt").readText()
        assertTrue("monogram badge", "provider.mono" !in shelf)
        val profile = File(root, "dev/asfakul/yumeiro/ui/screens/profiles/ProfileUi.kt").readText()
        assertTrue("profile initial on the moon", "profile.initial" !in profile && "ProfileFaces" in profile)
        assertTrue("Telegram initial", "initialOf(" !in File(root, "dev/asfakul/yumeiro/ui/screens/sites/TelegramAvatar.kt").readText())
    }

    /** A profile keeps the face it picked; one that never picked gets a stable face from its id; bad values are dropped. */
    @Test fun profileFaces() {
        assertEquals(5, ProfileFaces.indexFor("p1", 5))
        val auto = ProfileFaces.indexFor("p1", -1)
        assertEquals(auto, ProfileFaces.indexFor("p1", 99))
        assertTrue(auto in 0 until ProfileFaces.COUNT)
        assertEquals(-1, ProfileFaces.stored(ProfileFaces.COUNT))
        assertEquals(0, ProfileFaces.stored(0))
        assertTrue("several faces across ids", (1..40).map { ProfileFaces.indexFor("id$it", -1) }.toSet().size > 8)
        val res = File(listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }, "drawable-nodpi")
        for (i in 1..ProfileFaces.COUNT) assertTrue("face $i bundled", File(res, "yu_avatar_%02d.png".format(i)).isFile)
    }
}
