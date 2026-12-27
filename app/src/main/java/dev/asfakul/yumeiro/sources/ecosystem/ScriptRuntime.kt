/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.sources.js.QuickJsGuard
import android.content.Context
import android.content.pm.PackageManager
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsInterruptedException
import com.dokar.quickjs.binding.FunctionBinding
import dev.asfakul.yumeiro.DeviceClass
import eu.kanade.tachiyomi.network.NetworkHelper
import dev.asfakul.yumeiro.sources.js.JsBridge
import dev.asfakul.yumeiro.sources.js.JsPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import java.io.File

/**
 * ADR-047: the one script runtime every JavaScript ecosystem adapter shares (Vega, Nuvio since
 * ADR-057; SkyStream plugs into the same call when its adapter ships). Rules from proposal F-05 §4:
 * - a fresh QuickJS per call, closed afterwards, so nothing leaks between titles or providers;
 * - memory 48 MB (32 MB on low-end phones and TV), stack 1 MB, evaluation limit per evaluate and
 *   a whole-call budget;
 * - at most 4 calls at once (2 on low-end and TV), on a background dispatcher;
 * - network only through [JsBridge] (SRC-2 private-network guard, 5 MB cap), 30 requests a call.
 */
object ScriptRuntime {
    const val CALL_BUDGET_MS = 25_000L
    /**
     * r56 item 26/30: a title page or a stream lookup of a SkyStream plugin. SkyStream gives a plugin call 90 s
     * (TJ-Plugins' notes: "the app gives 90 s"; its stand-alone plugins plan their stream lookups for 60 s), and
     * CloudStream gives loadLinks 2 min. With 25 s, HiCine, RareAnimes and All-in-one were stopped mid-lookup
     * (50067505828). Home and search keep [CALL_BUDGET_MS]: many sources answer those at once.
     */
    const val SLOW_CALL_BUDGET_MS = 90_000L

    /** r56: the whole call's time. A SkyStream title page or stream lookup gets [SLOW_CALL_BUDGET_MS]. */
    internal fun budgetOf(invoker: String, fn: String): Long =
        if (invoker == "__invokeSky" && (fn == "load" || fn == "loadStreams")) SLOW_CALL_BUDGET_MS
        // r72 item 44: Seanime gives an extension call no short limit; episode lists and servers often take several pages.
        else if (invoker == "__invokeSea" && fn in SEA_SLOW) SLOW_CALL_BUDGET_MS
        else CALL_BUDGET_MS
    private val SEA_SLOW = setOf("findEpisodes", "findEpisodeServer", "findChapters", "findChapterPages", "getAnimeMetadata", "__strip")

    const val EVAL_TIMEOUT_MS = 20_000L
    /**
     * One network request; well under the call budget so a hung host can't hold a call open. r56: 15 s, SkyStream's
     * own HTTP timeout (TJ-Plugins test their plugins against it); 12 s cut slow mirror pages the plugins expect.
     */
    const val REQUEST_TIMEOUT_MS = 15_000L
    /** r54 item 30: longest single wait for a request; the loop looks at its clock again after it. */
    private const val WAIT_SLICE_MS = 250L
    /** Turns with nothing running, no timer and no answer before the call counts as "didn't answer". */
    private const val MAX_IDLE = 50
    /** A stuck interval can't spin the loop forever inside the budget. */
    private const val MAX_TURNS = 20_000

    @Volatile private var runtimeJs: String? = null
    @Volatile private var gate: Semaphore? = null
    @Volatile private var http: okhttp3.OkHttpClient? = null

