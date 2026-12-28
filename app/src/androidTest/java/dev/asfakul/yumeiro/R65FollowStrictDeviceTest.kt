/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.notify.Reminders
import dev.asfakul.yumeiro.ui.screens.extras.FollowCard
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicLong

/**
 * 22-Dec item 36 (owner decision 2026-12-23): the follow card is strict. Back, a swipe down and "Later" do not
 * close it; it closes by itself [Reminders.FOLLOW_COUNTDOWN_S] seconds after a community link was opened.
 */
@RunWith(AndroidJUnit4::class)
class R65FollowStrictDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun strictCardClosesOnlyTenSecondsAfterALink() {
        val closedAt = AtomicLong(0L)
        compose.setContent { MTPlayerTheme { FollowCard(onClose = { closedAt.compareAndSet(0L, SystemClock.elapsedRealtime()) }) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("reminder_follow", true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("no Later button", compose.onAllNodesWithTag("reminder_follow_later", true).fetchSemanticsNodes().isEmpty())
        for (id in listOf("telegram_channel", "telegram_group", "discord", "facebook", "instagram")) {
            assertEquals("button $id", 1, compose.onAllNodesWithTag("follow_$id", true).fetchSemanticsNodes().size)
        }
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        compose.onNodeWithTag("reminder_follow", true).performTouchInput { swipeDown() }
        compose.waitForIdle()
        compose.onNodeWithTag("reminder_follow", true).assertIsDisplayed()
        assertEquals("Back and a swipe do not close it", 0L, closedAt.get())
        val tapped = SystemClock.elapsedRealtime()
        compose.onNodeWithTag("follow_discord", true).performClick()
        // The link opens another app; the countdown runs on the wall clock while Yumeiro is behind it.
        // The card's own timer is a composition coroutine: waitUntil drives the test clock while real time passes
        // (a plain sleep froze it, so the card never got to count).
        runCatching { compose.waitUntil(25_000) { closedAt.get() != 0L } }
        val after = closedAt.get() - tapped
        Log.i("MTDeviceTest", "R65FollowStrict: closed $after ms after the link")
        assertFalse("closed by itself after the link", closedAt.get() == 0L)
        assertTrue("about ${Reminders.FOLLOW_COUNTDOWN_S} s after the link (was $after ms)", after in 9_000L..16_000L)
    }
}
