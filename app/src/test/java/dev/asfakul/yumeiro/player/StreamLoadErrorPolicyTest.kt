/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/**
 * r52 (api33-lowram run 49011278197): archive.org answered 502 after ~10 s. The loader retried each request 4 more
 * times and the player then re-prepared 3 more times, so the user saw "Reading video details…" for over 100 s and
 * no error. A dead server must surface within a few attempts.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class StreamLoadErrorPolicyTest {
    private val spec = DataSpec(Uri.parse("https://example.org/v.mp4"))

    private fun info(code: Int, count: Int) = LoadErrorHandlingPolicy.LoadErrorInfo(
        LoadEventInfo(LoadEventInfo.getNewId(), spec, 0L),
        MediaLoadData(C.DATA_TYPE_MEDIA),
        HttpDataSource.InvalidResponseCodeException(code, "HTTP $code", IOException("HTTP $code"), emptyMap(), spec, ByteArray(0)),
        count,
    )

    @Test fun serverErrorsAreRetriedTwiceByTheLoader() {
        val p = StreamLoadErrorPolicy()
        assertTrue(p.getRetryDelayMsFor(info(502, 1)) != C.TIME_UNSET)
        assertTrue(p.getRetryDelayMsFor(info(502, 2)) != C.TIME_UNSET)
        assertEquals(C.TIME_UNSET, p.getRetryDelayMsFor(info(502, 3)))
        assertEquals(C.TIME_UNSET, p.getRetryDelayMsFor(info(501, 1)))
    }

    @Test fun aDeadServerCostsAtMostSixRequests() {
        val p = StreamLoadErrorPolicy()
        var loaderAttempts = 1
        while (p.getRetryDelayMsFor(info(502, loaderAttempts)) != C.TIME_UNSET) loaderAttempts++
        val r = PlaybackRecovery(now = { 0L })
        val facts = ErrorFacts(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 502)
        var prepares = 1
        while (r.decide(facts, canRefresh = true, autoFormat = true) is RecoveryAction.Retry) prepares++
        assertTrue("$loaderAttempts loader attempts x $prepares prepares", loaderAttempts * prepares <= 6)
    }
}