    /** One client for every script call (a new [NetworkHelper] per call would open a second disk cache on the same folder). */
    private fun client(context: Context): okhttp3.OkHttpClient = http ?: synchronized(this) {
        http ?: NetworkHelper(context).client.newBuilder()
            .callTimeout(REQUEST_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build().also { http = it }
    }

    private fun constrained(context: Context): Boolean =
        DeviceClass.lowEnd || context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    private fun gate(context: Context): Semaphore = gate ?: synchronized(this) {
        gate ?: Semaphore(if (constrained(context)) 2 else 4).also { gate = it }
    }

    /**
     * One module of a plugin: its name (`posts`) and code file. F-05-S: a [raw] module (SkyStream's
     * plugin.js) runs as a plain script, so its top-level functions become globals as in SkyStream.
     * [code] replaces reading [file] (a SkyStream plugin is read out of its .sky zip).
     */
    data class Module(val name: String, val file: File, val raw: Boolean = false, val code: String? = null)

    /**
     * Loads [modules] as CommonJS modules, calls `require(entry)[fn](args)`, awaits it and returns
     * the JSON result. [storeName] keys the provider's own small key/value store.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun call(
        context: Context,
        storeName: String,
        modules: List<Module>,
        entry: String,
        fn: String,
        argsJson: String,
        /** F-05-N (ADR-057): `__invoke` passes one args object (Vega); `__invokePositional` spreads a JSON array (Nuvio). */
        invoker: String = "__invoke",
        /** F-05-N: globals set before the modules load, name to JSON value (e.g. `SCRAPER_ID`). */
        globals: Map<String, String> = emptyMap(),
        /** F-05-S (ADR-058): extra runtime files from assets/js, run after provider_runtime.js (`sky_runtime.js`). */
        preludes: List<String> = emptyList(),
    ): JsonElement {
        require(invoker == "__invoke" || invoker == "__invokePositional" || invoker == "__invokeSky" || invoker == "__invokeZan" || invoker == "__invokeSora" || invoker == "__invokeSea") { "Unknown invoker" }
        require(preludes.all { it in PRELUDES }) { "Unknown runtime file" }
        val app = context.applicationContext
        val budget = budgetOf(invoker, fn)
        return gate(app).withPermit {
            withTimeout(budget) {
                withContext(Dispatchers.IO) {
                    val bridge = JsBridge(app, client(app), JsPreferences(app, "script_$storeName"))
                    // QuickJS can only stop running JavaScript, not a blocking host call, so the
                    // budget is enforced in both places: each evaluate gets what is left of it, and
                    // the host refuses requests once it is spent.
                    val deadline = System.currentTimeMillis() + budget - 500
                    val host = ScriptHost(bridge, ScriptHost.KvStore(app, storeName), storeName, deadline)
                    var result: String? = null
                    var failure: String? = null
                    val q = QuickJsGuard.create(Dispatchers.IO.limitedParallelism(1))
                    fun left() = (deadline - System.currentTimeMillis()).coerceIn(1L, EVAL_TIMEOUT_MS)
                    try {
                        q.memoryLimit = (if (constrained(app)) 32L else 48L) * 1024 * 1024
                        q.maxStackSize = 1L * 1024 * 1024
                        q.defineBinding("sendMessage", FunctionBinding<Any?> { args ->
                            host.handle(args.getOrNull(0)?.toString().orEmpty(), args.getOrNull(1)?.toString() ?: "[]")
                        })
                        q.defineBinding("__result", FunctionBinding<Any?> { args -> result = args.getOrNull(0)?.toString(); null })
                        q.defineBinding("__error", FunctionBinding<Any?> { args -> failure = args.getOrNull(0)?.toString() ?: "error"; null })
                        q.evaluationTimeoutMillis = left()
                        q.evaluate<Any?>(runtime(app), "provider_runtime.js", false)
                        for (pre in preludes) {
                            q.evaluationTimeoutMillis = left()
                            q.evaluate<Any?>(asset(app, pre), pre, false)
                        }
                        // F-05-N-ERR: thrown errors are reported with their message first.
                        val all = globals + ("__ERR_MESSAGE" to dev.asfakul.yumeiro.FeatureFlags.isOn(
                            dev.asfakul.yumeiro.FeatureFlags.Flag.SCRIPT_ERROR_MESSAGE).toString())
                        if (all.isNotEmpty()) {
                            val set = all.entries.joinToString("\n") { (k, v) -> "globalThis[${quote(k)}] = JSON.parse(${quote(v)});" }
                            q.evaluate<Any?>(set, "globals.js", false)
                        }
                        for (m in modules) {
                            val code = m.code ?: m.file.readText()
                            q.evaluationTimeoutMillis = left()
                            // r48 item 18: a plain script's last statement is its value, and QuickJS hands that value to
                            // Kotlin; real SkyStream plugins often end with an object that refers to itself (e.g. an
                            // assignment to globalThis), which failed every call with "TypeError: circular reference".
                            // `void 0` ends the script with nothing to hand over; its globals stay as they are.
                            if (m.raw) q.evaluate<Any?>(code + "\n;void 0;", "${m.name}.js", false)
                            else q.evaluate<Any?>("__defineModule(${quote(m.name)}, function (module, exports, require) {\n$code\n});", "${m.name}.js", false)
                        }
                        q.evaluationTimeoutMillis = left()
                        // __invokeSky looks the function up among the globals: no module name.
                        val call = if (invoker == "__invokeSky" || invoker == "__invokeZan" || invoker == "__invokeSora" || invoker == "__invokeSea") "$invoker(${quote(fn)}, ${quote(argsJson)})"
                            else "$invoker(${quote(entry)}, ${quote(fn)}, ${quote(argsJson)})"
                        q.evaluate<Any?>(call, "call.js", false)
                        EventLoop(q, host, deadline).run { result != null || failure != null }
                        failure?.let { throw ScriptException(it.lineSequence().first().take(300)) }
                        RepoFormats.json.parseToJsonElement(result ?: throw ScriptException("The source didn't answer"))
                    } catch (e: QuickJsInterruptedException) {
                        throw ScriptException(STOPPED, e)
                    } finally {
                        host.close()
                        runCatching { QuickJsGuard.close(q) }
                    }
                }
            }
        }
    }

