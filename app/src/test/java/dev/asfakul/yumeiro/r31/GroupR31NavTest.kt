/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.ui.navigation.NavActive
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.navigation.Screen
import dev.asfakul.yumeiro.ui.navigation.bottomNavItems
import dev.asfakul.yumeiro.ui.navigation.yumixSlotItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r31 §4 (owner): built-in links Yumix, Music, Reading, Library, Explore, Settings; custom links after
 * them (no duplicates, persisted, reorderable among themselves); the bar only on main
 * destinations; the Yumix slot shows YouTube / Gallery / Live TV unless they are pinned.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR31NavTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val p = NavPrefs.SHORTCUT_PREFIX
    private val fixed = listOf(Screen.Videos.route, Screen.Music.route, p + "reading", Screen.Library.route, p + "explore", p + "settings")
    private fun routes() = NavPrefs.config.value.routes
    private fun bar() = NavPrefs.barItems(NavPrefs.config.value)

    @Before fun clean() { NavPrefs.init(ctx); NavPrefs.reset(ctx) }

    @Test fun theBuiltInsAppearInOrder() {
        assertEquals(fixed, routes())
        assertEquals(listOf("Yumix", "Music", "Reading", "Library", "Explore", "Settings"), bar().map { it.label })
        assertEquals(listOf("nav_tab_yumix", "nav_tab_music", "nav_tab_reading", "nav_tab_library", "nav_shortcut_explore", "nav_tab_settings"), bar().map { it.testTag })
        // The old Home and Videos tabs are gone from the bar; the pager holds Yumix, Music, Library.
        assertTrue(bottomNavItems.none { it.route == Screen.Home.route })
        assertEquals(listOf(Screen.Videos.route, Screen.Music.route, Screen.Library.route), NavPrefs.tabItems(NavPrefs.config.value).map { it.route })
    }

    @Test fun builtInLinksCannotBeAddedAsCustomShortcuts() {
        // r36 B10: nothing is locked (hiding and moving: r36/NavUnpinTest); the fixed links still cannot be added twice.
        assertFalse(NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.READING, true))
        assertFalse(NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.SETTINGS, false))
        assertFalse("Yumix is the slot itself", NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.YUMIX, true))
        assertFalse("Explore is already built in", NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.EXPLORE, true))
        assertTrue(NavPrefs.Shortcut.offered().none { it.id in setOf("explore", "reading", "settings", "yumix") })
        assertEquals(fixed, routes())
    }

    @Test fun customLinksComeAfterReorderAndPersist() {
        val head = fixed.dropLast(1); val tail = fixed.last()
        assertTrue(NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.LIVE, true))
        assertTrue(NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.TELEGRAM, true))
        assertTrue("adding twice keeps one", NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.LIVE, true))
        assertEquals(head + listOf(p + "live", p + "telegram") + tail, routes())
        assertFalse("outside the bar", NavPrefs.move(ctx, p + "telegram", 8))
        assertTrue(NavPrefs.move(ctx, p + "telegram", 5))
        assertEquals(head + listOf(p + "telegram", p + "live") + tail, routes())
        val prefs = ctx.getSharedPreferences("yu_nav", Context.MODE_PRIVATE)
        assertEquals("telegram,live".split(',').toSet(), prefs.getString("shortcuts", "")!!.split(',').toSet())
        assertEquals("r36 B10: the whole bar is saved", head + listOf(p + "telegram", p + "live") + tail, prefs.getString("order", null)!!.split(','))
        assertTrue(NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.LIVE, false))
        assertEquals(head + (p + "telegram") + tail, routes())
    }

    @Test fun upToSixCustomLinks() {
        val six = NavPrefs.Shortcut.offered().take(NavPrefs.MAX_SHORTCUTS)
        six.forEach { assertTrue(it.id, NavPrefs.setShortcut(ctx, it, true)) }
        assertEquals(12, NavPrefs.config.value.size)
        assertFalse(NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.offered()[NavPrefs.MAX_SHORTCUTS], true))
    }

    @Test fun oldSavedBarsMigrate() {
        // A 2.4 bar: Home hidden tabs, Reading and Settings pinned as shortcuts, a repeat.
        val old = NavPrefs.sanitize(NavPrefs.Config(
            tabs = listOf("home", "music"),
            shortcuts = listOf(NavPrefs.Shortcut.READING, NavPrefs.Shortcut.LIVE, NavPrefs.Shortcut.SETTINGS, NavPrefs.Shortcut.LIVE),
            order = listOf("home", p + "settings", p + "live", "music"),
        ))
        assertEquals("r34 item 16: Settings stays last", fixed.dropLast(1) + (p + "live") + fixed.last(), old.routes)
    }

    @Test fun barShowsOnlyOnMainDestinations() {
        val items = fixed + (p + "telegram")
        fun s(r: String) = NavActive.State(r, "online", "device")
        listOf(Screen.Videos.route, Screen.Music.route, Screen.Library.route, Screen.Explore.route, Screen.ReadingLibrary.route, Screen.Settings.route, Screen.Telegram.route)
            .forEach { assertTrue("main: $it", NavActive.isMainDestination(s(it), items)) }
        listOf(Screen.WebSites.route, Screen.Reddit.route, Screen.Downloads.route, Screen.Privacy.route, Screen.OnlineSearch.route, Screen.Backup.route)
            .forEach { assertFalse("no bar on $it", NavActive.isMainDestination(s(it), items)) }
        assertFalse("Telegram without its pin has no bar", NavActive.isMainDestination(s(Screen.Telegram.route), fixed))
    }

    @Test fun yumixSlotFollowsWhatIsOpen() {
        assertEquals("online", NavActive.slotSource("online", fixed))
        assertEquals("youtube", NavActive.slotSource("youtube", fixed))
        assertEquals("device", NavActive.slotSource("device", fixed))
        assertEquals("live", NavActive.slotSource("live", fixed))
        // Pinned as custom links: that link lights, the slot stays Yumix.
        assertEquals("online", NavActive.slotSource("youtube", fixed + (p + "youtube")))
        assertEquals("online", NavActive.slotSource("device", fixed + (p + "device_videos")))
        assertEquals("online", NavActive.slotSource("live", fixed + (p + "live")))
        val base = bottomNavItems.first()
        assertEquals("YouTube", yumixSlotItem(base, "youtube").label)
        assertEquals("Gallery", yumixSlotItem(base, "device").label)
        assertEquals("Live TV", yumixSlotItem(base, "live").label)
        assertEquals("Yumix", yumixSlotItem(base, "online").label)
        assertEquals("one slot, one tag", base.testTag, yumixSlotItem(base, "youtube").testTag)
        // Active state: the slot lights for YouTube when it is not pinned, the pin when it is.
        val yt = NavActive.State(Screen.Videos.route, "youtube", "device")
        assertEquals(Screen.Videos.route, NavActive.active(yt, null, Screen.Videos.route, fixed))
        assertEquals(p + "youtube", NavActive.active(yt, null, Screen.Videos.route, fixed + (p + "youtube")))
    }

    @Test fun readingExploreAndSettingsLightTheirBuiltInLink() {
        val r = NavActive.State(Screen.ReadingLibrary.route, "online", "device")
        assertEquals(p + "reading", NavActive.active(r, null, Screen.Videos.route, fixed))
        val explore = NavActive.State(Screen.Explore.route, "online", "device")
        assertEquals(p + "explore", NavActive.active(explore, null, Screen.Videos.route, fixed))
        val st = NavActive.State(Screen.Settings.route, "online", "device")
        assertEquals(p + "settings", NavActive.active(st, null, Screen.Videos.route, fixed))
    }

    @Test fun oldBarOrderAddsExploreBeforeSettings() {
        val oldOrder = listOf(Screen.Videos.route, Screen.Library.route, Screen.Music.route, p + "reading", p + "settings")
        ctx.getSharedPreferences("yu_nav", Context.MODE_PRIVATE).edit().putString("order", oldOrder.joinToString(",")).commit()
        NavPrefs.unloadForTests()
        NavPrefs.init(ctx)
        assertEquals(oldOrder.dropLast(1) + (p + "explore") + oldOrder.last(), routes())
    }
}
