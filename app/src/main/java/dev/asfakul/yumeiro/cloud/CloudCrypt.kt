/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * r53 item 27 (7): TDENC2, YTG Cloud's optional per-file encryption. XChaCha20-Poly1305 (HChaCha20 subkey + the
 * platform's ChaCha20-Poly1305) over 1 MiB chunks, so a file can be streamed and seeked without decrypting all of it.
 *
 * File = header ([HEADER] bytes: "TDENC2" 0x00 0x01, 16-byte salt, 4-byte PBKDF2 rounds, 16-byte nonce prefix), then
 * chunk i = ChaCha20-Poly1305 of up to [CHUNK] plaintext bytes (+16-byte tag). The nonce of chunk i is the prefix +
 * i (8 bytes, big-endian); the associated data is the header + a final-chunk flag, so chunks can't be reordered,
 * dropped or cut off. The key comes from the passphrase (PBKDF2-HMAC-SHA256). The passphrase is never stored.
 */
object CloudCrypt {
    const val CHUNK = 1024 * 1024
    const val TAG = 16
    const val HEADER = 8 + 16 + 4 + 16
    const val ROUNDS = 210_000
    private val MAGIC = byteArrayOf('T'.code.toByte(), 'D'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'C'.code.toByte(), '2'.code.toByte(), 0, 1)

    class Header(val salt: ByteArray, val rounds: Int, val noncePrefix: ByteArray) {
        fun bytes(): ByteArray = ByteBuffer.allocate(HEADER).put(MAGIC).put(salt).putInt(rounds).put(noncePrefix).array()
    }

    fun newHeader(random: SecureRandom = SecureRandom()): Header =
        Header(ByteArray(16).also(random::nextBytes), ROUNDS, ByteArray(16).also(random::nextBytes))

    /** The header at the start of [b], or null when it isn't a TDENC2 file. */
    fun readHeader(b: ByteArray): Header? {
        if (b.size < HEADER || !b.copyOfRange(0, 8).contentEquals(MAGIC)) return null
        val buf = ByteBuffer.wrap(b, 8, HEADER - 8)
        val salt = ByteArray(16).also { buf.get(it) }
        val rounds = buf.int
        return Header(salt, rounds, ByteArray(16).also { buf.get(it) }).takeIf { rounds in 10_000..10_000_000 }
    }

    fun key(passphrase: CharArray, h: Header): ByteArray {
        val spec = PBEKeySpec(passphrase, h.salt, h.rounds, 256)
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }

    fun encryptedSize(plain: Long): Long = HEADER + plain + chunks(plain) * TAG
    fun plainSize(encrypted: Long): Long {
        val body = encrypted - HEADER
        if (body <= 0) return 0
        val n = (body + CHUNK + TAG - 1) / (CHUNK + TAG)
        return body - n * TAG
    }
    fun chunks(plain: Long): Long = if (plain <= 0) 1 else (plain + CHUNK - 1) / CHUNK

    /** Chunk [index] of a [total]-byte plaintext, encrypted. */
    fun sealChunk(key: ByteArray, h: Header, index: Long, plain: ByteArray, last: Boolean): ByteArray =
        XChaCha.crypt(Cipher.ENCRYPT_MODE, key, nonce(h, index), plain, aad(h, last))

    /** Chunk [index] decrypted; throws when it was changed, moved or cut. */
    fun openChunk(key: ByteArray, h: Header, index: Long, sealed: ByteArray, last: Boolean): ByteArray =
        XChaCha.crypt(Cipher.DECRYPT_MODE, key, nonce(h, index), sealed, aad(h, last))

    private fun nonce(h: Header, index: Long): ByteArray = ByteBuffer.allocate(24).put(h.noncePrefix).putLong(index).array()
    private fun aad(h: Header, last: Boolean): ByteArray = h.bytes() + byteArrayOf(if (last) 1 else 0)
}