    /**
     * r54 item 30: the call's event loop, as in a browser or SkyStream. Each turn hands finished requests back to
     * the script (their promise jobs run inside that evaluate), and runs a timer when it is due. While requests are
     * running it waits for whichever comes first, an answer or the next timer; with nothing running, a timer runs at
     * once (no point waiting on a clock nobody else is racing). It ends when the script answers, when nothing is
     * left that could make it answer, or when the call's budget is spent.
     */
    private class EventLoop(private val q: QuickJs, private val host: ScriptHost, private val deadline: Long) {
        private fun left() = (deadline - System.currentTimeMillis()).coerceIn(1L, EVAL_TIMEOUT_MS)

        private suspend fun eval(code: String): Any? {
            q.evaluationTimeoutMillis = left()
            return q.evaluate<Any?>(code, "loop.js", false)
        }

        private suspend fun deliver(ids: List<Int>) { for (id in ids) eval("__httpDone($id)") }

        suspend fun run(answered: () -> Boolean) {
            var idle = 0
            var turns = 0
            while (!answered() && turns++ < MAX_TURNS) {
                if (!turn() && ++idle > MAX_IDLE) return
            }
        }

        /** One turn; false when nothing ran and nothing is running (the script may never answer). */
        private suspend fun turn(): Boolean {
            val now = System.currentTimeMillis()
            if (now >= deadline) throw ScriptException(STOPPED)
            val next = (eval("__nextTimer()") as? Number)?.toLong() ?: -1L
            val wait = when {
                host.inFlight == 0 -> 0L
                next >= 0 -> (next - now).coerceIn(0L, WAIT_SLICE_MS)
                else -> WAIT_SLICE_MS
            }
            val ready = host.ready(wait)
            val timerDue = next >= 0 && (host.inFlight == 0 || System.currentTimeMillis() >= next)
            when {
                ready.isNotEmpty() -> deliver(ready)
                timerDue -> eval("__runTimer()")
                host.inFlight == 0 -> eval("0")
            }
            return ready.isNotEmpty() || timerDue || host.inFlight > 0
        }
    }

    private fun runtime(context: Context): String = runtimeJs
        ?: context.assets.open("js/provider_runtime.js").bufferedReader().use { it.readText() }.also { runtimeJs = it }

    /** F-05-S: runtime files a call may add, read once each. */
    val PRELUDES = setOf("sky_runtime.js", "zangetsu_runtime.js", "sora_runtime.js", "seanime_runtime.js", "seanime_ts.js")
    private val preludeJs = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun asset(context: Context, name: String): String =
        preludeJs.getOrPut(name) { context.assets.open("js/$name").bufferedReader().use { it.readText() } }

    /** A JS string literal for [s] (JSON string escaping is valid JS). */
    internal fun quote(s: String): String = kotlinx.serialization.json.JsonPrimitive(s).toString()

    class ScriptException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

    val STOPPED: String get() = tr(R.string.this_source_took_too_long_and, "This source took too long and was stopped")
}
