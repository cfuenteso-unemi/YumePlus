/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import dev.asfakul.yumeiro.sources.ecosystem.MiruLua.fn
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** A Lua table of string pairs → a map (anything else → empty). */
internal fun luaPairs(v: LuaValue): Map<String, String> {
    if (!v.istable()) return emptyMap()
    val out = LinkedHashMap<String, String>()
    var k = LuaValue.NIL
    while (true) {
        val n = v.checktable().next(k)
        k = n.arg1()
        if (k.isnil()) break
        out[k.tojstring()] = n.arg(2).tojstring()
    }
    return out
}

private fun failedAnswer() = LuaTable().also { it.set("success", LuaValue.FALSE); it.set("code", -1); it.set("body", "") }

private fun byteTable(b: ByteArray) = LuaTable().also { t -> b.forEachIndexed { i, x -> t.set(i + 1, LuaValue.valueOf(x.toInt() and 0xFF)) } }

/**
 * #109 item 6: the network half of [MiruHost] — `http_get`, `http_post`, `http_get_batch` and cookies. Every request
 * goes through the script client given by the host; [MiruHost.MAX_REQUESTS] per plugin call.
 */
internal class MiruHttp(private val client: OkHttpClient, private val agent: () -> String) {
    private val requests = AtomicInteger() // batch threads count too

    /** The per-request options of the guide (`timeout`, `followRedirects`, `binary`, `charset`, `method`, `headers`). */
    private class Options(cfg: LuaValue) {
        private val t = cfg.takeIf { it.istable() }
        val timeout = t?.get("timeout")?.optlong(0) ?: 0L
        val follow = t?.get("followRedirects")?.let { !(it.isboolean() && !it.toboolean()) } ?: true
        val binary = t?.get("binary")?.toboolean() == true
        val charset: String? = t?.get("charset")?.optjstring(null)
        val method = t?.get("method")?.optjstring("GET")?.uppercase() ?: "GET"
        val headers = luaPairs(t?.get("headers") ?: LuaValue.NIL)
    }

    fun install(t: LuaTable) {
        t.fn("http_get") { a -> fetch(a.checkjstring(1), a.arg(2)) }
        t.fn("http_post") { a -> fetch(a.checkjstring(1), a.arg(3), a.optjstring(2, "")) }
        t.fn("http_get_batch") { a -> batch(a.checktable(1), a.arg(2)) }
        t.fn("get_cookies") { a ->
            val u = a.checkjstring(1).toHttpUrlOrNull() ?: return@fn LuaTable()
            LuaTable().also { out -> client.cookieJar.loadForRequest(u).forEach { out.set(it.name, it.value) } }
        }
        t.fn("set_cookies") { a ->
            val u = a.checkjstring(1).toHttpUrlOrNull() ?: return@fn LuaValue.NIL
            val list = luaPairs(a.arg(2)).map { (k, v) -> Cookie.Builder().name(k).value(v).domain(u.host).path("/").build() }
            client.cookieJar.saveFromResponse(u, list)
            LuaValue.NIL
        }
    }

    private fun request(url: String, o: Options, body: String?): Request {
        val u = url.toHttpUrlOrNull() ?: luaFail("Not a web link: $url")
        val b = Request.Builder().url(u)
            .header("User-Agent", agent())
            .header("Referer", u.resolve("/").toString()) // keeps a non-default port
            .header("Accept-Language", Locale.getDefault().toLanguageTag() + ",en;q=0.8")
        o.headers.forEach { (k, v) -> b.header(k, v) }
        when {
            body != null -> {
                val type = o.headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
                    ?: if (body.trimStart().startsWith("{") || body.trimStart().startsWith("[")) "application/json" else "application/x-www-form-urlencoded"
                b.post(body.toRequestBody(type.toMediaTypeOrNull()))
            }
            o.method == "HEAD" -> b.head().header("Cache-Control", "no-cache")
            o.method != "GET" -> luaFail("allowed: GET, HEAD")
        }
        return b.build()
    }

    private fun clientFor(o: Options): OkHttpClient = if (o.timeout <= 0 && o.follow) {
        client
    } else {
        client.newBuilder().apply {
            if (o.timeout > 0) callTimeout(o.timeout, TimeUnit.MILLISECONDS)
            if (!o.follow) followRedirects(false).followSslRedirects(false)
        }.build()
    }

    /** One request → `{success, body, code, headers, url}` (never throws for HTTP or network failures). */
    fun fetch(url: String, cfg: LuaValue, body: String? = null): LuaTable {
        if (requests.incrementAndGet() > MiruHost.MAX_REQUESTS) luaFail("Too many requests in one call")
        val o = Options(cfg)
        val out = LuaTable()
        runCatching {
            clientFor(o).newCall(request(url, o, body)).execute().use { r ->
                val bytes = MiruText.capped(r)
                out.set("code", r.code)
                out.set("success", LuaValue.valueOf(r.isSuccessful))
                out.set("body", if (o.binary) byteTable(bytes) else LuaValue.valueOf(MiruText.decode(bytes, o.charset, r.body.contentType()?.charset())))
                out.set("headers", LuaTable().also { h -> r.headers.names().forEach { n -> h.set(n.lowercase(), r.headers[n].orEmpty()) } })
                out.set("url", r.request.url.toString())
            }
        }.onFailure { e ->
            if (e is LuaError) throw e
            out.set("success", LuaValue.FALSE)
            out.set("code", -1)
            out.set("body", "")
            out.set("error", e.message.orEmpty())
        }
        return out
    }

    /** `http_get_batch`: up to 6 at once, same order as asked; a failed one is `{success=false, code=-1}`. */
    private fun batch(items: LuaTable, cfg: LuaValue): LuaTable {
        val n = items.length()
        val pool = Executors.newFixedThreadPool(minOf(BATCH_THREADS, maxOf(1, n)))
        try {
            val jobs = (1..n).map { i ->
                val it = items.get(i)
                val (url, own) = if (it.istable()) it.get("url").tojstring() to merged(cfg, it) else it.tojstring() to cfg
                pool.submit(Callable { oneOfBatch(url, own) })
            }
            return LuaTable().also { out ->
                jobs.forEachIndexed { i, f -> out.set(i + 1, runCatching { f.get(BATCH_WAIT_S, TimeUnit.SECONDS) }.getOrElse { failedAnswer() }) }
            }
        } finally {
            pool.shutdownNow()
        }
    }

    /** The request cap stays a hard stop inside a batch; any other failure is one failed answer. */
    private fun oneOfBatch(url: String, cfg: LuaValue): LuaTable = try {
        fetch(url, cfg)
    } catch (e: LuaError) {
        if ("Too many" in e.message.orEmpty()) throw e else failedAnswer()
    }

    private fun merged(base: LuaValue, own: LuaValue): LuaTable {
        val m = LuaTable()
        listOf(base, own).filter { it.istable() }.forEach { src ->
            listOf("charset", "binary", "followRedirects", "timeout", "method").forEach { k -> src.get(k).takeUnless { it.isnil() }?.let { m.set(k, it) } }
        }
        m.set("headers", LuaTable().also { h -> (luaPairs(base.get("headers")) + luaPairs(own.get("headers"))).forEach { (k, v) -> h.set(k, v) } })
        return m
    }

    private companion object {
        const val BATCH_THREADS = 6
        const val BATCH_WAIT_S = 60L
    }
}
