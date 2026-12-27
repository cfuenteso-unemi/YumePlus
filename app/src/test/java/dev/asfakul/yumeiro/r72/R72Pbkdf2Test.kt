/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.backup.BackupCrypt
import dev.asfakul.yumeiro.cloud.CloudCrypt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * TV api24 run 51492730963: YTG Cloud failed on Android 7 with "PBKDF2WithHmacSHA256 SecretKeyFactory not available"
 * (that algorithm exists from Android 8). App code derives keys with the portable PBKDF2 and gets the same bytes.
 */
class R72Pbkdf2Test {
    private fun jvm(p: CharArray, salt: ByteArray, rounds: Int, bytes: Int) =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(p, salt, rounds, bytes * 8)).encoded

    @Test fun anyLengthMatchesTheJvm() {
        val salt = ByteArray(16) { (it * 7).toByte() }
        for (n in listOf(1, 16, 32, 33, 64, 100, 128)) assertArrayEquals("length $n", jvm("pass-ওয়ার্ড".toCharArray(), salt, 1200, n), BackupCrypt.pbkdf2("pass-ওয়ার্ড".toCharArray(), salt, 1200, n))
    }

    @Test fun cloudKeysAreUnchanged() {
        val h = CloudCrypt.Header(ByteArray(16) { it.toByte() }, 20_000, ByteArray(16))
        assertArrayEquals(jvm("secret".toCharArray(), h.salt, h.rounds, 32), CloudCrypt.key("secret".toCharArray(), h))
    }

    @Test fun appCodeDoesNotAskThePlatformForPbkdf2() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val users = root.walk().filter { it.isFile && it.extension == "kt" }
            .filter { f -> f.readLines().any { l -> "getInstance(\"PBKDF2WithHmacSHA256\")" in l && !l.trimStart().startsWith("//") } }
            .map { it.name }.toList()
        assertTrue("SecretKeyFactory PBKDF2WithHmacSHA256 is missing on Android 7: $users", users.isEmpty())
    }
}
