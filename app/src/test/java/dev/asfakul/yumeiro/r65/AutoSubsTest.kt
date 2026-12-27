/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r65

import dev.asfakul.yumeiro.subtitles.auto.AutoCues
import dev.asfakul.yumeiro.subtitles.auto.AutoModels
import dev.asfakul.yumeiro.subtitles.auto.WhisperRecogniser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** #109 item 5: recognised speech → timed cues, Whisper parts, Vosk's model index and its zips. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutoSubsTest {
    private fun w(t: String, s: Long, e: Long) = AutoCues.Word(t, s, e)

    @Test fun wordsSplitAtPausesSentenceEndsAndLength() {
        val words = listOf(w("hello", 0, 400), w("there.", 450, 900), w("how", 1000, 1200), w("are", 1250, 1400), w("you", 1450, 1700),
            w("after", 3000, 3300), w("a", 3350, 3400), w("pause", 3450, 3900))
        val cues = AutoCues.fromWords(words)
        assertEquals(listOf("hello there.", "how are you", "after a pause"), cues.map { it.text })
        assertEquals(0L, cues[0].startMs)
        assertEquals(1000L, cues[1].startMs)
        assertEquals(3000L, cues[2].startMs)
        // A cue stays readable for at least MIN_MS but never runs into the next one.
        assertTrue(cues.zipWithNext().all { (a, b) -> a.endMs <= b.startMs })
        val many = (0 until 40).map { i -> w("word$i", i * 300L, i * 300L + 250) }
        val long = AutoCues.fromWords(many)
        assertTrue(long.size > 1)
        assertTrue(long.all { it.text.replace('\n', ' ').length <= AutoCues.MAX_CHARS && it.endMs - it.startMs <= AutoCues.MAX_MS + AutoCues.MIN_MS })
    }

    @Test fun japaneseWordsJoinWithoutSpaces() {
        assertEquals("", AutoCues.joinerFor("ja"))
        assertEquals(" ", AutoCues.joinerFor("en"))
        assertEquals("こんにちは世界", AutoCues.fromWords(listOf(w("こんにちは", 0, 500), w("世界", 520, 900)), "").single().text)
    }

    @Test fun voskAndWhisperJsonAreRead() {
        val vosk = """{"result":[{"conf":1.0,"end":1.02,"start":0.51,"word":"one"},{"conf":0.9,"end":1.5,"start":1.05,"word":"two"}],"text":"one two"}"""
        assertEquals(listOf(w("one", 510, 1020), w("two", 1050, 1500)), AutoCues.voskWords(vosk))
        assertEquals(emptyList<AutoCues.Word>(), AutoCues.voskWords("""{"text":""}"""))
        val whisper = """{"language":"english","segments":[{"start":0.0,"end":2.5,"text":" Hello world."},{"start":2.5,"end":2.6,"text":" Hi."},{"start":3,"end":4,"text":"  "}]}"""
        val cues = AutoCues.whisperSegments(whisper, offsetMs = 600_000)
        assertEquals(listOf("Hello world.", "Hi."), cues.map { it.text })
        assertEquals(600_000L, cues[0].startMs)
        assertEquals(602_500L, cues[1].startMs)
        assertTrue("a short segment still shows long enough", cues[1].endMs - cues[1].startMs >= AutoCues.MIN_MS)
        val split = AutoCues.splitLong(0, 10_000, (1..40).joinToString(" ") { "word" })
        assertTrue(split.size >= 2)
        assertEquals(0L, split.first().startMs)
        assertEquals(10_000L, split.last().endMs)
    }

    @Test fun wavHeaderAndPartSizes() {
        val h = AutoCues.wavHeader(32_000)
        assertEquals("RIFF", String(h, 0, 4))
        assertEquals("WAVE", String(h, 8, 4))
        assertEquals(32_036, java.nio.ByteBuffer.wrap(h, 4, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int)
        assertEquals(16_000, java.nio.ByteBuffer.wrap(h, 24, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int)
        assertEquals(1_000L, AutoCues.msOf(32_000))
        assertTrue("a part fits every provider's 25 MB", WhisperRecogniser.HARD_BYTES + 44 < 25L * 1024 * 1024)
        assertEquals(0.0, WhisperRecogniser.rms(ByteArray(64), 64), 0.0)
        val loud = ByteArray(64) { i -> if (i % 2 == 1) 0x40 else 0 }
        assertTrue(WhisperRecogniser.rms(loud, 64) > 10_000)
    }

    @Test fun modelIndexKeepsCurrentSmallModelsOnePerLanguage() {
        val json = """[
          {"lang":"en-us","name":"vosk-model-small-en-us-0.15","type":"small","obsolete":"false","url":"https://alphacephei.com/vosk/models/a.zip","md5":"aa","size_text":"39.3MiB"},
          {"lang":"en-us","name":"vosk-model-en-us-0.22","type":"big","obsolete":"false","url":"https://alphacephei.com/vosk/models/b.zip","md5":"bb","size_text":"1.8GiB"},
          {"lang":"ja","name":"vosk-model-small-ja-0.22","type":"small","obsolete":"false","url":"https://alphacephei.com/vosk/models/c.zip","md5":"cc","size_text":"47.4MiB"},
          {"lang":"cn","name":"vosk-model-small-cn-0.3","type":"small","obsolete":"true","url":"https://alphacephei.com/vosk/models/d.zip","md5":"dd","size_text":"1MiB"},
          {"lang":"cn","name":"vosk-model-small-cn-0.22","type":"small","obsolete":"false","url":"https://alphacephei.com/vosk/models/e.zip","md5":"ee","size_text":"41.9MiB"},
          {"lang":"de","name":"insecure","type":"small","obsolete":"false","url":"http://example.com/f.zip","md5":"ff","size_text":"1MiB"}
        ]"""
        val m = AutoModels.parseIndex(json)
        assertEquals(listOf("en", "ja", "zh"), m.map { it.lang })
        assertEquals("vosk-model-small-cn-0.22", m.first { it.lang == "zh" }.name)
        assertEquals(emptyList<AutoModels.Model>(), AutoModels.parseIndex("not json"))
    }

    @Test fun modelZipUnpacksIntoItsFolderAndRefusesEscapes() {
        val tmp = kotlin.io.path.createTempDirectory("vosk").toFile()
        try {
            val zip = File(tmp, "m.zip")
            ZipOutputStream(zip.outputStream()).use { z ->
                z.putNextEntry(ZipEntry("vosk-model-x/")); z.closeEntry()
                z.putNextEntry(ZipEntry("vosk-model-x/am/final.mdl")); z.write("model".toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry("vosk-model-x/conf/model.conf")); z.write("conf".toByteArray()); z.closeEntry()
            }
            AutoModels.unzip(zip, tmp, "vosk-model-x")
            assertEquals("model", File(tmp, "vosk-model-x/am/final.mdl").readText())
            assertEquals("conf", File(tmp, "vosk-model-x/conf/model.conf").readText())
            val bad = File(tmp, "bad.zip")
            ZipOutputStream(bad.outputStream()).use { z -> z.putNextEntry(ZipEntry("top/../../escape.txt")); z.write(1); z.closeEntry() }
            val refused = runCatching { AutoModels.unzip(bad, tmp, "bad") }.isFailure
            assertTrue("an entry outside the model folder is refused", refused)
            assertTrue(!File(tmp.parentFile, "escape.txt").exists())
        } finally { tmp.deleteRecursively() }
    }
}
