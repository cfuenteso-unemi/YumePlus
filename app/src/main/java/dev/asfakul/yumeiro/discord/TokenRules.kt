/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.discord

import org.json.JSONArray

/** r76 DRP: where the Discord sign-in page may read the session, and what a session token looks like (pure). */
object TokenRules {
    const val LOGIN_URL = "https://discord.com/login"
    val HOSTS = setOf("discord.com", "discordapp.com", "www.discord.com", "www.discordapp.com")
    val ORIGINS = listOf("https://discord.com", "https://discordapp.com", "https://www.discord.com", "https://www.discordapp.com")

    /**
     * Read after sign-in, in the main frame only. Discord hides `localStorage` from its own window, so a fresh
     * same-origin frame is used to read the stored session, then removed.
     */
    const val READ_JS = "(function(){try{var f=document.createElement('iframe');f.style.display='none';" +
        "document.documentElement.appendChild(f);var v=f.contentWindow.localStorage.getItem('token');f.remove();" +
        "return v;}catch(e){return null;}})()"

    private val SHAPE = Regex("^[A-Za-z0-9_-]{20,40}\\.[A-Za-z0-9_-]{4,10}\\.[A-Za-z0-9_-]{20,64}$")

    /** Only https pages of Discord itself, and only once the person is inside the app (signed in). */
    fun mayRead(scheme: String?, host: String?, path: String?): Boolean =
        scheme.equals("https", true) && host?.lowercase() in HOSTS &&
            (path.orEmpty().startsWith("/app") || path.orEmpty().startsWith("/channels"))

    fun looksValid(token: String?): Boolean = token != null && SHAPE.matches(token)

    /** `evaluateJavascript` hands back a JSON literal; the stored value is itself a JSON string. */
    fun fromJs(raw: String?): String? {
        val once = raw?.takeIf { it.isNotBlank() && it != "null" }?.let { r -> runCatching { JSONArray("[$r]").optString(0) }.getOrNull() }
        val inner = if (once?.startsWith("\"") == true) runCatching { JSONArray("[$once]").optString(0) }.getOrNull() else once
        return inner?.trim()?.takeIf(::looksValid)
    }
}
