/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

/**
 * r72 item 46 (StreamLah #43): Settings → "Play Live TV in": Same as videos / Yumeiro player / Ask each time / any
 * installed video player. Studied (ideas only): IPTV Smarters' Player Selection gives Live TV, Movies and Series a
 * player each; TiviMate's "Use external player: For VOD only" keeps channels inside. Here Live TV gets its own choice
 * and everything else keeps the Default player.
 *
 * Saved as text: "same", "yumeiro", "ask" or "app:<package>".
 */
object LivePlayer {
    const val SAME = "same"
    const val YUMEIRO = "yumeiro"
    const val ASK = "ask"
    private const val APP = "app:"

    fun app(pkg: String): String = APP + pkg
    fun pkgOf(saved: String): String? = saved.takeIf { it.startsWith(APP) }?.removePrefix(APP)?.takeIf { it.isNotBlank() }

    /** Unknown or broken saved values read as "same" (the old behaviour). */
    fun sanitize(saved: String?): String = when {
        saved == YUMEIRO || saved == ASK -> saved
        saved != null && pkgOf(saved) != null -> saved
        else -> SAME
    }

    sealed interface Choice {
        data object Yumeiro : Choice
        data object Ask : Choice
        /** [pkg] null = the Default external player (or Android's chooser). */
        data class Other(val pkg: String?) : Choice
    }

    /** What happens once a video is ready to play. Only Live TV channels look at [liveSetting]. */
    fun decide(isLiveTv: Boolean, liveSetting: String, default: VideoPrefs.DefaultPlayer): Choice {
        val live = sanitize(liveSetting)
        if (isLiveTv && live != SAME) return when (live) {
            YUMEIRO -> Choice.Yumeiro
            ASK -> Choice.Ask
            else -> Choice.Other(pkgOf(live))
        }
        return when (default) {
            VideoPrefs.DefaultPlayer.YUMEIRO -> Choice.Yumeiro
            VideoPrefs.DefaultPlayer.ASK -> Choice.Ask
            VideoPrefs.DefaultPlayer.EXTERNAL -> Choice.Other(null)
        }
    }

    /** Ids of the videos opened from a Live TV list in this run (IncomingMedia, Recent.LIVE). */
    private val liveIds = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    fun markLive(id: String) {
        synchronized(liveIds) {
            liveIds.remove(id); liveIds.add(id)
            while (liveIds.size > 300) liveIds.remove(liveIds.first())
        }
    }
    fun isLive(id: String): Boolean = id in liveIds
}
