/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r75 (owner, 25 Dec): the person's own TMDB key; Yumeiro Cloud's shared key stays the default. */
class TmdbKeyTest {
    private val v3 = "0123456789abcdef0123456789abcdef"
    // A fake v4-shaped token, joined at run time so secret scanners do not read it as a real one.
    private val v4 = listOf("eyJhbGciOiJIUzI1NiJ9", "eyJzdWIiOiJhYmNkZWYxMjM0NTYifQ", "c2lnbmF0dXJlLXZhbHVl").joinToString(".")

    @Test fun onlyTheFormsTmdbIssuesAreKeys() {
        assertTrue(TmdbKey.valid(v3)); assertTrue(TmdbKey.valid(v4))
        assertTrue(TmdbKey.isV3(v3)); assertFalse(TmdbKey.isV3(v4))
        for (bad in listOf("", "short", v3.uppercase(), v3 + "0", "eyJ.a.b", "x".repeat(2000), "$v3\n")) assertFalse(bad, TmdbKey.valid(bad))
    }

    @Test fun theKeyGoesOnlyToYumeiroCloudHubCalls() {
        val hosts = setOf("api.yumeiro.click", "hub.example.org")
        assertTrue(TmdbKey.applies("https", "api.yumeiro.click", "/v1/hub/title", hosts))
        assertTrue(TmdbKey.applies("https", "hub.example.org", "/v1/hub/catalog", hosts))
        assertFalse(TmdbKey.applies("http", "api.yumeiro.click", "/v1/hub/title", hosts))
        assertFalse(TmdbKey.applies("https", "api.yumeiro.click", "/v1/devices", hosts))
        assertFalse(TmdbKey.applies("https", "api.themoviedb.org", "/v1/hub/title", hosts))
        assertFalse(TmdbKey.applies("https", "evil.api.yumeiro.click", "/v1/hub/title", hosts))
    }

    /** Wiring: the shared client adds it, Nuvio scrapers get it, it is sealed and goes into the locked backup. */
    @Test fun theKeyIsWiredWhereItIsUsed() {
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        fun read(p: String) = File(src, p).readText()
        assertTrue(read("dev/asfakul/yumeiro/network/NetworkClient.kt").contains(".addInterceptor(TmdbKey)"))
        assertTrue(read("dev/asfakul/yumeiro/sources/ecosystem/NuvioAdapter.kt").contains("TmdbKey.forScrapers()?.let { put(\"TMDB_API_KEY\", it) }"))
        assertTrue(read("dev/asfakul/yumeiro/online/OnlineSettings.kt").contains("writeSecret(\"tmdb_key\""))
        assertTrue(dev.asfakul.yumeiro.backup.SecretsBackup.nameOk("tmdb_key"))
        assertEquals("X-Tmdb-Key", TmdbKey.HEADER)
    }
}
