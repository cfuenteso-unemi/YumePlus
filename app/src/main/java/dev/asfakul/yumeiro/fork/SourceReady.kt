/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): waits for the source bridges (Mihon, Aniyomi, JS...) before a library update.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import android.os.SystemClock
import android.util.Log
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnboardingGate
import dev.asfakul.yumeiro.sources.Bridges
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import kotlinx.coroutines.delay

/**
 * Why "La fuente no está cargada" showed up for sources that work in the app: the update workers only loaded the
 * CloudStream plugins ([ExtensionManager.ensureLoaded]). Mihon, Aniyomi, JavaScript and the other bridges are
 * started by the screens ([Bridges.start]), so in a worker started by Android (no screen yet) they were never
 * started, and when the app was open the Mihon extensions still needed more than the fixed 20 s to load.
 *
 * [await] starts the bridges and waits until what the update needs is there, or until the sources stop
 * appearing. [why] then says what really happened to a source that is still missing.
 */
object SourceReady {
    private const val TAG = "SourceReady"
    private const val MAX_WAIT_MS = 120_000L
    private const val QUIET_MS = 5_000L

    /** What older versions of the workers wrote; those entries are stale and are removed at the start of a run. */
    private const val LEGACY = "La fuente no está cargada"

    /**
     * Starts every bridge (safe to call again) and waits while [missing] is true. Returns true when nothing is
     * missing any more, false when it gave up (2 min, or the bridges finished loading and nothing new showed up).
     */
    suspend fun await(ctx: Context, missing: () -> Boolean): Boolean {
        val app = ctx.applicationContext
        runCatching { dev.asfakul.yumeiro.profiles.Profiles.init(app) }.onFailure { Log.w(TAG, "profiles", it) }
        runCatching { dev.asfakul.yumeiro.online.OnlineSettings.init(app) }.onFailure { Log.w(TAG, "settings", it) }
        runCatching { ExtensionManager.start(app) }.onFailure { Log.w(TAG, "start", it) }
        runCatching { ExtensionManager.ensureLoaded(app) }.onFailure { Log.w(TAG, "ensureLoaded", it) }
        if (!OnboardingGate.isHeld) runCatching { Bridges.start(app) }.onFailure { Log.w(TAG, "bridges", it) }
        runCatching { dev.asfakul.yumeiro.sources.novel.NovelSources.ensureLoaded(app) }.onFailure { Log.w(TAG, "novels", it) }

        // With the app on screen this loads the WebView plugins that were held back; in background it does nothing.
        runCatching { ExtensionManager.loadWaiting(app) }
        val begin = SystemClock.elapsedRealtime()
        var lastGeneration = SourceHub.state.value.generation + ExtensionManager.state.value.generation
        var lastChange = begin
        while (true) {
            if (!missing()) return true
            val now = SystemClock.elapsedRealtime()
            val generation = SourceHub.state.value.generation + ExtensionManager.state.value.generation
            if (generation != lastGeneration) { lastGeneration = generation; lastChange = now }
            if (now - begin >= MAX_WAIT_MS) return false
            if (settled() && now - lastChange >= QUIET_MS) return false
            delay(500)
        }
    }

    /** True once the Mihon / Aniyomi extensions have been read from disk and published. */
    fun settled(): Boolean = TachiyomiExtensions.state.value.ready

    /** [pending]: the sources are still loading, so it is not a failure of the title; try again later. */
    class Missing(val pending: Boolean, val source: String, val message: String)

    /** Explains a manga source that is still not in [SourceHub] after [await]. */
    fun why(providerId: String): Missing {
        if (!settled()) return Missing(true, providerId, "Las fuentes todavía se están cargando")
        val sourceId = providerId.removePrefix("mihon:").toLongOrNull()
        if (providerId.startsWith("mihon:") && sourceId != null) {
            val ext = TachiyomiExtensions.state.value.installed.firstOrNull { sourceId in it.sourceIds }
            return when {
                ext == null -> Missing(false, providerId, "La extensión de esta fuente no está instalada (o es de otro perfil)")
                !ext.trusted -> Missing(false, ext.name, "La extensión «${ext.name}» no es de confianza todavía: ábrela en Extensiones y confía en ella")
                ext.error != null -> Missing(false, ext.name, "La extensión «${ext.name}» no pudo cargar: ${ext.error}")
                else -> Missing(false, ext.name, "La extensión «${ext.name}» está instalada pero no publicó esta fuente")
            }
        }
        if (providerId.startsWith("js:")) {
            val id = providerId.removePrefix("js:")
            val e = dev.asfakul.yumeiro.sources.js.JsSources.state.value.installed.firstOrNull { it.id == id }
            return if (e == null) Missing(false, providerId, "La fuente JavaScript no está instalada (o es de otro perfil)")
            else Missing(false, e.name, "La fuente JavaScript «${e.name}» está instalada pero no se pudo cargar")
        }
        return Missing(false, providerId, "La fuente no está instalada o no se pudo cargar")
    }

    /** Removes the entries the old version wrote with the wrong message; the ones that still fail are written again. */
    fun clearLegacy(ctx: Context, kind: String) {
        UpdateFailures.read(ctx).filter { it.kind == kind && it.message == LEGACY }.forEach { UpdateFailures.clear(ctx, kind, it.id) }
    }
}
