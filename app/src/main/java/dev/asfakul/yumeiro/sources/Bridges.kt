/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources

import android.content.Context
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions

/** Starts every non-CloudStream source bridge once per process. */
object Bridges {
    @Volatile private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        TachiyomiExtensions.start(app)
        dev.asfakul.yumeiro.sources.stremio.StremioAddons.start(app)
        dev.asfakul.yumeiro.sources.servers.HomeServers.start(app)
        dev.asfakul.yumeiro.sources.js.JsSources.start(app)
        dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.start(app)
        dev.asfakul.yumeiro.sources.hub.YumeiroHub.seedDefault(app) // r33 item 35: off on a fresh install
        dev.asfakul.yumeiro.sources.drama.YumeiroDrama.start(app)
        dev.asfakul.yumeiro.sources.classics.YumeiroClassics.start(app)
        dev.asfakul.yumeiro.sources.anime.YumeiroAnime.start(app) // ANIME-1
        dev.asfakul.yumeiro.sources.hub.YumeiroHub.startCatalog(app) // E1-A
        dev.asfakul.yumeiro.sources.wwe.YumeiroWwe.start(app) // 22-Dec item 39
        dev.asfakul.yumeiro.sources.lookup.StreamLookup.start(app) // SEARCH-CAP-1 (A0)
        dev.asfakul.yumeiro.sources.websites.WebsiteSources.start(app) // r54 item 33
    }
}
