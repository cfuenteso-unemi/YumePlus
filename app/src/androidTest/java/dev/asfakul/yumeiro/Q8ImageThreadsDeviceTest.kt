/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.drawable.ColorDrawable
import android.os.Process
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.decode.DecodeResult
import coil.decode.Decoder
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Q8 (r52, low-end smoothness): posters must be decoded below the UI in priority, so a fling full of new posters
 * doesn't take CPU from drawing the frame. The app's own image loader decodes a real file; the decoder notes the
 * Linux priority (nice) of the thread it runs on. Before the fix the decode ran on a Dispatchers.IO thread at
 * nice 0 (the default, same as normal app work). Log tag YuQ8.
 */
@RunWith(AndroidJUnit4::class)
class Q8ImageThreadsDeviceTest {
    @Test fun a_postersAreDecodedBelowTheUi(): Unit = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(ctx.cacheDir, "q8_probe.bin").apply { writeBytes(ByteArray(64) { it.toByte() }) }
        var thread = ""; var nice = Int.MIN_VALUE
        val probe = Decoder.Factory { result, _, _ ->
            Decoder {
                thread = Thread.currentThread().name; nice = Process.getThreadPriority(Process.myTid())
                result.source.close()
                DecodeResult(ColorDrawable(0), false)
            }
        }
        val req = ImageRequest.Builder(ctx).data(file).decoderFactory(probe)
            .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build()
        val res = Coil.imageLoader(ctx).execute(req)
        Log.i("YuQ8", "Q8 decode thread=$thread nice=$nice ui=${Process.getThreadPriority(Process.myTid())} result=${res::class.simpleName}")
        assertTrue("the probe decoded (${res::class.simpleName})", res is SuccessResult)
        assertTrue("decoding runs below the UI in priority (thread=$thread nice=$nice)", nice >= 1)
        Log.i("YuQ8", "Q8_RESULT PASS")
    }
}
