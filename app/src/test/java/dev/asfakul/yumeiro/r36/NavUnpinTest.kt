/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.components.MTTopBar
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.navigation.Screen
import dev.asfakul.yumeiro.ui.theme.AccentTone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r36 B10 (#62-10 "Do not force fixed pins") and N2 (#74 "separate navigation bar for Profiles"): every bar link,
 * Yumix and Settings too, moves and comes off; the bar never empties; Settings off the bar keeps a top-bar gear;
 * each profile has its own bar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NavUnpinTest {
    @get:Rule val compose = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val p = NavPrefs.SHORTCUT_PREFIX
    private val yumix = Screen.Videos.route
    private val music = Screen.Music.route
    private val library = Screen.Library.route
    private val reading = p + "reading"
    private val explore = p + "explore"
    private val settings = p + "settings"
    private fun routes() = NavPrefs.config.value.routes

    @Before fun clean() { Profiles.resetForTests(ctx); NavPrefs.unloadForTests(); NavPrefs.init(ctx); NavPrefs.reset(ctx) }
    @After fun done() { Profiles.resetForTests(ctx); NavPrefs.unloadForTests() }

    @Test fun yumixAndSettingsComeOffAndBack() {
        assertTrue(NavPrefs.setTab(ctx, yumix, false))
        assertTrue(NavPrefs.setTab(ctx, settings, false))
        assertEquals(listOf(music, reading, library, explore), routes())
        assertEquals("the pager starts at the first link shown", music, NavPrefs.tabItems(NavPrefs.config.value).first().route)
        assertTrue(NavPrefs.setTab(ctx, yumix, true))
        assertEquals(listOf(music, reading, library, explore, yumix), routes())
    }

    @Test fun anyLinkMovesToAnySlot() {
        assertTrue(NavPrefs.move(ctx, settings, 0))
        assertEquals(listOf(settings, yumix, music, reading, library, explore), routes())
        assertTrue(NavPrefs.move(ctx, yumix, 4))
        assertEquals(listOf(settings, music, reading, library, yumix, explore), routes())
        assertFalse("outside the bar", NavPrefs.move(ctx, yumix, 6))
    }

    @Test fun theLastLinkStays() {
        listOf(yumix, music, reading, library, explore).forEach { assertTrue(NavPrefs.setTab(ctx, it, false)) }
        assertTrue(NavPrefs.isLast(NavPrefs.config.value, settings))
        assertFalse(NavPrefs.setTab(ctx, settings, false))
        assertEquals(listOf(settings), routes())
    }

    @Test fun anOldBarKeepsItsOrder() {
        // r34 saved the order without Yumix (first) and Settings (last).
        ctx.getSharedPreferences("yu_nav", Context.MODE_PRIVATE).edit().putString("order", "$library,$music,$reading").commit()
        NavPrefs.unloadForTests(); NavPrefs.init(ctx)
        assertEquals(listOf(yumix, library, music, reading, explore, settings), routes())
    }

    @Test fun eachProfileHasItsOwnBar() {
        assertTrue(NavPrefs.setTab(ctx, music, false))
        val kid = Profiles.add(ctx, "Kid", AccentTone.entries.first())
        assertTrue(Profiles.select(ctx, kid.id))
        NavPrefs.unloadForTests(); NavPrefs.init(ctx)
        assertEquals("a new profile starts from the default bar", listOf(yumix, reading, library, explore, settings), routes())
        assertTrue(NavPrefs.setTab(ctx, yumix, false))
        assertEquals(listOf(reading, library, explore, settings), routes())
        assertTrue(Profiles.select(ctx, Profiles.DEFAULT))
        NavPrefs.unloadForTests(); NavPrefs.init(ctx)
        assertEquals("the default profile's bar is untouched", listOf(yumix, reading, library, explore, settings), routes())
        assertTrue("yu_nav" in Profiles.SCOPED_PREFS)
    }

    @Test fun settingsOffTheBarKeepsATopBarGear() {
        var opened = 0
        compose.setContent { MTTopBar(title = "Yumix", searchQuery = "", onSearchQueryChange = {}, onInboxClick = {}, onSettingsClick = { opened++ }) }
        compose.onAllNodesWithTag("topbar_settings_action").assertCountEquals(1)
        compose.onAllNodesWithTag("topbar_settings_action")[0].performClick()
        assertEquals(1, opened)
    }

}
