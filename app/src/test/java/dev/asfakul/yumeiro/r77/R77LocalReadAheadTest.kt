/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import dev.asfakul.yumeiro.stream.LocalReadAheadDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r77 (TV run 51999705696): Media3's few-bytes-at-a-time sniff reads of a local file are served from 64 KB reads. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R77LocalReadAheadTest {
    private class Counting(private val data: ByteArray) : DataSource {
        var reads = 0
        private var pos = 0
        private var uri: Uri? = null
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun open(dataSpec: DataSpec): Long { uri = dataSpec.uri; pos = dataSpec.position.toInt(); return (data.size - pos).toLong() }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            reads++
            if (pos >= data.size) return C.RESULT_END_OF_INPUT
            val n = minOf(length, data.size - pos)
            System.arraycopy(data, pos, buffer, offset, n); pos += n
            return n
        }
        override fun getUri(): Uri? = uri
        override fun close() = Unit
    }

    private val data = ByteArray(200_000) { (it * 31 % 251).toByte() }

    private fun readAll(src: DataSource, step: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val b = ByteArray(step)
        while (true) { val n = src.read(b, 0, step); if (n == C.RESULT_END_OF_INPUT) break; out.write(b, 0, n) }
        return out.toByteArray()
    }

    @Test fun aLocalFileIsReadInBigChunksAndTheBytesStayTheSame() {
        val up = Counting(data)
        val src = LocalReadAheadDataSource(up)
        src.open(DataSpec(Uri.parse("file:///sdcard/disguised_wmv.mp4")))
        assertArrayEquals(data, readAll(src, 4))
        // 200 000 bytes in 4-byte reads were 50 000 system calls; now 4 (64 KB each) + the end.
        assertTrue("upstream reads ${up.reads}", up.reads <= 5)
    }

    @Test fun aSeekStartsAFreshBuffer() {
        val up = Counting(data)
        val src = LocalReadAheadDataSource(up)
        src.open(DataSpec(Uri.parse("file:///sdcard/a.mp4")))
        src.read(ByteArray(10), 0, 10)
        src.close()
        src.open(DataSpec.Builder().setUri(Uri.parse("file:///sdcard/a.mp4")).setPosition(150_000).build())
        val got = readAll(src, 7)
        assertArrayEquals(data.copyOfRange(150_000, data.size), got)
    }

    @Test fun networkDataPassesStraightThrough() {
        val up = Counting(data)
        val src = LocalReadAheadDataSource(up)
        src.open(DataSpec(Uri.parse("https://cdn.example/v.mp4")))
        val b = ByteArray(4)
        assertEquals(4, src.read(b, 0, 4))
        assertEquals(1, up.reads)
        assertTrue(LocalReadAheadDataSource.isLocalScheme("content"))
        assertTrue(LocalReadAheadDataSource.isLocalScheme(null))
    }
}
