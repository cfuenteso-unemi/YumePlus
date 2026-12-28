/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package app.cash.quickjs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.Closeable

/**
 * The `app.cash.quickjs.QuickJs` API that Mihon hands to extensions (Keiyoushi lib 1.6 sources use
 * it to unpack obfuscated scripts), backed by the QuickJS engine Yumeiro already ships — so there
 * is one native QuickJS in the APK, not two. Calls are blocking, like the original, and run on the
 * caller's thread. Scripts are sandboxed: no Java objects are exposed to them.
 *
 * Results follow the original contract: String, Integer / Double, Boolean, null; arrays come back
 * as `Object[]`. A script error (or the SRC-1 time limit) throws [QuickJsException], as the original does.
 */
class QuickJs private constructor(private val js: com.dokar.quickjs.QuickJs) : Closeable {

    /** Evaluates [script] and returns its result. */
    fun evaluate(script: String, fileName: String): Any? = convert(guarded { runBlocking(Dispatchers.Unconfined) {
        js.evaluate<Any?>(script, fileName, false)
    } })

    fun evaluate(script: String): Any? = evaluate(script, "?")

    /** Compiles [sourceCode] to QuickJS bytecode for [execute]. */
    fun compile(sourceCode: String, fileName: String): ByteArray = guarded { js.compile(sourceCode, fileName, false) }

    /** Runs bytecode from [compile]. */
    fun execute(bytecode: ByteArray): Any? = convert(guarded { runBlocking(Dispatchers.Unconfined) { js.evaluate<Any?>(bytecode) } })

    /** r75: a script error surfaces as [QuickJsException], the type Mihon's API throws and extensions catch. */
    private inline fun <T> guarded(block: () -> T): T = try { block() } catch (e: com.dokar.quickjs.QuickJsException) {
        throw QuickJsException(e.message, e.stack).apply { initCause(e) }
    }

    override fun close() = dev.asfakul.yumeiro.sources.js.QuickJsGuard.close(js)

    private fun convert(v: Any?): Any? = when (v) {
        null, Unit -> null
        is List<*> -> v.map(::convert).toTypedArray()
        is Array<*> -> v.map(::convert).toTypedArray()
        is Long -> if (v in Int.MIN_VALUE..Int.MAX_VALUE) v.toInt() else v.toDouble()
        is Float -> v.toDouble()
        else -> v
    }

    companion object {
        /** A new, isolated JavaScript runtime. Close it when done. */
        @JvmStatic
        fun create(): QuickJs = QuickJs(dev.asfakul.yumeiro.sources.js.QuickJsGuard.create(Dispatchers.Unconfined).also {
            // SRC-1: an extension's script that loops is stopped instead of hanging its thread forever.
            it.evaluationTimeoutMillis = HELPER_TIMEOUT_MS
        })

        /** SRC-1: same limit as eu.kanade.tachiyomi.network.JavaScriptEngine. */
        const val HELPER_TIMEOUT_MS = 10_000L
    }
}
