/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import android.content.Context
import android.os.Build
import android.os.StrictMode
import android.util.Log
import java.security.Security

/**
 * r58 item 33 (network parity): Settings → Network → Modern TLS. Puts Conscrypt (Google's TLS library, Apache-2.0)
 * ahead of the platform TLS provider, so OkHttp and HttpURLConnection get TLS 1.3 and current ciphers on Android 7–9,
 * whose own TLS stops at 1.2 (sites that only speak TLS 1.3 fail there). WebView pages are not affected (Chromium has
 * its own TLS).
 *
 * Default: on below Android 10, off from Android 10 (TLS 1.3 is built in). The choice applies from the next start,
 * because connections already made keep their engine; [install] runs in Application.onCreate before any client exists.
 */
object ModernTls {
    private const val TAG = "ModernTls"
    private const val PREFS = "mt_network"
    const val KEY = "tls_conscrypt"

    @Volatile var installed = false
        private set

    fun defaultOn(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, defaultOn())

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }

    /** True when the saved choice differs from what this process runs with (the screen says "after restart"). */
    fun restartNeeded(context: Context): Boolean = enabled(context) != installed

    /** Application.onCreate, before the first network client. One small prefs read (the file the network uses anyway). */
    fun install(context: Context) {
        // JVM unit tests: java.security providers are global to the test JVM and outlive each Robolectric sandbox, so a
        // provider inserted by one test (Android 7-9 config) stayed for every later test (CI 50224449685: a screen test
        // went from 0.1 s to a 45 s timeout). Robolectric sets up its own Conscrypt; real devices are covered by
        // R58ModernTlsDeviceTest.
        if (installed || Build.FINGERPRINT == "robolectric") return
        // Already present in this process (e.g. a second Application in the same VM): never stack a second copy.
        if (Security.getProvider("Conscrypt") != null) { installed = true } else {
            val old = StrictMode.allowThreadDiskReads()
            // A missing native library (an unusual processor) must never stop the app: the platform TLS stays in use.
            runCatching { if (enabled(context)) insertConscrypt() }
                .onFailure { Log.w(TAG, "Conscrypt not installed: ${it.javaClass.simpleName}") }
            StrictMode.setThreadPolicy(old)
        }
    }

    private fun insertConscrypt() {
        val provider = org.conscrypt.Conscrypt.newProvider()
        // Right after Android's network-security-config provider (AndroidNSSP, trust anchors such as the bundled
        // ISRG Root X1 that Android 7 lacks), before the platform's AndroidOpenSSL: TLS sockets come from Conscrypt,
        // certificate trust still follows res/xml/network_security_config.xml.
        val at = Security.getProviders().indexOfFirst { it.name == "AndroidNSSP" }.let { if (it >= 0) it + 2 else 1 }
        if (Security.insertProviderAt(provider, at) >= 1 || Security.getProvider(provider.name) != null) {
            installed = true
            Log.i(TAG, "Conscrypt ${org.conscrypt.Conscrypt.version()?.let { "${it.major()}.${it.minor()}.${it.patch()}" }} after AndroidNSSP")
        }
    }
}
