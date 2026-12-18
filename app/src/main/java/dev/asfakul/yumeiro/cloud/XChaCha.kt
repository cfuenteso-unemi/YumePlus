/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** r53 item 27 (7): the XChaCha20-Poly1305 primitive under [CloudCrypt] (HChaCha20 subkey + the platform's ChaCha20-Poly1305). */
object XChaCha {
    /** AEAD_XChaCha20_Poly1305 (draft-irtf-cfrg-xchacha-03). */
    fun crypt(mode: Int, key: ByteArray, nonce24: ByteArray, data: ByteArray, aad: ByteArray): ByteArray {
        require(key.size == 32 && nonce24.size == 24)
        val sub = hchacha20(key, nonce24.copyOfRange(0, 16))
        val iv = ByteArray(12).also { System.arraycopy(nonce24, 16, it, 4, 8) }
        val c = cipher()
        c.init(mode, SecretKeySpec(sub, "ChaCha20"), IvParameterSpec(iv))
        c.updateAAD(aad)
        return c.doFinal(data)
    }

    private fun cipher(): Cipher = runCatching { Cipher.getInstance("ChaCha20-Poly1305") }.getOrElse { Cipher.getInstance("ChaCha20/Poly1305/NoPadding") }

    /** True when this device can encrypt (ChaCha20-Poly1305 is in Android 9+; older TV boxes can't). */
    fun available(): Boolean = runCatching { cipher(); true }.getOrDefault(false)

    /** HChaCha20: the 32-byte subkey from [key] and a 16-byte nonce. */
    fun hchacha20(key: ByteArray, nonce16: ByteArray): ByteArray {
        val s = IntArray(16)
        s[0] = 0x61707865; s[1] = 0x3320646e; s[2] = 0x79622d32; s[3] = 0x6b206574
        val k = ByteBuffer.wrap(key).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 8) s[4 + i] = k.int
        val n = ByteBuffer.wrap(nonce16).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 4) s[12 + i] = n.int
        repeat(10) {
            qr(s, 0, 4, 8, 12); qr(s, 1, 5, 9, 13); qr(s, 2, 6, 10, 14); qr(s, 3, 7, 11, 15)
            qr(s, 0, 5, 10, 15); qr(s, 1, 6, 11, 12); qr(s, 2, 7, 8, 13); qr(s, 3, 4, 9, 14)
        }
        val out = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 4) out.putInt(s[i])
        for (i in 12 until 16) out.putInt(s[i])
        return out.array()
    }

    private fun qr(s: IntArray, a: Int, b: Int, c: Int, d: Int) {
        s[a] += s[b]; s[d] = Integer.rotateLeft(s[d] xor s[a], 16)
        s[c] += s[d]; s[b] = Integer.rotateLeft(s[b] xor s[c], 12)
        s[a] += s[b]; s[d] = Integer.rotateLeft(s[d] xor s[a], 8)
        s[c] += s[d]; s[b] = Integer.rotateLeft(s[b] xor s[c], 7)
    }
}
