/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.sources.js.JsBridge
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * ADR-047: the host half of `assets/js/provider_runtime.js`, one instance per call (handles die
 * with the call). Network goes to [JsBridge] unchanged, so the SRC-2 private-network guard and the
 * 5 MB response cap apply to every ecosystem. DOM calls work on jsoup nodes by handle number.
 */
internal class ScriptHost(
    private val bridge: JsBridge,
    private val kv: KvStore,
    private val tag: String,
    private val deadline: Long = Long.MAX_VALUE,
) {
    private val nodes = HashMap<Int, Node>()
    private var next = 0
    var requests = 0
        private set

    private fun keep(n: Node): Int { next++; nodes[next] = n; return next }
    private fun keepAll(list: Iterable<Node>): String {
        val seen = HashSet<Node>()
        return JsonArray(list.filter { seen.add(it) }.map { JsonPrimitive(keep(it)) }).toString()
    }
    private fun node(e: JsonElement?): Node? = (e as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt()?.let { nodes[it] }
    private fun elementsOf(e: JsonElement?): List<Element> = (e as? JsonArray).orEmpty().mapNotNull { node(it) as? Element }
    private fun JsonArray.s(i: Int): String = (getOrNull(i) as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun handle(channel: String, raw: String): Any? = try {
        if (channel == "http_async" || channel == "http_take") startOrTake(channel, raw)
        else if (channel.startsWith("http_")) {
            requests++
            if (requests > MAX_REQUESTS) error("This source made too many requests in one call")
            if (System.currentTimeMillis() >= deadline) error("This call ran out of time")
            bridge.handle(channel, raw)
        } else {
            val a = RepoFormats.json.parseToJsonElement(raw).let { it as? JsonArray ?: JsonArray(listOf(it)) }
            dispatch(channel, a)
        }
    } catch (e: Throwable) {
        Log.w(TAG, "$tag $channel failed: ${e.message}")
        if (channel.startsWith("http_")) buildJsonObject { put("statusCode", 0); put("body", ""); put("headers", JsonObject(emptyMap())) }.toString() else ""
    }

    // region r54 item 30: parallel requests

    private val answers = java.util.concurrent.ConcurrentHashMap<Int, String>()
    private val finished = java.util.concurrent.LinkedBlockingQueue<Int>()
    private var pool: java.util.concurrent.ExecutorService? = null

    /** Requests started and not yet handed back to the script. */
    @Volatile var inFlight = 0
        private set

    /**
     * `http_async [id, channel, argsJson]` starts one request on a small per-call pool and returns at once; the
     * answer waits in [answers] until the event loop reports it ([ready]) and the script reads it (`http_take [id]`).
     * Limits are checked when a request starts: a refused one is answered at once with status 0, as before.
     */
    private fun startOrTake(channel: String, raw: String): String {
        val a = RepoFormats.json.parseToJsonElement(raw) as JsonArray
        val id = a.s(0).toDoubleOrNull()?.toInt()
        return when {
            id == null -> ""
            channel == "http_take" -> answers.remove(id) ?: FAILED
            else -> { start(id, a.s(1), a.s(2)); "" }
        }
    }

    private fun start(id: Int, ch: String, args: String) {
        inFlight++
        val refused = when {
            ++requests > MAX_REQUESTS -> "This source made too many requests in one call"
            System.currentTimeMillis() >= deadline -> "This call ran out of time"
            else -> null
        }
        if (refused != null) {
            Log.w(TAG, "$tag request refused: $refused")
            answers[id] = FAILED; finished.offer(id)
        } else {
            val p = pool ?: java.util.concurrent.Executors.newFixedThreadPool(PARALLEL).also { pool = it }
            p.execute {
                answers[id] = runCatching { if (ch == "sky_captcha") captcha(args) else bridge.handle(ch, args)?.toString() }.getOrNull() ?: FAILED
                // offer, not put: put() throws InterruptedException on a thread close() interrupted, and that crashed
                // the app (uncaught on a pool thread) when a call ended with requests still running.
                finished.offer(id)
            }
        }
    }

    /** Ids of requests that have an answer, waiting up to [waitMs] for the first one. */
    fun ready(waitMs: Long): List<Int> {
        val out = ArrayList<Int>()
        val first = if (waitMs <= 0) finished.poll() else finished.poll(waitMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (first != null) { out += first; finished.drainTo(out) }
        inFlight -= out.size
        return out
    }

    /** Stops requests still running when the call ends. */
    fun close() { pool?.shutdownNow(); pool = null }

    // endregion

    private fun dispatch(ch: String, a: JsonArray): Any? = when (ch) {
        "log" -> { if (dev.asfakul.yumeiro.BuildConfig.DEBUG) Log.d(TAG, "$tag: " + a.joinToString(" ") { (it as? JsonPrimitive)?.contentOrNull ?: it.toString() }.take(500)); "" }
        "dom_load" -> keep(Jsoup.parse(a.s(0))).toString()
        "dom_select" -> keepAll(elementsOf(a.getOrNull(0)).flatMap { e -> runCatching { e.select(a.s(1)) }.getOrDefault(emptyList()) })
        "dom_op" -> keepAll(op(a.s(0), elementsOf(a.getOrNull(1)), a.s(2)))
        "dom_attr" -> (node(a.getOrNull(0)) as? Element)?.let { e -> if (e.hasAttr(a.s(1))) JsonPrimitive(e.attr(a.s(1))) else JsonNull }?.toString() ?: "null"
        "dom_attrs" -> JsonObject((node(a.getOrNull(0)) as? Element)?.attributes()?.associate { it.key to JsonPrimitive(it.value) }.orEmpty()).toString()
        "dom_info" -> info(node(a.getOrNull(0))).toString()
        "dom_nodes" -> JsonArray(node(a.getOrNull(0))?.childNodes().orEmpty().filter { it is Element || it is TextNode }.map { n ->
            JsonObject(info(n) + ("h" to JsonPrimitive(keep(n))))
        }).toString()
        "dom_text" -> elementsOf(a.getOrNull(0)).joinToString("") { it.text() }
        "dom_html" -> (node(a.getOrNull(0)) as? Element)?.let { if (a.s(1) == "true") it.outerHtml() else it.html() }.orEmpty()
        "dom_is" -> elementsOf(a.getOrNull(0)).any { runCatching { it.`is`(a.s(1)) }.getOrDefault(false) }.toString()
        "dom_remove" -> { elementsOf(a.getOrNull(0)).forEach { it.remove() }; "" }
        "kv_get" -> kv.get(a.s(0)).orEmpty()
        "kv_set" -> { kv.set(a.s(0), a.s(1)); "" }
        "kv_delete" -> kv.delete(a.s(0)).toString()
        "kv_keys" -> JsonArray(kv.keys().map(::JsonPrimitive)).toString()
        "kv_clear" -> { kv.clear(); "" }
        // F-05-N (ADR-057): crypto-js shim, hex in / hex out (ScriptCrypto). A bad key or padding
        // answers "" and the shim throws, like crypto-js's own errors.
        "crypto_hash" -> ScriptCrypto.hash(a.s(0), a.s(1))
        "crypto_hmac" -> ScriptCrypto.hmac(a.s(0), a.s(1), a.s(2))
        "crypto_cipher" -> ScriptCrypto.cipher(a.s(0) == "enc", a.s(1), a.s(2), a.s(3), a.s(4), a.s(5), a.s(6))
        "crypto_evpkdf" -> ScriptCrypto.evpKdf(a.s(0), a.s(1), a.s(2).toIntOrNull() ?: 32, a.s(3).toIntOrNull() ?: 16)
        // r75 bundle parity: the WebCrypto `crypto` global (getRandomValues, randomUUID, subtle.*), same hex rule.
        "crypto_aes" -> WebCrypto.aes(a.s(0) == "enc", WebCrypto.AesKey(a.s(1), a.s(2), a.s(3), a.s(5), a.s(6).toIntOrNull() ?: 128), a.s(4))
        "crypto_pbkdf2" -> WebCrypto.pbkdf2(a.s(0), a.s(1), a.s(2), a.s(3).toIntOrNull() ?: 0, a.s(4).toIntOrNull() ?: 0)
        "crypto_hkdf" -> WebCrypto.hkdf(a.s(0), a.s(1), a.s(2), a.s(3), a.s(4).toIntOrNull() ?: 0)
        "crypto_random" -> WebCrypto.random(a.s(0).toIntOrNull() ?: -1)
        // F-05-S (ADR-058): SkyStream's getAndUnpack and loadExtractor.
        "sky_unpack" -> dev.asfakul.yumeiro.sources.js.JsUnpacker.unpack(a.s(0))
        "sky_extract" -> extract(a.s(0), a.s(1))
        // r36 A5 (#74-7): Vega providers behind a site check (1cinevood, katmovies, hubcloud / gdflix links) ask for
        // openWebView and retry with its cookies. Answered by Yumeiro's own check: the silent pass, then the quiet
        // Verify card if the site wants a tap (never a page popping up by itself). "" = not passed.
        "web_check" -> webCheck(a.s(0))
        "web_cookies" -> JsonObject(webCookies(a.s(0)).mapValues { JsonPrimitive(it.value) }).toString()
        else -> { Log.w(TAG, "$tag: unsupported channel $ch"); "" }
    }

    /**
     * r56 item 30: SkyStream's `solveCaptcha(siteKey, pageUrl)` ([dev.asfakul.yumeiro.online.web.CaptchaTokens]), run on
     * the request pool so the script's event loop keeps going. Answers `{statusCode:200, body:token}` or
     * `{statusCode:200, body:"", error:why}`; private addresses are refused like any request.
     */
    private fun captcha(raw: String): String {
        val a = RepoFormats.json.parseToJsonElement(raw) as JsonArray
        val url = a.s(1)
        val left = deadline - System.currentTimeMillis() - 1_000
        val why = when {
            webUrl(url) == null -> dev.asfakul.yumeiro.network.PublicOnly.MESSAGE
            left <= 5_000 -> "This call ran out of time"
            else -> null
        }
        val answer = if (why != null) dev.asfakul.yumeiro.online.web.CaptchaTokens.Answer()
            else captchaSolver(a.s(0), url, a.s(2).ifBlank { tag }, minOf(left, CAPTCHA_MS))
        Log.i(TAG, "$tag captcha: ${if (answer.token != null) "token" else why ?: answer.fail}")
        return buildJsonObject {
            put("statusCode", 200)
            put("body", answer.token.orEmpty())
            if (answer.token == null) put("error", why ?: answer.fail?.message ?: "The check did not pass")
        }.toString()
    }

    private fun webUrl(url: String): String? {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        // r55 SEC: the Google / YouTube session (YouTube sign-in) is never handed to a script.
        if (dev.asfakul.yumeiro.network.AccountCookies.isAccountUrl(url)) return null
        val hostName = runCatching { java.net.URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val public = runCatching { java.net.InetAddress.getAllByName(hostName).none(dev.asfakul.yumeiro.network.PublicOnly::isPrivate) }.getOrDefault(false)
        return if (public) hostName else null
    }

    private fun webCheck(url: String): String {
        requests++
        if (requests > MAX_REQUESTS) error("This source made too many requests in one call")
        webUrl(url) ?: error(dev.asfakul.yumeiro.network.PublicOnly.MESSAGE)
        val left = deadline - System.currentTimeMillis() - 1_000
        if (left <= 0) error("This call ran out of time")
        val c = checker(url, minOf(left, CHECK_MS)) ?: return ""
        val cookie = c.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        return buildJsonObject {
            put("url", url); put("cookies", cookie); put("cookie", cookie); put("userAgent", c.userAgent)
        }.toString()
    }

    private fun webCookies(url: String): Map<String, String> {
        webUrl(url) ?: return emptyMap()
        return cookieReader(url).split(';').mapNotNull { part ->
            val k = part.substringBefore('=').trim(); val v = part.substringAfter('=', "").trim()
            if (k.isEmpty() || v.isEmpty()) null else k to v
        }.toMap()
    }

    /**
     * F-05-S: a video host link resolved by CloudStream's extractor collection (the same one
     * Mangayomi sources use through [JsBridge]). Counts as a request and stays inside the call's
     * time; private addresses are refused before any extractor runs.
     */
    private fun extract(url: String, referer: String): String {
        requests++
        if (requests > MAX_REQUESTS) error("This source made too many requests in one call")
        require(url.startsWith("https://") || url.startsWith("http://")) { "Only web links can be resolved" }
        val hostName = runCatching { java.net.URI(url).host }.getOrNull() ?: error("Bad link")
        require(java.net.InetAddress.getAllByName(hostName).none(dev.asfakul.yumeiro.network.PublicOnly::isPrivate)) { dev.asfakul.yumeiro.network.PublicOnly.MESSAGE }
        val left = deadline - System.currentTimeMillis() - 1_000
        if (left <= 0) error("This call ran out of time")
        val out = java.util.Collections.synchronizedList(mutableListOf<JsonObject>())
        val subs = java.util.Collections.synchronizedList(mutableListOf<JsonObject>())
        kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeoutOrNull(minOf(left, EXTRACT_MS)) {
                com.lagradost.cloudstream3.utils.loadExtractor(url, referer.ifBlank { null },
                    { s -> subs += buildJsonObject { put("url", s.url); put("label", s.lang); put("lang", s.lang) } }) { l ->
                    out += buildJsonObject {
                        put("url", l.url)
                        put("source", l.source)
                        put("quality", if (l.quality > 0) "${l.quality}p" else l.name)
                        put("headers", JsonObject((l.headers + listOfNotNull(l.referer.takeIf { it.isNotBlank() }?.let { "Referer" to it })).mapValues { JsonPrimitive(it.value) }))
                    }
                }
            }
        }
        return JsonArray(out.toList().map { JsonObject(it + ("subtitles" to JsonArray(subs.toList()))) }).toString()
    }

    private fun info(n: Node?): JsonObject = when (n) {
        is TextNode -> buildJsonObject { put("type", "text"); put("data", n.wholeText) }
        is org.jsoup.nodes.Document -> buildJsonObject { put("type", "root") }
        is Element -> buildJsonObject { put("type", "tag"); put("tag", n.tagName()) }
        else -> buildJsonObject { put("type", "other") }
    }

    /** cheerio traversal names on jsoup. An empty selector means "no filter". */
    private fun op(name: String, list: List<Element>, css: String): List<Node> {
        fun Element.ok() = css.isBlank() || runCatching { `is`(css) }.getOrDefault(false)
        return when (name) {
            "children" -> list.flatMap { it.children() }.filter { it.ok() }
            "parent" -> list.mapNotNull { it.parent() }.filter { it.ok() }
            "parents" -> list.flatMap { it.parents() }.filter { it.ok() }
            "closest" -> list.mapNotNull { e -> generateSequence(e) { it.parent() }.firstOrNull { css.isNotBlank() && it.ok() } }
            "next" -> list.mapNotNull { it.nextElementSibling() }.filter { it.ok() }
            "prev" -> list.mapNotNull { it.previousElementSibling() }.filter { it.ok() }
            "nextAll" -> list.flatMap { it.nextElementSiblings() }.filter { it.ok() }
            "prevAll" -> list.flatMap { it.previousElementSiblings() }.filter { it.ok() }
            "siblings" -> list.flatMap { it.siblingElements() }.filter { it.ok() }
            "filter" -> list.filter { css.isNotBlank() && it.ok() }
            "not" -> list.filter { !(css.isNotBlank() && it.ok()) }
            "has" -> list.filter { e -> css.isNotBlank() && runCatching { e.selectFirst(css) != null }.getOrDefault(false) }
            "clone" -> list.map { it.clone() }
            else -> emptyList()
        }
    }

    /** Per-provider store, capped at [MAX_KV_BYTES] in total so a script can't fill the disk. */
    internal class KvStore(context: Context, name: String) {
        private val p = context.getSharedPreferences("script_kv_$name", Context.MODE_PRIVATE)
        fun get(k: String): String? = p.getString(k, null)
        fun set(k: String, v: String) {
            val size = p.all.entries.sumOf { (key, value) -> if (key == k) 0 else key.length + value.toString().length } + k.length + v.length
            if (size > MAX_KV_BYTES) error("This source's storage is full")
            p.edit().putString(k, v).apply()
        }
        fun delete(k: String): Boolean = p.contains(k).also { p.edit().remove(k).apply() }
        fun keys(): List<String> = p.all.keys.toList()
        fun clear() = p.edit().clear().apply()
    }

    companion object {
        private const val TAG = "ScriptHost"
        /**
         * Proposal F-05 §4 set 30 requests per call. r54 item 30: real SkyStream plugins ask far more in one call
         * (ScreenScape: 18 catalog rows, then 30+ servers, each link checked; All-in-one merges 28 plugins), and
         * SkyStream itself sets no count. The call's time budget is the real limit; this cap only stops a loop.
         */
        const val MAX_REQUESTS = 400
        /** r54 item 30: requests one call runs at the same time. */
        const val PARALLEL = 12
        private val FAILED = buildJsonObject { put("statusCode", 0); put("body", ""); put("headers", JsonObject(emptyMap())) }.toString()
        /**
         * r62 item 30: 256 KB. SkyStream plugins keep caches in their preferences (Net77: its verified session and up
         * to 900 titles, about 60 KB), and SkyStream sets no limit; at 64 KB the write failed and the plugin started
         * over on every call. Still a limit, so a script can't fill the disk.
         */
        const val MAX_KV_BYTES = 256 * 1024
        /** F-05-S: one `loadExtractor` call, within what is left of the call budget. */
        const val EXTRACT_MS = 15_000L
        /** r36 A5: the longest one site check may take inside a call (the silent pass gives up sooner). */
        const val CHECK_MS = 25_000L

        /** r56: the longest a plugin's Turnstile check may wait (SkyStream plugins give it 60 s). */
        const val CAPTCHA_MS = 60_000L

        /** r56: the Turnstile check (tests swap it). */
        @Volatile internal var captchaSolver: (siteKey: String, url: String, label: String, ms: Long) -> dev.asfakul.yumeiro.online.web.CaptchaTokens.Answer =
            { key, url, label, ms -> kotlinx.coroutines.runBlocking { dev.asfakul.yumeiro.online.web.CaptchaTokens.turnstile(key, url, label, ms) } }

        /** r36 A5: Yumeiro's site check (tests swap it). */
        @Volatile internal var checker: (url: String, timeoutMs: Long) -> dev.asfakul.yumeiro.online.web.BrowserCheck.Clearance? = { url, ms ->
            kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(ms) { dev.asfakul.yumeiro.online.web.BrowserCheck.solve(url, interactive = true) } }
        }

        /** r36 A5: the WebView's cookies for a link (tests swap it). */
        @Volatile internal var cookieReader: (url: String) -> String = { url ->
            runCatching { android.webkit.CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
        }
    }
}
