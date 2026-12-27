/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import dev.asfakul.yumeiro.sources.ecosystem.ScriptCrypto.hex
import dev.asfakul.yumeiro.sources.ecosystem.ScriptCrypto.mac
import dev.asfakul.yumeiro.sources.ecosystem.ScriptCrypto.unhex
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * r75 bundle parity: the host half of the WebCrypto `crypto` global in `assets/js/provider_runtime.js`
 * (crypto.subtle AES / PBKDF2 / HKDF and getRandomValues). Hex in, hex out, like [ScriptCrypto], whose
 * hex helpers and HMAC it shares. Pure JVM code, unit-tested in `ScriptCryptoTest`.
 */
internal object WebCrypto {
    /**
     * An imported AES key with its algorithm parameters. [mode] "CBC" (PKCS#7, 16-byte iv), "CTR" (16-byte counter
     * block), "GCM" (iv of any length, [aadHex] additional data, [tagBits] 96..128) or "ECB" (PKCS#7; not WebCrypto,
     * but Nuvio plugins import "AES-ECB" keys). [aadHex] and [tagBits] matter only for GCM.
     */
    data class AesKey(val mode: String, val keyHex: String, val ivHex: String, val aadHex: String = "", val tagBits: Int = 128)

    /**
     * WebCrypto AES with [k]; GCM appends the tag to the ciphertext as WebCrypto does. A wrong key, iv, tag or
     * padding throws and the channel answers "", which the JS side turns into an OperationError like a browser's.
     */
    fun aes(encrypt: Boolean, k: AesKey, dataHex: String): String {
        val key = unhex(k.keyHex)
        require(key.size == 16 || key.size == 24 || key.size == 32) { "AES key must be 16, 24 or 32 bytes" }
        val iv = unhex(k.ivHex)
        val op = if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE
        val spec = SecretKeySpec(key, "AES")
        val c = when (k.mode.uppercase()) {
            "CBC" -> Cipher.getInstance("AES/CBC/PKCS5Padding").apply { require(iv.size == 16) { "iv must be 16 bytes" }; init(op, spec, IvParameterSpec(iv)) }
            "CTR" -> Cipher.getInstance("AES/CTR/NoPadding").apply { require(iv.size == 16) { "counter must be 16 bytes" }; init(op, spec, IvParameterSpec(iv)) }
            "GCM" -> Cipher.getInstance("AES/GCM/NoPadding").apply {
                require(iv.isNotEmpty()) { "iv must not be empty" }
                require(k.tagBits in setOf(96, 104, 112, 120, 128)) { "Bad tag length" }
                init(op, spec, javax.crypto.spec.GCMParameterSpec(k.tagBits, iv))
                unhex(k.aadHex).takeIf { it.isNotEmpty() }?.let { updateAAD(it) }
            }
            "ECB" -> Cipher.getInstance("AES/ECB/PKCS5Padding").apply { init(op, spec) }
            else -> error("Unsupported AES mode ${k.mode}")
        }
        return hex(c.doFinal(unhex(dataHex)))
    }

    /** Most PBKDF2 rounds one call may ask for: plugins use 1k..310k; more would stall the call. */
    const val MAX_ROUNDS = 1_000_000
    /** Most bits one derive call may produce. */
    const val MAX_BITS = 8 * 1024

    /**
     * PBKDF2 (RFC 8018) with HMAC-[alg]. Written on [Mac] rather than SecretKeyFactory: that takes the password as
     * chars, and WebCrypto passwords are bytes (often not UTF-8).
     */
    fun pbkdf2(alg: String, passHex: String, saltHex: String, iterations: Int, bits: Int): String {
        require(iterations in 1..MAX_ROUNDS) { "Bad iteration count" }
        require(bits in 8..MAX_BITS && bits % 8 == 0) { "Bad length" }
        val m = mac(alg, unhex(passHex)); val salt = unhex(saltHex)
        val need = bits / 8
        val out = java.io.ByteArrayOutputStream()
        var block = 1
        while (out.size() < need) {
            m.update(salt); m.update(byteArrayOf((block ushr 24).toByte(), (block ushr 16).toByte(), (block ushr 8).toByte(), block.toByte()))
            var u = m.doFinal(); val t = u.copyOf()
            for (i in 1 until iterations) { u = m.doFinal(u); for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte() }
            out.write(t); block++
        }
        return hex(out.toByteArray().copyOf(need))
    }

    /** HKDF (RFC 5869) with HMAC-[alg]; an empty salt means hash-length zeros, as the RFC says. */
    fun hkdf(alg: String, ikmHex: String, saltHex: String, infoHex: String, bits: Int): String {
        require(bits in 8..MAX_BITS && bits % 8 == 0) { "Bad length" }
        val hashLen = mac(alg, ByteArray(0)).macLength
        val need = bits / 8
        require(need <= 255 * hashLen) { "Too long" }
        val salt = unhex(saltHex).let { if (it.isEmpty()) ByteArray(hashLen) else it }
        val prk = mac(alg, salt).doFinal(unhex(ikmHex))
        val m = mac(alg, prk); val info = unhex(infoHex)
        val out = java.io.ByteArrayOutputStream()
        var t = ByteArray(0); var i = 1
        while (out.size() < need) { m.update(t); m.update(info); m.update(i.toByte()); t = m.doFinal(); out.write(t); i++ }
        return hex(out.toByteArray().copyOf(need))
    }

    private val secure by lazy { java.security.SecureRandom() }

    /** [n] bytes from SecureRandom, for getRandomValues / generateKey / randomUUID (WebCrypto caps one call at 64 KiB). */
    fun random(n: Int): String {
        require(n in 0..65536) { "Too many random bytes" }
        return hex(ByteArray(n).also { secure.nextBytes(it) })
    }
}
