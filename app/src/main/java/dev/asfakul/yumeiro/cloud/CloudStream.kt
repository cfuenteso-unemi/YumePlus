/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import dev.asfakul.yumeiro.stream.local.ByteSource
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * r53 item 27 (8): a YTG Cloud file as one [ByteSource] for the local stream server: its TDMP1 parts read as one
 * file ([Parts]) and, for TDENC2 files, decrypted chunk by chunk ([Decrypt]), so play and seek never need the whole
 * file. Also seals one upload part ([sealPart]).
 */
object CloudStream {
    /** Parts read back to back as one file. */
    class Parts(private val parts: List<ByteSource>, override val mimeType: String) : ByteSource {
        private val starts = parts.runningFold(0L) { a, p -> a + p.length }
        override val length: Long = starts.last()

        override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
            if (position >= length) return -1
            val i = starts.indexOfLast { it <= position }.coerceAtMost(parts.lastIndex)
            val local = position - starts[i]
            val n = minOf(count.toLong(), parts[i].length - local).toInt()
            return parts[i].read(local, buffer, offset, n)
        }

        override fun begin(start: Long) = parts.forEach { it.begin(start) }
        override fun release(position: Long) = parts.forEach { it.release(position) }
    }

    /** r62: a TDENC2 chunk that failed its check (wrong key, or the part was changed, moved or cut). */
    class BadChunk(cause: java.security.GeneralSecurityException) : IOException("YTG Cloud part doesn't open", cause)

    /** A TDENC2 file ([enc]) read as its plain bytes. One chunk is kept, so reads in a row cost one decrypt. */
    class Decrypt(private val enc: ByteSource, private val key: ByteArray, private val header: CloudCrypt.Header, override val mimeType: String) : ByteSource {
        override val length: Long = CloudCrypt.plainSize(enc.length)
        private val chunks = CloudCrypt.chunks(length)
        private var cachedIndex = -1L
        private var cached = ByteArray(0)
        private val lock = Any()

        override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
            if (position >= length) return -1
            val index = position / CloudCrypt.CHUNK
            val plain = synchronized(lock) { chunk(index) }
            val inChunk = (position - index * CloudCrypt.CHUNK).toInt()
            val n = minOf(count, plain.size - inChunk)
            System.arraycopy(plain, inChunk, buffer, offset, n)
            return n
        }

        private fun chunk(index: Long): ByteArray {
            if (index == cachedIndex) return cached
            val at = CloudCrypt.HEADER + index * (CloudCrypt.CHUNK + CloudCrypt.TAG)
            val size = minOf((CloudCrypt.CHUNK + CloudCrypt.TAG).toLong(), enc.length - at).toInt()
            val sealed = ByteArray(size)
            var got = 0
            while (got < size) {
                val n = enc.read(at + got, sealed, got, size - got)
                if (n <= 0) throw IOException("YTG Cloud part ended early")
                got += n
            }
            // r62 crash: a chunk that doesn't open (wrong key, a changed or mixed-up part) threw a GeneralSecurityException
            // on the loopback server's thread, which only catches IOException: the app closed. It is an IOException now
            // (the player shows its error); [BadChunk.cause] still tells a wrong passphrase apart.
            cached = try {
                CloudCrypt.openChunk(key, header, index, sealed, index == chunks - 1)
            } catch (e: java.security.GeneralSecurityException) {
                throw BadChunk(e)
            }
            cachedIndex = index
            return cached
        }

        override fun begin(start: Long) = enc.begin(start)
        override fun release(position: Long) = enc.release(position)
    }

    /** A local file as a [ByteSource] (tests, and files still on the phone). */
    class Local(private val file: File, override val mimeType: String) : ByteSource {
        override val length: Long = file.length()
        override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int =
            RandomAccessFile(file, "r").use { it.seek(position); it.read(buffer, offset, count) }
    }

    /** What sealing needs for one file: its TDENC2 header, the key and the plain size. */
    class Seal(val header: CloudCrypt.Header, val key: ByteArray, val total: Long)

    /**
     * Seals the plain bytes of one part ([plain], starting at [start] in the file) into [out]: the header first for
     * the part at 0, then its chunks (a part always starts on a chunk boundary).
     */
    fun sealPart(plain: File, out: File, start: Long, seal: Seal) {
        require(start % CloudCrypt.CHUNK == 0L)
        out.outputStream().buffered(1 shl 16).use { dst ->
            if (start == 0L) dst.write(seal.header.bytes())
            plain.inputStream().buffered(1 shl 16).use { src -> sealChunks(src, dst, start / CloudCrypt.CHUNK, seal) }
        }
    }

    /** Chunks from [first] on; an empty part still gets one (empty) chunk, so a 0-byte file is valid TDENC2. */
    private fun sealChunks(src: java.io.InputStream, dst: java.io.OutputStream, first: Long, seal: Seal) {
        val last = CloudCrypt.chunks(seal.total) - 1
        val buf = ByteArray(CloudCrypt.CHUNK)
        var index = first
        do {
            val n = src.readNBytesCompat(buf)
            if (n > 0 || index == first) dst.write(CloudCrypt.sealChunk(seal.key, seal.header, index, buf.copyOf(n), index == last))
            index++
        } while (n == buf.size)
    }

    private fun java.io.InputStream.readNBytesCompat(buf: ByteArray): Int {
        var got = 0
        while (got < buf.size) {
            val n = read(buf, got, buf.size - got)
            if (n < 0) break
            got += n
        }
        return got
    }
}
