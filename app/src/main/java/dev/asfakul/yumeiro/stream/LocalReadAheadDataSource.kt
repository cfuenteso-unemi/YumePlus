/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * r77 (TV run 51999705696): Media3's extractors sniff a file a few bytes at a time (MP3 sync search over 32 KB when
 * the container is not recognised) and every read went to the file as its own system call: 7.7 s on a TV before a
 * WMV named .mp4 could move to mpv. Local files (file://, content://, plain paths) are read 64 KB at a time here and
 * served from memory; network data passes straight through (OkHttp buffers it already). A new [open] (a seek) starts
 * a fresh buffer, so positions stay exact.
 */
@OptIn(UnstableApi::class)
class LocalReadAheadDataSource(private val upstream: DataSource, private val chunk: Int = CHUNK) : DataSource {
    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = LocalReadAheadDataSource(upstream.createDataSource())
    }

    private var buffer: ByteArray? = null
    private var start = 0
    private var end = 0
    private var ended = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val length = upstream.open(dataSpec)
        buffer = if (isLocal(dataSpec.uri)) (buffer ?: ByteArray(chunk)) else null
        start = 0; end = 0; ended = false
        return length
    }

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        val b = buffer ?: return upstream.read(target, offset, length)
        return when {
            length == 0 -> 0
            start < end -> copyOut(b, target, offset, length)
            ended -> C.RESULT_END_OF_INPUT
            // A big read goes straight to the file (no copy); small ones fill the buffer.
            length >= b.size -> upstream.read(target, offset, length).also { if (it == C.RESULT_END_OF_INPUT) ended = true }
            else -> {
                val n = upstream.read(b, 0, b.size)
                if (n == C.RESULT_END_OF_INPUT) { ended = true; n } else { start = 0; end = n; copyOut(b, target, offset, length) }
            }
        }
    }

    private fun copyOut(b: ByteArray, target: ByteArray, offset: Int, length: Int): Int {
        val n = minOf(length, end - start)
        System.arraycopy(b, start, target, offset, n)
        start += n
        return n
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        start = 0; end = 0; ended = false
        upstream.close()
    }

    companion object {
        const val CHUNK = 64 * 1024

        /** A file on this device (no network). Pure for the scheme check. */
        fun isLocal(uri: Uri): Boolean = isLocalScheme(uri.scheme)

        fun isLocalScheme(scheme: String?): Boolean = scheme.isNullOrEmpty() || scheme.equals("file", true) || scheme.equals("content", true)
    }
}
