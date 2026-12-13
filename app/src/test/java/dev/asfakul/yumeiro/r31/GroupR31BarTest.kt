/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.components.DockNavHeight
import dev.asfakul.yumeiro.ui.components.LocalReducedMotion
import dev.asfakul.yumeiro.ui.components.MTBottomBar
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** r31 §4: the capsule bar. Active = wide pill with filled icon and label; inactive = icon only. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class GroupR31BarTest {
    @get:Rule val rule = createComposeRule()

    private class Haptics : HapticFeedback {
        val ticks = mutableListOf<HapticFeedbackType>()
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { ticks += hapticFeedbackType }
    }

    private val defaultItems = NavPrefs.barItems(NavPrefs.Config())

    private fun width(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { it.right - it.left }

    private fun setBar(reduced: Boolean, haptics: Haptics, items: List<dev.asfakul.yumeiro.ui.navigation.BottomNavItem>, route: () -> String, onRoute: (String) -> Unit) {
        rule.setContent {
            MTPlayerTheme {
                CompositionLocalProvider(LocalReducedMotion provides reduced, LocalHapticFeedback provides haptics) {
                    MTBottomBar(currentRoute = route(), onNavigateToRoute = onRoute, items = items)
                }
            }
        }
    }

    @Test fun activeLinkIsAWidePillWithItsLabel() {
        var route by mutableStateOf(defaultItems[0].route)
        val h = Haptics()
        setBar(false, h, defaultItems, { route }) { route = it }
        rule.waitForIdle()
        rule.onNodeWithTag("nav_label_nav_tab_yumix", useUnmergedTree = true).assertExists()
        defaultItems.drop(1).forEach { rule.onNodeWithTag("nav_label_${it.testTag}", useUnmergedTree = true).assertDoesNotExist() }
        // Every link keeps one TalkBack name.
        defaultItems.forEach { rule.onNodeWithContentDescription(it.label).assertExists() }
        assertTrue("the lit link is wider than an icon-only link", width(defaultItems[0].testTag) > width(defaultItems[1].testTag) * 1.6f)
        rule.onNodeWithTag(defaultItems[0].testTag).assertIsSelected()

        rule.onNodeWithTag(defaultItems[2].testTag).performClick()
        rule.waitForIdle()
        assertEquals(defaultItems[2].route, route)
        rule.onNodeWithTag(defaultItems[2].testTag).assertIsSelected()
        rule.onNodeWithTag(defaultItems[0].testTag).assertIsNotSelected()
        rule.onNodeWithTag("nav_label_nav_tab_reading", useUnmergedTree = true).assertExists()
        assertEquals("one haptic tick per change", 1, h.ticks.size)
        rule.onNodeWithTag(defaultItems[2].testTag).performClick()
        rule.waitForIdle()
        assertEquals("tapping the open link: no tick", 1, h.ticks.size)
    }

    @Test fun pillGrowsSmoothlyAndJumpsWithReducedMotion() {
        var route by mutableStateOf(defaultItems[0].route)
        setBar(false, Haptics(), defaultItems, { route }) { route = it }
        rule.waitForIdle()
        val before = width(defaultItems[3].testTag)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag(defaultItems[3].testTag).performClick()
        val seen = mutableListOf<Float>()
        repeat(24) { rule.mainClock.advanceTimeByFrame(); seen += width(defaultItems[3].testTag).value }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val after = width(defaultItems[3].testTag).value
        assertTrue("grows: $before → $after", after > before.value * 1.6f)
        assertTrue("passes through sizes on the way: $seen", seen.filter { it > before.value + 2f && it < after - 2f }.distinct().size >= 3)
    }

    @Test fun reducedMotionJumps() {
        var route by mutableStateOf(defaultItems[0].route)
        setBar(true, Haptics(), defaultItems, { route }) { route = it }
        rule.waitForIdle()
        val start = width(defaultItems[1].testTag).value
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag(defaultItems[1].testTag).performClick()
        val seen = mutableListOf<Float>()
        repeat(24) { rule.mainClock.advanceTimeByFrame(); seen += width(defaultItems[1].testTag).value }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val end = width(defaultItems[1].testTag).value
        assertTrue("grew: $start → $end", end > start * 1.6f)
        assertTrue("reduced motion: no in-between widths: $seen", seen.none { it > start + 2f && it < end - 2f })
    }

    @Test fun customLinksScrollSideways() {
        val more = NavPrefs.Config(shortcuts = NavPrefs.Shortcut.offered().take(4))
        val items = NavPrefs.barItems(NavPrefs.sanitize(more))
        assertEquals(10, items.size)
        var route by mutableStateOf(items.last().route)
        setBar(false, Haptics(), items, { route }) { route = it }
        rule.waitForIdle()
        // The lit custom link at the end was brought into view inside the 360 dp screen.
        val b = rule.onNodeWithTag(items.last().testTag).getUnclippedBoundsInRoot()
        assertTrue("lit link visible: $b", b.right <= 360.dp && b.left >= 0.dp)
        rule.onNodeWithTag(items.last().testTag).assertIsSelected()
    }

    @Test fun barStaysCompact() {
        assertTrue("compact capsule", DockNavHeight <= 62.dp)
    }
}
