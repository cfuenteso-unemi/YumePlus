/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context

/**
 * forkbycarl WEB-INAPP / WEB-SYSTEM: the Web button of a title (manga, anime, novel) opens the site on the phone's
 * System WebView screen ([SystemWebActivity]), like Mihon / Chimahon, not in another browser. Cookies and logins made
 * there are kept for that source (Cloudflare too).
 * A non-web address falls back to the system.
 */
object WebOpen {
    internal fun inApp(url: String): Boolean = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

    fun open(context: Context, url: String) {
        if (inApp(url) && runCatching { dev.asfakul.yumeiro.online.web.BrowserCheck.openSite(url) }.isSuccess) return
        val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }
    }
}
