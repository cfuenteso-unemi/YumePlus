/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.APIHolder
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Q11 (r52): "DoFlix didn't load: No content to map due to end-of-input". DoFlix's server answers this network with an
 * empty page (HTTP 500, empty body, seen from outside the extension in HANDOVER K/L); its own client then hands Jackson
 * nothing. Yumeiro can't make that server answer, but the notice must say what happened in plain words, not the
 * parser's. Real extension, real network. If DoFlix's home loads here the case can't be shown and the test is skipped.
 */
@RunWith(AndroidJUnit4::class)
class Q11EmptyAnswerDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun doFlixEmptyAnswerIsSaidPlainly() = runBlocking<Unit> {
        ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
        val before = APIHolder.allProviders.map { it.name }.toSet()
        ExtensionManager.installFromUrl(ctx, URL, dev.asfakul.yumeiro.online.ExtensionReview.Mode.AUTO)
        val api = APIHolder.allProviders.firstOrNull { it.name !in before && it.name.contains("flix", true) }
            ?: APIHolder.allProviders.first { it.name.contains("doflix", true) }
        val home = runCatching { OnlineRepository.home(api, force = true) }
        val e = home.exceptionOrNull()
        val raw = generateSequence(e) { it.cause }.joinToString(" <- ") { "${it.javaClass.simpleName}: ${it.message?.take(120)}" }
        Log.i("YuQ11", "home ${if (e == null) "OK ${home.getOrNull()?.size} rows" else "FAILED $raw"}")
        assumeTrue("DoFlix loaded on this network; the empty answer can't be shown here", e != null &&
            "No content to map" in raw)
        val shown = OnlineErrors.friendly(e!!)
        Log.i("YuQ11", "Q11 shown: $shown")
        assertFalse("parser words shown: $shown", "No content to map" in shown || "end-of-input" in shown)
        assertEquals(ctx.getString(R.string.the_site_sent_an_empty_answer), shown)
        Log.i("YuQ11", "Q11_RESULT PASS")
    }

    private companion object {
        const val URL = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/DoFlixProvider.cs3"
    }
}
