/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.content.Context
import dev.asfakul.yumeiro.network.AccountCookies
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.network.PublicOnly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import java.io.File
import java.util.concurrent.TimeUnit

/** #109 item 6: one sandbox for one job (a list, a book page, a chapter); the plugin is loaded into it once. */
class MiruCall internal constructor(val g: Globals, val host: MiruHost) {
    fun has(name: String) = g.get(name).isfunction()

    /** The function's answer, or NIL when the plugin doesn't define it. */
    fun call(name: String, vararg args: LuaValue): LuaValue {
        val f = g.get(name)
        if (!f.isfunction()) return LuaValue.NIL
        return f.invoke(LuaValue.varargsOf(args)).arg1()
    }

    fun text(name: String, vararg args: LuaValue): String? =
        call(name, *args).takeIf { it.isstring() }?.tojstring()?.trim()?.takeIf { it.isNotEmpty() }

    fun global(name: String): String? = g.get(name).takeIf { it.isstring() }?.tojstring()?.trim()?.takeIf { it.isNotEmpty() }

    /** A page the way MiruTime's engine hands it to `getChapterText` / `getPageList`. */
    fun page(url: String): String {
        val r = host.fetch(url, LuaValue.NIL)
        if (!r.get("success").toboolean()) error("${host.pluginId} answered HTTP ${r.get("code").toint()}")
        return r.get("body").tojstring()
    }
}

/** Runs [MiruCall]s for one installed plugin: at most [PARALLEL] at once app-wide, each inside a time budget. */
internal class MiruPlugin(context: Context, val plugin: EcosystemRegistry.Installed, private val dir: File) {
    val app: Context = context.applicationContext
    private val file = File(dir, MiruIndexParser.FILE)
    val baseUrl: String = MiruTimeAdapter.extraStr(plugin, MiruTimeAdapter.BASE) ?: ""

    suspend fun <T> run(budgetMs: Long = CALL_BUDGET_MS, block: MiruCall.() -> T): T = withContext(Dispatchers.IO) {
        gate.withPermit { runInterruptible { once(budgetMs, block) } }
    }

    private fun <T> once(budgetMs: Long, block: MiruCall.() -> T): T {
        val g = MiruLua.sandbox(System.currentTimeMillis() + budgetMs)
        val host = MiruHost(app, client(app), plugin.id, baseUrl, MiruHost.libReader(File(dir, MiruTimeAdapter.LIB_DIR)))
        host.install(g)
        try {
            g.load(file.readText(), "=" + plugin.id).call()
            host.usePreset(g.get("getUserAgentPreset").takeIf { it.isfunction() }?.call()?.optjstring(null))
            return MiruCall(g, host).block()
        } catch (e: LuaError) {
            throw IllegalStateException(host.shownError ?: MiruTimeAdapter.cleanError(e.message), e)
        } catch (e: StackOverflowError) {
            throw IllegalStateException("${plugin.name} went too deep", e)
        }
    }

    companion object {
        const val PARALLEL = 3
        const val CALL_BUDGET_MS = ScriptRuntime.CALL_BUDGET_MS
        const val SLOW_BUDGET_MS = ScriptRuntime.SLOW_CALL_BUDGET_MS
        private val gate = Semaphore(PARALLEL)
        @Volatile private var shared: OkHttpClient? = null

        /** The script client: SRC-2 private-network guard on every hop and no account (Google/YouTube) cookies. */
        fun client(context: Context): OkHttpClient = shared ?: synchronized(this) {
            shared ?: NetworkClient.get(context).let { base ->
                base.newBuilder().addNetworkInterceptor(PublicOnly).addNetworkInterceptor(AccountCookies.Strip)
                    .cookieJar(AccountCookies.ScriptJar(base.cookieJar)).callTimeout(ScriptRuntime.REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
            }.also { shared = it }
        }
    }
}
