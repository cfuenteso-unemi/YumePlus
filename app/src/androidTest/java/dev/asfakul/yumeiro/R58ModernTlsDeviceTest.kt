/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.network.NetworkClient
import okhttp3.Request
import okhttp3.TlsVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import javax.net.ssl.SSLContext

/**
 * r58 item 33 (network parity): Yumeiro's shared client speaks TLS 1.3 on every supported Android, including
 * Android 7–9 TV boxes whose own TLS stops at 1.2 (Conscrypt ahead of the platform TLS there). Real site, real
 * handshake. Uses only the shared client and the platform's provider list, so the same test also runs on a build
 * without the fix (fail-before on Android 7: TLS 1.2 from AndroidOpenSSL).
 */
@RunWith(AndroidJUnit4::class)
class R58ModernTlsDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun get(url: String) = NetworkClient.get(ctx).newCall(Request.Builder().url(url).build()).execute().use { r ->
        Log.i("R58Tls", "sdk=${Build.VERSION.SDK_INT} tls=${SSLContext.getInstance("TLS").provider.name} $url -> ${r.code} ${r.handshake?.tlsVersion} ${r.handshake?.cipherSuite}")
        r.code to r.handshake?.tlsVersion
    }

    @Test fun sharedClientNegotiatesTls13() {
        val engine = SSLContext.getInstance("TLS").provider.name
        val versions = listOf("https://www.cloudflare.com/cdn-cgi/trace", "https://www.google.com/generate_204").map { get(it).second }
        if (Build.VERSION.SDK_INT < 29) assertEquals("TLS comes from Conscrypt below Android 10", "Conscrypt", engine)
        assertEquals("every site answers over TLS 1.3 (sdk ${Build.VERSION.SDK_INT}, engine $engine)", listOf(TlsVersion.TLS_1_3, TlsVersion.TLS_1_3), versions)
    }

    /** Trust still follows network_security_config.xml: Android 7 has no ISRG Root X1 of its own, the app bundles it. */
    @Test fun letsEncryptRootStillTrusted() {
        val (code, _) = get("https://valid.x1.test-certs.letsencrypt.org/")
        assertTrue("Let's Encrypt test site opens (HTTP $code)", code in 200..399 || code == 404)
    }
}
