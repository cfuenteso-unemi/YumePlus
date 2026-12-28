/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.AudioLabels
import dev.asfakul.yumeiro.stream.StreamAudio
import dev.asfakul.yumeiro.ui.screens.video.AudioTrackDialog
import dev.asfakul.yumeiro.ui.screens.video.AudioTrackInfo
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 22-Dec item 26: a dub given as a separate audio file shows by its source's name in the Audio menu. A real video and
 * a real WAV merged the way Yumeiro plays them (MergingMediaSource), on the device's ExoPlayer; then the menu with one
 * sound says "No dub on this source". Log tag R71_DUBS, RESULT_DUBS PASS.
 */
@RunWith(AndroidJUnit4::class)
class R71DubTracksDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext

    private fun wav(out: File) {
        val rate = 16_000; val n = rate * 3
        val b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVE".toByteArray()).put("fmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(n * 2)
        for (i in 0 until n) b.putShort((Math.sin(2 * Math.PI * 330 * i / rate) * 6000).toInt().toShort())
        out.parentFile?.mkdirs(); out.writeBytes(b.array())
    }

    @Test fun dubTrackIsNamed() {
        val dir = File(ctx.cacheDir, "r71dubs").apply { mkdirs() }
        val video = File(dir, "v.mp4"); inst.context.assets.open("r57_longgop720.mp4").use { i -> video.outputStream().use { i.copyTo(it) } }
        val dub = File(dir, "dub-en.wav"); wav(dub)
        val dubUrl = Uri.fromFile(dub).toString()
        AudioLabels.note(dubUrl, "English")
        val separate = listOf(AudioLabels.audio(dubUrl, emptyMap()))
        assertEquals("en", separate[0].language)

        val named = mutableListOf<StreamAudio?>()
        var groups = 0
        val ready = CountDownLatch(1)
        lateinit var player: ExoPlayer
        inst.runOnMainSync {
            player = ExoPlayer.Builder(ctx).build()
            val f = DefaultMediaSourceFactory(ctx)
            player.setMediaSource(MergingMediaSource(true, f.createMediaSource(MediaItem.fromUri(Uri.fromFile(video))), f.createMediaSource(MediaItem.fromUri(dubUrl))))
            player.addListener(object : Player.Listener {
                override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                    val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                    if (audio.isEmpty()) return
                    groups = audio.size
                    named.clear(); audio.forEach { g -> named += AudioLabels.separateFor(g.mediaTrackGroup.id, separate) }
                    Log.i("R71_DUBS", "audio groups ${audio.map { it.mediaTrackGroup.id }}")
                    ready.countDown()
                }
            })
            player.volume = 0f
            player.prepare()
        }
        assertTrue("the player never listed its tracks", ready.await(30, TimeUnit.SECONDS))
        inst.runOnMainSync { player.release() }
        assertTrue("no audio group", groups >= 1)
        assertEquals("the separate file is named", "English", named.filterNotNull().singleOrNull()?.label)
        Log.i("R71_DUBS", "NAMED PASS groups=$groups")

        // One sound: the menu says there is no dub instead of hiding it.
        rule.setContent {
            MTPlayerTheme {
                AudioTrackDialog(listOf(AudioTrackInfo(0, 0, "ja", "Japanese", 2, 48_000, isSelected = true, codec = "AAC")),
                    onSelectTrack = { _, _ -> }, onDismiss = {}, onAiDub = {}, dubReady = false)
            }
        }
        assertTrue(rule.onAllNodesWithTag("audio_no_dub", true).fetchSemanticsNodes().isNotEmpty())
        dir.deleteRecursively()
        Log.i("R71_DUBS", "RESULT_DUBS PASS")
    }
}
