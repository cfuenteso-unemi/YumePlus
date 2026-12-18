/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r58

import androidx.media3.exoplayer.SeekParameters
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import org.junit.Assert.assertEquals
import org.junit.Test

/** r58 item 28a: saved files jump to the nearest key frame (no spinner); streams keep exact seeking. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class R58OfflineSeekTest {
    @Test fun savedFilesSeekToTheNearestKeyFrame() {
        assertEquals(SeekParameters.CLOSEST_SYNC, StreamMediaFactory.seekParametersFor("file:///storage/emulated/0/Yumeiro/a.mp4"))
        assertEquals(SeekParameters.CLOSEST_SYNC, StreamMediaFactory.seekParametersFor("content://media/external/video/media/12"))
        assertEquals(SeekParameters.CLOSEST_SYNC, StreamMediaFactory.seekParametersFor("/data/user/0/dev.asfakul.yumeiro/files/a.mkv"))
    }

    @Test fun streamsKeepExactSeeking() {
        assertEquals(SeekParameters.DEFAULT, StreamMediaFactory.seekParametersFor("https://cdn.example/v/master.m3u8"))
        assertEquals(SeekParameters.DEFAULT, StreamMediaFactory.seekParametersFor("http://127.0.0.1:8080/tg/1"))
    }
}
