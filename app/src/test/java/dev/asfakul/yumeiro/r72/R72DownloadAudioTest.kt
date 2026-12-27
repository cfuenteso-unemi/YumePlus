/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import android.media.MediaFormat
import androidx.media3.datasource.FileDataSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.inspector.MediaExtractorCompat
import dev.asfakul.yumeiro.online.download.MediaMux
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * r72 item 42 (owner: "downloaded anime episodes have no audio"). An HLS download joins every segment into one TS
 * file, then turns it into MP4. Streams from anime sites often splice in a part made by another encoder: a short
 * video-only intro (its own program table, no audio) or a part whose tracks use other PIDs, after
 * #EXT-X-DISCONTINUITY. The player reads each segment on its own and plays sound; the joined file must too.
 * Assets (ffmpeg testsrc + sine): bumper.ts (H.264 only, PID 0x1E1), main_0/1.ts (H.264 0x100 + AAC 0x101, 3 s each),
 * pid2.ts (H.264 0x200 + AAC 0x201, 3 s).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R72DownloadAudioTest {
    private val dir = File(System.getProperty("java.io.tmpdir"), "r72dl-${System.nanoTime()}").apply { mkdirs() }

    private fun joined(name: String, vararg parts: String): File = File(dir, name).apply {
        outputStream().use { o -> parts.forEach { p -> R72DownloadAudioTest::class.java.classLoader!!.getResourceAsStream("r72dl/$p")!!.use { it.copyTo(o) } } }
    }

    /** mime → (samples, first sample µs, last sample µs) of [f]. */
    private fun stats(f: File): Map<String, Triple<Int, Long, Long>> {
        val ex = MediaExtractorCompat(DefaultExtractorsFactory(), FileDataSource.Factory())
        try {
            ex.setDataSource(f.absolutePath)
            val mimes = (0 until ex.trackCount).map { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty() }
            mimes.indices.forEach { ex.selectTrack(it) }
            val n = IntArray(mimes.size); val first = LongArray(mimes.size) { Long.MAX_VALUE }; val last = LongArray(mimes.size)
            while (ex.sampleTrackIndex >= 0) {
                val t = ex.sampleTrackIndex; n[t]++
                first[t] = minOf(first[t], ex.sampleTime); last[t] = maxOf(last[t], ex.sampleTime); ex.advance()
            }
            return mimes.indices.associate { mimes[it] to Triple(n[it], first[it], last[it]) }
        } finally { ex.release() }
    }

    /**
     * Runs the worker's own step ([MediaMux.tsToMp4]; [mp4] false = the "keep TS" path) on [ts], then checks the
     * file: an audio track with at least [audioSec] s of AAC, at least [videoSec] s of picture, audio and picture
     * starting together.
     */
    private fun check(label: String, ts: File, audioSec: Double, videoSec: Double, mp4: Boolean = true) {
        val kept = MediaMux.tsToMp4(ts, enabled = mp4, freeBytes = Long.MAX_VALUE)
        val s = stats(ts)
        val audio = s.entries.firstOrNull { it.key.startsWith("audio/") }?.value
        val video = s.entries.firstOrNull { it.key.startsWith("video/") }?.value
        // AAC: 1024 samples per frame at 44.1 kHz; video: 25 fps.
        val aSec = (audio?.first ?: 0) * 1024 / 44_100.0
        val vSec = (video?.first ?: 0) / 25.0
        println("R72DL $label container=$kept tracks=$s audioSec=$aSec videoSec=$vSec")
        assertTrue("$label: container $kept", kept == if (mp4) "mp4" else "ts")
        assertTrue("$label: no audio track ($s)", audio != null)
        assertTrue("$label: audio covers only ${"%.1f".format(aSec)} s ($s)", aSec >= audioSec)
        assertTrue("$label: video covers only ${"%.1f".format(vSec)} s ($s)", vSec >= videoSec)
        assertTrue("$label: audio and picture start ${(audio!!.second - video!!.second) / 1000} ms apart ($s)", kotlin.math.abs(audio.second - video.second) < 200_000)
    }

    @Test fun plainStreamKeepsAudio() = check("plain", joined("plain.ts", "main_0.ts", "main_1.ts"), 5.5, 5.5)
    @Test fun silentIntroFirst() = check("intro", joined("intro.ts", "bumper.ts", "main_0.ts", "main_1.ts"), 5.5, 5.5)
    @Test fun otherEncoderAfterwards() = check("pid", joined("pid.ts", "main_0.ts", "main_1.ts", "pid2.ts"), 8.5, 8.5)
    @Test fun silentIntroKeptAsTs() = check("intro-ts", joined("intro2.ts", "bumper.ts", "main_0.ts", "main_1.ts"), 5.5, 5.5, mp4 = false)
    @Test fun otherEncoderKeptAsTs() = check("pid-ts", joined("pid2j.ts", "main_0.ts", "main_1.ts", "pid2.ts"), 8.5, 8.5, mp4 = false)
}
