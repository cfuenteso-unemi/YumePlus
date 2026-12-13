/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.security.Privacy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.net.Socket

/**
 * G12 "widget data updates" (deferred from OMT-8): the placed widget follows the watch history.
 * The widget is hosted by Robolectric's AppWidgetManager; every update the app sends is applied to
 * the hosted view, which is what a launcher shows.
 *
 * r51 (P0 flake): Robolectric applies an update on the thread that sends it, here the widget's IO render
 * thread, one view at a time, while the test reads the views on the main thread. A read could see the new
 * title next to the old subtitle (CI 48948066107: empty title, subtitle still "E1 · Demo"). A launcher
 * applies an update in one go on its own thread, so the app never shows that mix. Every check now waits
 * for the title and the subtitle together ([awaitShown]); the expected states are as strict as before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContinueWidgetUpdatesTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private var id = 0

    @Before fun place() {
        OnlineHistory.clear(ctx)
        Privacy.setIncognito(ctx, false)
        id = shadowOf(AppWidgetManager.getInstance(ctx)).createWidget(ContinueWidget::class.java, R.layout.widget_continue)
        ContinueWidget.refresh(ctx)
        awaitTitle(ctx.getString(R.string.widget_empty_title))
    }

    @After fun tidy() { Privacy.setIncognito(ctx, false); OnlineHistory.clear(ctx) }

    private fun view(): View = shadowOf(AppWidgetManager.getInstance(ctx)).getViewFor(id)
    private fun title() = view().findViewById<TextView>(R.id.widget_title).text.toString()
    private fun subtitle() = view().findViewById<TextView>(R.id.widget_subtitle).text.toString()

    /** What the widget shows, title and subtitle read together. */
    private data class Shown(val title: String, val subtitle: String)
    private fun shown() = Shown(title(), subtitle())

    /**
     * Waits until the widget shows [want] as its title and a subtitle that passes [subtitleOk], both in the
     * same read, so a half-applied update (new title, old subtitle) is never taken as the final state.
     */
    private fun awaitShown(want: String, why: String = "any", ms: Long = 5_000, subtitleOk: (String) -> Boolean = { true }): Shown {
        val end = System.currentTimeMillis() + ms
        var last = shown()
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            last = shown()
            if (last.title == want && subtitleOk(last.subtitle)) return last
            Thread.sleep(25)
        }
        throw AssertionError("widget never showed title \"$want\" with subtitle $why; last shown: $last")
    }
    private fun awaitTitle(want: String, ms: Long = 5_000) { awaitShown(want, ms = ms) }
    private fun awaitHidden() = awaitShown(ctx.getString(R.string.widget_empty_title), "containing \"Hidden\"") { it.contains("Hidden") }

    private fun detail(name: String, poster: String? = null) = OnlineDetail(
        "Demo", "https://x/$name", name, OnlineKind.SERIES, "TvSeries", poster, null, emptyMap(), null, 2020,
        emptyList(), null, null, null, null, emptyMap(), emptyMap(), emptyList(),
    )
    private fun ep(n: Int) = OnlineEpisode("ep-$n", null, 1, n, null, null, 24)

    @Test fun showsTheLastWatchedTitleAndItsProgress() {
        OnlineHistory.record(ctx, detail("Frieren"), "", ep(1), 300_000, 1_200_000)
        awaitShown("Frieren", "starting with \"E1\"") { it.startsWith("E1") }
        assertEquals(View.VISIBLE, view().findViewById<View>(R.id.widget_progress).visibility)
    }

    @Test fun aTitlePlayedAgainAfterRemovalComesBack() {
        // remove() refreshed the widget to empty; the next save of the same title was throttled for
        // 2 minutes (same key), so the widget stayed empty while the title was playing.
        OnlineHistory.record(ctx, detail("Frieren"), "", ep(1), 300_000, 1_200_000)
        awaitTitle("Frieren")
        OnlineHistory.remove(ctx, "Demo", "https://x/Frieren")
        awaitTitle(ctx.getString(R.string.widget_empty_title))
        OnlineHistory.record(ctx, detail("Frieren"), "", ep(1), 310_000, 1_200_000)
        awaitTitle("Frieren")
    }

    @Test fun theNextEpisodeShowsAtOnce() {
        OnlineHistory.record(ctx, detail("Frieren"), "", ep(1), 1_150_000, 1_200_000)
        awaitTitle("Frieren")
        OnlineHistory.record(ctx, detail("Frieren"), "", ep(2), 5_000, 1_200_000)
        awaitShown("Frieren", "starting with \"E2\" (still shows the old episode?)") { it.startsWith("E2") }
    }

    @Test fun incognitoHidesAndRestores() {
        OnlineHistory.record(ctx, detail("Frieren"), "", ep(1), 300_000, 1_200_000)
        awaitTitle("Frieren")
        Privacy.setIncognito(ctx, true)
        awaitHidden()
        // Once hidden it stays hidden: no older render may repaint the title over it.
        val until = System.currentTimeMillis() + 500
        while (System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("incognito widget repainted", ctx.getString(R.string.widget_empty_title), title())
            Thread.sleep(25)
        }
        assertTrue(subtitle(), subtitle().contains("Hidden"))
        Privacy.setIncognito(ctx, false)
        awaitShown("Frieren", "starting with \"E1\"") { it.startsWith("E1") }
    }

    /**
     * r51: the flake above, repeated. 200 incognito on/off cycles; every cycle must reach the complete hidden
     * state and then the complete title state again. With the old read (title first, subtitle on its own) this
     * found the half-applied update; see the class note.
     */
    @Test fun incognitoOnOffManyTimesAlwaysShowsACompleteState() {
        OnlineHistory.record(ctx, detail("Frieren"), "", ep(1), 300_000, 1_200_000)
        awaitShown("Frieren", "starting with \"E1\"") { it.startsWith("E1") }
        repeat(200) { cycle ->
            Privacy.setIncognito(ctx, true)
            val hidden = awaitHidden()
            assertTrue("cycle $cycle: $hidden", hidden.subtitle.contains("Hidden"))
            Privacy.setIncognito(ctx, false)
            val back = awaitShown("Frieren", "starting with \"E1\"") { it.startsWith("E1") }
            assertTrue("cycle $cycle: $back", back.subtitle.startsWith("E1"))
        }
    }

    @Test fun aSlowPosterNeverPaintsAnOlderStateOverANewerOne() {
        // A server that accepts and never answers: the poster load waits for its 8 s timeout.
        ServerSocket(0).use { server ->
            val held = mutableListOf<Socket>()
            val acceptor = Thread { runCatching { while (true) held += server.accept() } }.apply { isDaemon = true; start() }
            OnlineHistory.record(ctx, detail("Frieren", "http://127.0.0.1:${server.localPort}/p.jpg"), "", ep(1), 300_000, 1_200_000)
            Thread.sleep(500) // the render for Frieren is now waiting on the poster
            OnlineHistory.remove(ctx, "Demo", "https://x/Frieren")
            awaitTitle(ctx.getString(R.string.widget_empty_title))
            // Let the old render's poster time out; it must not bring the removed title back.
            val end = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < end) {
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals("a stale render repainted a removed title", ctx.getString(R.string.widget_empty_title), title())
                Thread.sleep(100)
            }
            acceptor.interrupt(); held.forEach { runCatching { it.close() } }
        }
    }
}
