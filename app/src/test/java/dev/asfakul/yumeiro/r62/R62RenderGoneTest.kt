/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r62

import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.asfakul.yumeiro.diagnostics.MemoryCeiling
import dev.asfakul.yumeiro.diagnostics.RenderGoneGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r62: a WebView whose client does not answer onRenderProcessGone takes the whole app down with the renderer
 * (Chromium aborts the browser process). Yumeiro's own WebViews answer it (SafeWebView); extension windows did not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R62RenderGoneTest {
    @Test fun aPlainClientIsWrappedAnAnsweringOneIsNot() {
        assertFalse(RenderGoneGuard.handlesRenderGone(WebViewClient()))
        assertFalse(RenderGoneGuard.handlesRenderGone(object : WebViewClient() {}))
        val answers = object : WebViewClient() {
            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?) = true
        }
        assertTrue(RenderGoneGuard.handlesRenderGone(answers))
        assertTrue(RenderGoneGuard.handlesRenderGone(RenderGoneGuard(WebViewClient())))
    }

    @Test fun theGuardForwardsTheInnerClient() {
        var asked = 0
        val inner = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) { asked++ }
        }
        RenderGoneGuard(inner).onPageFinished(null, "https://example.com/")
        assertEquals(1, asked)
    }

    /** The A35 had ~1 GB PSS at its death; the ceiling where Yumeiro drops caches itself. */
    @Test fun memoryCeilingScalesWithTheDevice() {
        assertEquals(384L, MemoryCeiling.ceilingMb(1_024))
        assertEquals(512L, MemoryCeiling.ceilingMb(2_048))
        assertEquals(768L, MemoryCeiling.ceilingMb(8_192))
    }
}
