/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import dev.asfakul.yumeiro.sources.ecosystem.MiruLua.fn
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val MAX_INFLATE = 8 * 1024 * 1024

private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

private fun inflateCapped(b: ByteArray, nowrap: Boolean): ByteArray {
    val inf = Inflater(nowrap).apply { setInput(b) }
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    try {
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
            out.write(buf, 0, n)
            check(out.size() <= MAX_INFLATE) { "inflate: output too large" }
        }
    } finally {
        inf.end()
    }
    return out.toByteArray()
}

/**
 * #109 item 6: MiruTime's encoding and crypto functions. Keys and IVs are raw strings (bytes as Lua holds them),
 * cipher text is Base64 unless the guide says otherwise; a decrypt that fails returns nil instead of raising.
 */
object MiruCrypto {
    private fun b64(s: String): ByteArray = runCatching { Base64.getDecoder().decode(s.trim()) }
        .getOrElse { Base64.getUrlDecoder().decode(s.trim().trimEnd('=')) }

    private fun digest(alg: String, a: Varargs) = LuaValue.valueOf(hex(MessageDigest.getInstance(alg).digest(MiruLua.bytes(a.arg1()))))

    /** A failed decode/decrypt is nil for the plugin; a sandbox stop (LuaError) still propagates. */
    private fun orNil(block: () -> LuaValue): LuaValue = try {
        block()
    } catch (e: LuaError) {
        throw e
    } catch (_: Exception) {
        LuaValue.NIL
    }

    fun install(t: LuaTable) {
        encoding(t)
        hashes(t)
        ciphers(t)
    }

    private fun encoding(t: LuaTable) {
        t.fn("base64_encode") { a -> LuaValue.valueOf(Base64.getEncoder().encodeToString(MiruLua.bytes(a.arg1()))) }
        t.fn("base64_decode") { a -> orNil { LuaValue.valueOf(String(b64(a.checkjstring(1)), Charsets.UTF_8)) } }
        t.fn("base64_decode_bytes") { a -> orNil { MiruLua.raw(b64(a.checkjstring(1))) } }
        t.fn("inflate") { a -> orNil { MiruLua.raw(inflateCapped(MiruLua.bytes(a.arg1()), a.arg(2).optboolean(false))) } }
        t.fn("unpack_packed") { a ->
            val src = a.optjstring(1, "")
            LuaValue.valueOf(dev.asfakul.yumeiro.sources.js.JsUnpacker.unpack(src).takeIf { it != src }.orEmpty())
        }
    }

    private fun hashes(t: LuaTable) {
        t.fn("sha256") { a -> digest("SHA-256", a) }
        t.fn("sha1") { a -> digest("SHA-1", a) }
        t.fn("md5") { a -> digest("MD5", a) }
        t.fn("crc32") { a -> LuaValue.valueOf(CRC32().also { it.update(MiruLua.bytes(a.arg1())) }.value.toDouble()) }
        t.fn("hmac_sha256") { a ->
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(MiruLua.bytes(a.arg(2)).takeIf { it.isNotEmpty() } ?: byteArrayOf(0), "HmacSHA256")) }
            LuaValue.valueOf(hex(mac.doFinal(MiruLua.bytes(a.arg1()))))
        }
        t.fn("pbkdf2") { a ->
            // Portable PBKDF2 (Android 7 has no PBKDF2WithHmacSHA256).
            val key = dev.asfakul.yumeiro.backup.BackupCrypt.pbkdf2(
                a.checkjstring(1).toCharArray(), MiruLua.bytes(a.arg(2)), a.optint(3, 1000).coerceIn(1, 1_000_000), a.optint(4, 32).coerceIn(1, 128),
            )
            LuaValue.valueOf(hex(key))
        }
    }

    private fun ciphers(t: LuaTable) {
        t.fn("aes_decrypt") { a -> orNil { MiruLua.raw(aes("AES/CBC/PKCS5Padding", a, IvParameterSpec(iv(a.arg(3))))) } }
        t.fn("aes_gcm_decrypt") { a -> orNil { MiruLua.raw(aes("AES/GCM/NoPadding", a, GCMParameterSpec(128, MiruLua.bytes(a.arg(3))))) } }
        t.fn("aes_ctr") { a -> orNil { MiruLua.raw(aes("AES/CTR/NoPadding", a, IvParameterSpec(iv(a.arg(3))), raw = true)) } }
        t.fn("rc4") { a ->
            orNil {
                val c = Cipher.getInstance("ARCFOUR").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(MiruLua.bytes(a.arg(2)), "ARCFOUR")) }
                MiruLua.raw(c.doFinal(MiruLua.bytes(a.arg1())))
            }
        }
        t.fn("rsa_decrypt") { a ->
            orNil {
                val pem = a.checkjstring(2).replace(PEM, "").filterNot { it.isWhitespace() }
                val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)))
                val c = Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.DECRYPT_MODE, key) }
                MiruLua.raw(c.doFinal(b64(a.checkjstring(1))))
            }
        }
    }

    private val PEM = Regex("-----(BEGIN|END)[A-Z ]*-----")

    private fun iv(v: LuaValue) = MiruLua.bytes(v).copyOf(16)

    /** `(data, key, iv)`; data is Base64 for CBC/GCM, raw bytes for CTR (which both encrypts and decrypts). */
    private fun aes(alg: String, a: Varargs, spec: java.security.spec.AlgorithmParameterSpec, raw: Boolean = false): ByteArray {
        val key = MiruLua.bytes(a.arg(2))
        require(key.size in setOf(16, 24, 32)) { "AES key must be 16, 24 or 32 bytes" }
        val data = if (raw) MiruLua.bytes(a.arg1()) else b64(a.checkjstring(1))
        return Cipher.getInstance(alg).apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), spec) }.doFinal(data)
    }
}
