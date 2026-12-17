/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.tachiyomi

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.json.Json
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory

/**
 * The dependency graph Aniyomi / Mihon extensions expect: they call `Injekt.get<NetworkHelper>()`,
 * `Injekt.get<Application>()`, `Injekt.get<Json>()` and `Injekt.get<ProtoBuf>()` from their own code.
 */
object TachiyomiRuntime {
    @Volatile private var ready = false

    /**
     * forkbycarl EXT-1: exactly Mihon / Chimahon's Json (AppModule): extensions are written and tested against it.
     * The extra isLenient + coerceInputValues made some extensions read their own API wrongly (NHentai's image
     * servers came out as "null", so every cover was "null/galleries/…/thumb.jpg" → HTTP 404).
     */
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    fun init(context: Context) {
        if (ready) return
        synchronized(this) {
            if (ready) return
            val app = context.applicationContext as Application
            Injekt.addSingleton(app)
            Injekt.addSingletonFactory { NetworkHelper(app) }
            Injekt.addSingletonFactory { json }
            Injekt.addSingletonFactory { ProtoBuf }
            Injekt.addSingletonFactory { JavaScriptEngine(app) }
            ready = true
        }
    }
}
