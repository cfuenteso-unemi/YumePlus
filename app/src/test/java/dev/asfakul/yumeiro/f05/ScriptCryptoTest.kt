/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.f05

import dev.asfakul.yumeiro.sources.ecosystem.ScriptCrypto
import dev.asfakul.yumeiro.sources.ecosystem.WebCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F-05-N (ADR-057): the host half of the crypto-js shim. Vectors: RFC 1321 (MD5), FIPS 180-2 (SHA-256),
 * the RFC 2104 / Wikipedia HMAC example, NIST SP 800-38A F.2.1 (AES-128-CBC), and OpenSSL
 * EVP_BytesToKey(MD5, 1 round) as `openssl enc -p -md md5` prints it (checked with Node's crypto).
 */
class ScriptCryptoTest {
    private fun h(s: String) = ScriptCrypto.hex(s.toByteArray())

    @Test fun hashesMatchTheStandardVectors() {
        assertEquals("5d41402abc4b2a76b9719d911017c592", ScriptCrypto.hash("MD5", h("hello")))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", ScriptCrypto.hash("SHA256", h("abc")))
        assertEquals("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
            ScriptCrypto.hmac("SHA256", h("key"), h("The quick brown fox jumps over the lazy dog")))
        assertEquals("an empty HMAC key works like crypto-js", "5a470ef74cd7af75c375be99c6ef771f", ScriptCrypto.hmac("MD5", "", h("x")))
    }

    @Test fun aesCbcMatchesNistAndRoundTrips() {
        val nist = "2b7e151628aed2a6abf7158809cf4f3c"; val iv = "000102030405060708090a0b0c0d0e0f"
        val pt = "6bc1bee22e409f96e93d7e117393172a"
        assertEquals("7649abac8119b246cee98e9b12e9197d", ScriptCrypto.cipher(true, "AES", "CBC", "NoPadding", nist, iv, pt))
        val padded = ScriptCrypto.cipher(true, "AES", "CBC", "Pkcs7", nist, iv, pt)
        assertEquals("7649abac8119b246cee98e9b12e9197d8964e0b149c10b7b682e6e39aaeb731c", padded)
        assertEquals(pt, ScriptCrypto.cipher(false, "AES", "CBC", "Pkcs7", nist, iv, padded))
    }

    @Test fun tripleDesAndEcbWork() {
        val k = "0123456789abcdeffedcba98765432100123456789abcdef"
        val ct = ScriptCrypto.cipher(true, "DES-EDE", "ECB", "Pkcs7", k, "", h("triple"))
        assertEquals("f8b82a7a5aa76b6d", ct)
        assertEquals(h("triple"), ScriptCrypto.cipher(false, "TripleDES", "ECB", "Pkcs7", k, "", ct))
        assertEquals("a 16-byte key repeats K1 like crypto-js", ct, ScriptCrypto.cipher(true, "DES-EDE", "ECB", "Pkcs7", k.take(32), "", h("triple")))
    }

    @Test fun passphraseKeysFollowOpenSsl() {
        assertEquals("222776d258e716efdaa0cf5a7e504b9d21982575418a44be8d93693294778eeaf44a4ca59001d91d765385d7bea75845",
            ScriptCrypto.evpKdf(h("pw"), "0102030405060708", 32, 16))
    }

    // r75 bundle parity: the host half of the WebCrypto global. Vectors: NIST SP 800-38A F.5.1 (AES-128-CTR),
    // the GCM spec test cases 2 and 4 (McGrew & Viega), RFC 6070 (PBKDF2-HMAC-SHA1), RFC 5869 cases 1 and 3 (HKDF).
    @Test fun webCryptoAesModesMatchTheStandardVectors() {
        val k = "2b7e151628aed2a6abf7158809cf4f3c"
        assertEquals("874d6191b620e3261bef6864990db6ce",
            WebCrypto.aes(true, WebCrypto.AesKey("CTR", k, "f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff"), "6bc1bee22e409f96e93d7e117393172a"))
        val z16 = "00".repeat(16); val z12 = "00".repeat(12)
        val gcm2 = "0388dace60b6a392f328c2b971b2fe78ab6e47d42cec13bdf53a67b21257bddf"
        assertEquals("the tag is appended, as WebCrypto does", gcm2, WebCrypto.aes(true, WebCrypto.AesKey("GCM", z16, z12), z16))
        assertEquals(z16, WebCrypto.aes(false, WebCrypto.AesKey("GCM", z16, z12), gcm2))
        val pt4 = "d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a721c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39"
        assertEquals("42831ec2217774244b7221b784d0d49ce3aa212f2c02a4e035c17e2329aca12e21d514b25466931c7d8f6a5aac84aa051ba30b396a0aac973d58e0915bc94fbc3221a5db94fae95ae7121a47",
            WebCrypto.aes(true, WebCrypto.AesKey("GCM", "feffe9928665731c6d6a8f9467308308", "cafebabefacedbaddecaf888", "feedfacedeadbeeffeedfacedeadbeefabaddad2"), pt4))
        assertTrue("a wrong tag fails", runCatching { WebCrypto.aes(false, WebCrypto.AesKey("GCM", z16, z12), gcm2.dropLast(2) + "00") }.isFailure)
        val cbc = WebCrypto.aes(true, WebCrypto.AesKey("CBC", k, "000102030405060708090a0b0c0d0e0f"), "6bc1bee22e409f96e93d7e117393172a")
        assertEquals("7649abac8119b246cee98e9b12e9197d8964e0b149c10b7b682e6e39aaeb731c", cbc)
        assertEquals(h("ecb"), WebCrypto.aes(false, WebCrypto.AesKey("ECB", k, ""), WebCrypto.aes(true, WebCrypto.AesKey("ECB", k, ""), h("ecb"))))
    }

    @Test fun webCryptoKdfsMatchTheRfcVectors() {
        assertEquals("4b007901b765489abead49d926f721d065a429c1", WebCrypto.pbkdf2("SHA1", h("password"), h("salt"), 4096, 160))
        assertEquals("0c60c80f961f0e71f3a9b524af6012062fe037a6", WebCrypto.pbkdf2("SHA1", h("password"), h("salt"), 1, 160))
        val ikm = "0b".repeat(22)
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            WebCrypto.hkdf("SHA256", ikm, "000102030405060708090a0b0c", "f0f1f2f3f4f5f6f7f8f9", 336))
        assertEquals("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
            WebCrypto.hkdf("SHA256", ikm, "", "", 336))
    }

    @Test fun webCryptoLimitsHold() {
        assertEquals(64, WebCrypto.random(32).length)
        assertTrue(WebCrypto.random(16) != WebCrypto.random(16))
        assertTrue(runCatching { WebCrypto.random(65537) }.isFailure)
        assertTrue(runCatching { WebCrypto.pbkdf2("SHA256", "00", "00", WebCrypto.MAX_ROUNDS + 1, 256) }.isFailure)
        assertTrue(runCatching { WebCrypto.hkdf("SHA256", "00", "", "", 7) }.isFailure)
        assertTrue(runCatching { WebCrypto.aes(true, WebCrypto.AesKey("GCM", "00".repeat(16), "00".repeat(12), tagBits = 64), "00") }.isFailure)
        assertTrue(runCatching { WebCrypto.aes(true, WebCrypto.AesKey("CBC", "00".repeat(16), "00"), "00") }.isFailure)
    }

    @Test fun badInputFailsInsteadOfGuessing() {
        assertTrue(runCatching { ScriptCrypto.cipher(true, "AES", "CBC", "Pkcs7", "00", "", "00") }.isFailure)
        assertTrue(runCatching { ScriptCrypto.hash("WHIRLPOOL", "00") }.isFailure)
        assertTrue(runCatching { ScriptCrypto.unhex("zz") }.isFailure)
    }
}
