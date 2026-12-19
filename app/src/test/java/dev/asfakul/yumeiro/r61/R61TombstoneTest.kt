/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r61

import dev.asfakul.yumeiro.diagnostics.TombstoneText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * r61: native crash records are tombstones in protobuf form (AOSP debuggerd/proto/tombstone.proto). 2.7.1 saved them as
 * text, which destroyed every number. The bytes here are written with the wire format and field numbers of that file.
 */
class R61TombstoneTest {
    private fun varint(o: ByteArrayOutputStream, v: Long) { var x = v; while (x and 0x7fL.inv() != 0L) { o.write(((x and 0x7f) or 0x80).toInt()); x = x ushr 7 }; o.write(x.toInt()) }
    private fun num(o: ByteArrayOutputStream, field: Int, v: Long) { varint(o, (field shl 3).toLong()); varint(o, v) }
    private fun bytes(o: ByteArrayOutputStream, field: Int, b: ByteArray) { varint(o, ((field shl 3) or 2).toLong()); varint(o, b.size.toLong()); o.write(b) }
    private fun str(o: ByteArrayOutputStream, field: Int, s: String) = bytes(o, field, s.toByteArray())
    private fun msg(build: (ByteArrayOutputStream) -> Unit) = ByteArrayOutputStream().also(build).toByteArray()

    private fun frame(fn: String, file: String, pc: Long) = msg { num(it, 1, pc); str(it, 4, fn); num(it, 5, 16); str(it, 6, file) }
    private fun thread(id: Int, name: String, vararg frames: ByteArray) = msg { t ->
        num(t, 1, id.toLong()); str(t, 2, name)
        bytes(t, 3, msg { r -> str(r, 1, "x0"); num(r, 2, 123456789L) }) // a register, skipped
        frames.forEach { bytes(t, 4, it) }
    }
    private fun entry(id: Int, thread: ByteArray) = msg { num(it, 1, id.toLong()); bytes(it, 2, thread) }

    private fun tombstone(withSender: Boolean, crashTid: Int = 30321): ByteArray = msg { o ->
        num(o, 1, 1) // ARM64
        str(o, 2, "samsung/a35xjvxx/a35x:14/UP1A.231005.007/A356EXXU1AXBB:user/release-keys")
        num(o, 5, 30319); num(o, 6, crashTid.toLong()); num(o, 7, 10259)
        bytes(o, 10, msg { s ->
            num(s, 1, 6); str(s, 2, "SIGABRT"); num(s, 3, -1L); str(s, 4, "SI_QUEUE")
            if (withSender) { num(s, 5, 1); num(s, 6, 1000); num(s, 7, 1234) }
        })
        str(o, 14, "Scudo ERROR: out of memory trying to allocate 268435456 bytes")
        bytes(o, 16, entry(30319, thread(30319, "asfakul.yumeiro", frame("pthread_cond_wait", "/apex/com.android.runtime/lib64/bionic/libc.so", 0x7a10))))
        bytes(o, 16, entry(30321, thread(30321, "VizWebView", frame("abort", "/apex/com.android.runtime/lib64/bionic/libc.so", 0x5c1f0))))
        num(o, 20, 1543)
    }

    @Test fun theCrashingThreadComesFirstWithSignalAndAbortMessage() {
        val bytes = tombstone(withSender = false)
        assertTrue(TombstoneText.looksLikeTombstone(bytes))
        val text = TombstoneText.decode(bytes)!!
        assertTrue(text, text.contains("SIGABRT (6)"))
        assertTrue(text, text.contains("SI_QUEUE"))
        assertTrue(text, text.contains("sent from inside the app"))
        assertTrue(text, text.contains("crashing thread 30321 (VizWebView)"))
        assertTrue(text, text.contains("Abort message: Scudo ERROR: out of memory"))
        assertTrue(text, text.contains("up 1543 s"))
        val crash = text.indexOf("--- Crashing thread 30321 \"VizWebView\" ---")
        val main = text.indexOf("--- Thread 30319 \"asfakul.yumeiro\" ---")
        assertTrue(text, crash in 0 until main)
        assertTrue(text, text.contains("libc.so (abort+16)"))
        assertTrue(text, text.contains("pc 5c1f0"))
    }

    @Test fun aSignalFromAnotherProcessNamesItsSender() {
        val text = TombstoneText.decode(tombstone(withSender = true))!!
        assertTrue(text, text.contains("sent by pid 1234 uid 1000"))
    }

    @Test fun aSignalWithNoCrashingThreadInTheRecordSaysSo() {
        val text = TombstoneText.decode(tombstone(withSender = false, crashTid = 99))!!
        assertTrue(text, text.contains("The crashing thread is not in the record"))
        assertEquals(2, Regex("--- Thread ").findAll(text).count())
    }

    @Test fun plainTextAndCutOffRecordsAreLeftAlone() {
        assertFalse(TombstoneText.looksLikeTombstone("----- pid 123 at 2026-12-19 -----\nCmd line: dev.asfakul.yumeiro".toByteArray()))
        val cut = tombstone(withSender = false).copyOf(40)
        // A cut-off record never throws; whatever it can read comes back (or null when that is nothing).
        TombstoneText.decode(cut)
        assertNull(TombstoneText.decode(byteArrayOf(0x08, 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte())))
    }
}
