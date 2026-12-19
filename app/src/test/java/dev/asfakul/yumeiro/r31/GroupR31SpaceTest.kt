/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut
import dev.asfakul.yumeiro.ui.space.SPACE_COLUMNS
import dev.asfakul.yumeiro.ui.space.SpacePrefs
import dev.asfakul.yumeiro.ui.space.SpaceSheet
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** r31 §5: Yumeiro Space, the tool sheet behind the Yumix logo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class GroupR31SpaceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun fresh() {
        ctx.getSharedPreferences("yumeiro_space", 0).edit().clear().commit()
        SpacePrefs.forgetCache()
    }

    @Test fun a_defaultsAreTheFifteenInSpecOrder() {
        val ids = SpacePrefs.current(ctx).map { it.id }
        assertEquals(listOf("yumix", "ytmusic", "youtube", "live", "assistant", "telegram", "cloud", "reddit",
            "websites", "manga", "novels", "extensions", "settings", "device_videos", "audio"), ids)
        assertEquals(15, ids.size) // item 37 (r39): the Downloads tool is gone; r53: YTG Cloud joins
    }

    @Test fun a2_ytgCloudJoinsAnArrangedSpaceOnceAndARemovalSticks() {
        // Someone who arranged Space before r53 gets YTG Cloud once, next to Telegram.
        ctx.getSharedPreferences("yumeiro_space", 0).edit().putString("tools", "youtube,telegram,audio").commit()
        SpacePrefs.forgetCache()
        assertEquals(listOf(Shortcut.YOUTUBE, Shortcut.TELEGRAM, Shortcut.CLOUD, Shortcut.AUDIO), SpacePrefs.current(ctx))
        SpacePrefs.remove(ctx, Shortcut.CLOUD)
        SpacePrefs.forgetCache()
        assertFalse(Shortcut.CLOUD in SpacePrefs.current(ctx))
        assertTrue(Shortcut.CLOUD in SpacePrefs.addable(ctx))
        // No Telegram tool: it goes last.
        assertEquals(listOf(Shortcut.AUDIO, Shortcut.CLOUD), SpacePrefs.withNewTools(listOf(Shortcut.AUDIO), emptySet()))
        assertEquals(listOf(Shortcut.AUDIO), SpacePrefs.withNewTools(listOf(Shortcut.AUDIO), setOf("cloud")))
    }

    @Test fun b_parseDropsUnknownAndRepeats() {
        assertEquals(SpacePrefs.DEFAULTS, SpacePrefs.parse(null))
        assertEquals(emptyList<Shortcut>(), SpacePrefs.parse(""))
        assertEquals(listOf(Shortcut.YOUTUBE, Shortcut.AUDIO), SpacePrefs.parse("youtube, nope ,audio,youtube"))
    }

    @Test fun c_addRemoveMoveNoDuplicatesAndPersist() {
        SpacePrefs.remove(ctx, Shortcut.REDDIT)
        assertFalse(Shortcut.REDDIT in SpacePrefs.current(ctx))
        assertTrue(Shortcut.REDDIT in SpacePrefs.addable(ctx))
        SpacePrefs.add(ctx, Shortcut.REDDIT); SpacePrefs.add(ctx, Shortcut.REDDIT)
        assertEquals(1, SpacePrefs.current(ctx).count { it == Shortcut.REDDIT })
        assertEquals(Shortcut.REDDIT, SpacePrefs.current(ctx).last())
        SpacePrefs.move(ctx, Shortcut.AUDIO, -1)
        SpacePrefs.move(ctx, Shortcut.YUMIX, -1) // already first: ignored
        val before = SpacePrefs.current(ctx)
        SpacePrefs.forgetCache() // a fresh process reads the same order back
        assertEquals(before, SpacePrefs.current(ctx))
        assertEquals(Shortcut.YUMIX, before.first())
        assertEquals(before.indexOf(Shortcut.DEVICE_VIDEOS) + 1, before.indexOf(Shortcut.REDDIT))
        assertEquals(before.size, before.distinct().size)
        SpacePrefs.reset(ctx); assertEquals(SpacePrefs.DEFAULTS, SpacePrefs.current(ctx))
    }

    @Test fun d_sheetShowsFiveARowCentredAndClosesOnPick() {
        var opened: Shortcut? = null; var closed = 0
        rule.setContent { MTPlayerTheme { SpaceSheet(onDismiss = { closed++ }, onOpen = { opened = it }) } }
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        rule.onNodeWithTag("space_sheet", true).assertExists()
        rule.onNodeWithTag("space_title", true).assertExists()
        val tiles = SpacePrefs.DEFAULTS.map { rule.onNodeWithTag("space_tile_" + it.id, true).getUnclippedBoundsInRoot() }
        val add = rule.onNodeWithTag("space_add_tool", true).getUnclippedBoundsInRoot()
        val all = tiles + add // 16 cells (r53: YTG Cloud): rows of 5, 5, 5, 1
        val rows = all.chunked(SPACE_COLUMNS)
        assertEquals(4, rows.size)
        rows.forEach { row -> row.forEach { assertTrue("row not level", abs(it.top.value - row[0].top.value) < 1f) } }
        rows.zipWithNext().forEach { (a, b) -> assertTrue("rows overlap", b[0].top >= a[0].bottom) }
        val gridLeft = rows[0].first().left; val gridRight = rows[0].last().right
        val lastMid = (rows.last().first().left + rows.last().last().right) / 2
        assertTrue("last row not centred", abs((lastMid - (gridLeft + gridRight) / 2).value) < 2f)
        assertEquals(0, rule.onAllNodesWithTag("space_tile_youtube", true).fetchSemanticsNodes().size - 1)
        rule.onNodeWithTag("space_tile_device_videos", true).performClick()
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        assertEquals(Shortcut.DEVICE_VIDEOS, opened)
        assertEquals(1, closed)
    }

    @Test fun e_addToolSheetRemovesAndAddsBack() {
        rule.setContent { MTPlayerTheme { SpaceSheet(onDismiss = {}, onOpen = {}) } }
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        rule.onNodeWithTag("space_add_tool", true).performClick()
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        rule.onNodeWithTag("space_edit_sheet", true).assertExists()
        rule.onNodeWithTag("space_remove_telegram", true).performScrollTo().performClick(); rule.waitForIdle()
        assertFalse(Shortcut.TELEGRAM in SpacePrefs.current(ctx))
        rule.onNodeWithTag("space_add_telegram", true).performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(Shortcut.TELEGRAM, SpacePrefs.current(ctx).last())
        assertEquals(15, SpacePrefs.current(ctx).size)
    }
}
