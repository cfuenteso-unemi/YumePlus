/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.online.web.HiddenPage
import dev.asfakul.yumeiro.sources.ecosystem.MiruLua.fn
import dev.asfakul.yumeiro.stream.UserAgentPreset
import okhttp3.OkHttpClient
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import java.io.File

private val NOT_ID = Regex("[^A-Za-z0-9_]")

/**
 * #109 item 6: what a MiruTime plugin may reach outside its sandbox. Network goes only through the script client
 * (SRC-2 private-network guard on every hop, no Google/YouTube session cookies, 5 MB per answer, [MAX_REQUESTS] a
 * call). Preferences are the plugin's own file. `require_lib` reads the repository's shared libraries.
 */
class MiruHost(
    private val context: Context?,
    private val client: OkHttpClient,
    val pluginId: String,
    val baseUrl: String,
    private val libs: (String) -> String?,
) {
    /** The last `show_error` of the call (title + message), shown instead of a bare failure. */
    @Volatile var shownError: String? = null
    var userAgent: String = UserAgentPreset.CHROME.value!!
    internal val http = MiruHttp(client) { userAgent }

    internal fun fetch(url: String, cfg: LuaValue) = http.fetch(url, cfg)

    fun install(g: Globals) {
        val t: LuaTable = g
        http.install(t)
        storage(t)
        misc(t, g)
        MiruText.install(t, baseUrl)
        MiruCrypto.install(t)
    }

    // region storage + misc

    private fun prefs() = context?.getSharedPreferences("mirutime_" + pluginId.replace(NOT_ID, "_"), Context.MODE_PRIVATE)

    private fun storage(t: LuaTable) {
        t.fn("get_preference") { a -> MiruLua.str(prefs()?.getString(a.checkjstring(1), null)) }
        t.fn("set_preference") { a -> prefs()?.edit()?.putString(a.checkjstring(1), MiruLua.optString(a.arg(2)))?.apply(); LuaValue.NIL }
        // MiruTime reads these from its WebView; Yumeiro has no per-site WebView store for plugins.
        t.fn("get_localStorage") { LuaValue.NIL }
    }

    private fun misc(t: LuaTable, g: Globals) {
        t.fn("sleep") { a -> Thread.sleep(a.checklong(1).coerceIn(0, MAX_SLEEP_MS)); LuaValue.NIL }
        t.fn("os_time") { LuaValue.valueOf(System.currentTimeMillis().toDouble()) }
        t.fn("log_info") { a -> Log.i(TAG, "$pluginId: ${a.optjstring(1, "")}"); LuaValue.NIL }
        t.fn("log_error") { a -> Log.w(TAG, "$pluginId: ${a.optjstring(1, "")}"); LuaValue.NIL }
        t.fn("print") { a -> Log.i(TAG, "$pluginId: ${(1..a.narg()).joinToString(" ") { a.arg(it).tojstring() }}"); LuaValue.NIL }
        t.fn("show_error") { a -> shownError = listOf(a.optjstring(1, ""), a.optjstring(2, "")).filter { it.isNotBlank() }.joinToString(": "); LuaValue.NIL }
        t.fn("get_user_agent") { LuaValue.valueOf(userAgent) }
        t.fn("pow_solve") { a -> MiruLua.str(MiruPow.solve(a.checkjstring(1), a.checkint(2))) }
        t.fn("webview_fetch") { a -> MiruLua.str(webviewFetch(a.checkjstring(1), a.arg(2))) }
        val loaded = HashMap<String, LuaValue>()
        t.fn("require_lib") { a -> requireLib(g, a.checkjstring(1), loaded) }
    }

    /**
     * r75 bundle parity (MiruTime `webview_fetch(url, {click, expect})`): hosters behind a browser-only gate (voe's
     * ALTCHA checkbox, dood's pass_md5 page, "Page is loading" embeds) render the page off screen, click [click]
     * once, and take the first DOM holding [expect]. Nil when there is no WebView, the address is private (SRC-2),
     * the click is not a selector, a bot check stays up, or time runs out — every plugin already handles nil.
     */
    private fun webviewFetch(url: String, opts: LuaValue): String? {
        val o = opts.takeIf { it.istable() } ?: LuaTable()
        val raw = o.get("click")
        // A click that is set but is not a selector (a function, a number, script) means no fetch at all.
        val click = if (raw.type() == LuaValue.TSTRING) clickSelector(raw.tojstring()) else null
        val expect = o.get("expect").takeIf { it.type() == LuaValue.TSTRING }?.tojstring()
        val ctx = context?.takeIf { (raw.isnil() || click != null) && publicHost(url) } ?: return null
        val ask = HiddenPage.Ask(url, WEBVIEW_MS, userAgent, click) { html ->
            html.length > MIN_PAGE && !HikariHost.looksBlocked(html) && (expect.isNullOrBlank() || html.contains(expect))
        }
        return dev.asfakul.yumeiro.diagnostics.OffMain.block("miru.webviewFetch") { HiddenPage.render(ctx, ask) }
    }

    private fun requireLib(g: Globals, id: String, loaded: MutableMap<String, LuaValue>): Varargs = loaded.getOrPut(id) {
        if (!LIB_ID.matches(id)) luaFail("require_lib: invalid id '$id'")
        val code = libs(id) ?: luaFail("require_lib: library '$id' is missing")
        loaded[id] = LuaValue.FALSE // a cycle reads false instead of looping
        g.load(code, "=$id").call().takeIf { it.istable() } ?: luaFail("require_lib: library '$id' returned no table")
    }

    /** MiruTime's `getUserAgentPreset` names (full or alias) → one of Yumeiro's agents. */
    fun usePreset(name: String?) {
        val n = name?.lowercase()?.trim().orEmpty()
        if (n.isEmpty()) return
        userAgent = when {
            "desktop" in n || "windows" in n || "macos" in n -> UserAgentPreset.DESKTOP.value!!
            "safari" in n || "ios" in n -> UserAgentPreset.SAFARI.value!!
            else -> UserAgentPreset.CHROME.value!!
        }
    }

    // endregion

    companion object {
        private const val TAG = "MiruLua"
        const val MAX_REQUESTS = 60
        const val MAX_SLEEP_MS = 5_000L
        val LIB_ID = Regex("[a-z0-9_]+")

        const val WEBVIEW_MS = 30_000L
        private const val MIN_PAGE = 200
        private const val MAX_SELECTOR = 300
        private val JQUERY_CLICK = Regex("""^\$\(\s*(["'])(.+?)\1\s*\)\s*\.click\(\s*\)\s*;?$""")

        /**
         * The CSS selector of a `click` option: plain (`input[type=checkbox]`) or the jQuery form plugins write
         * (`$(".captcha_l").click()`). It reaches the page only as a quoted string, never as script.
         */
        internal fun clickSelector(raw: String): String? {
            val t = raw.trim()
            val sel = JQUERY_CLICK.matchEntire(t)?.groupValues?.get(2) ?: t
            return sel.takeIf { it.isNotBlank() && it.length <= MAX_SELECTOR && '\n' !in it }
        }

        /** SRC-2 for the hidden page: http(s) to a public address only, like every plugin request. */
        internal fun publicHost(url: String): Boolean {
            val host = runCatching { java.net.URI(url.trim()).host }.getOrNull()?.trim('[', ']').orEmpty()
            val addrs = if (!HiddenPage.isWebUrl(url) || host.isBlank() || dev.asfakul.yumeiro.netrules.AddressRules.isLocalName(host)) {
                emptyArray()
            } else {
                runCatching { java.net.InetAddress.getAllByName(host) }.getOrDefault(emptyArray())
            }
            val loopbackOk = dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests
            return addrs.isNotEmpty() && addrs.none { dev.asfakul.yumeiro.network.PublicOnly.isPrivate(it) && !(loopbackOk && it.isLoopbackAddress) }
        }

        /** The library folder of [dir] (flat `<id>.lua`, as MiruTime keeps them). */
        fun libReader(dir: File): (String) -> String? = { id -> File(dir, "$id.lua").takeIf { it.isFile }?.readText() }
    }
}
