/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.stream.EpgGuide
import java.util.Calendar
import java.util.TimeZone

/**
 * r72 item 47: a source whose live channels come with their own guide (Jellyfin and Emby Live TV, whose guide the
 * server builds from its tuners, Schedules Direct or XMLTV). The watch page asks it for the programmes of the
 * channel that plays and shows "Now … (until …) · Next …" exactly as for an M3U playlist's url-tvg guide.
 */
interface LiveGuideSource {
    /** Programmes of the channel opened from [url] (the title's load address), oldest first; empty when none. */
    suspend fun liveGuide(url: String): List<EpgGuide.Programme>
}

object LiveGuide {
    /** The programme on at [now] and the one after it; with nothing on, the next one to start. */
    fun nowNext(list: List<EpgGuide.Programme>, now: Long): Pair<EpgGuide.Programme?, EpgGuide.Programme?> {
        val sorted = list.sortedBy { it.start }
        val i = sorted.indexOfFirst { now >= it.start && now < it.stop }
        return if (i >= 0) sorted[i] to sorted.getOrNull(i + 1) else null to sorted.firstOrNull { it.start > now }
    }

    /** ISO-8601 UTC time as Jellyfin and Emby send it (`2026-12-24T06:00:00.0000000Z`) → epoch ms. */
    fun isoTime(s: String?): Long? {
        val t = s?.trim() ?: return null
        if (t.length < 19 || t[4] != '-' || t[7] != '-' || t[10] != 'T' || t[13] != ':' || t[16] != ':') return null
        val n = listOf(t.substring(0, 4), t.substring(5, 7), t.substring(8, 10), t.substring(11, 13), t.substring(14, 16), t.substring(17, 19))
            .map { it.toIntOrNull() ?: return null }
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(n[0], n[1] - 1, n[2], n[3], n[4], n[5]) }
        // An explicit offset after the seconds (rare; Jellyfin sends Z) moves the time back to UTC.
        val tail = t.substring(19).dropWhile { it == '.' || it.isDigit() }
        val off = if (tail.length >= 6 && (tail[0] == '+' || tail[0] == '-') && tail[3] == ':') {
            val m = (tail.substring(1, 3).toIntOrNull() ?: 0) * 60 + (tail.substring(4, 6).toIntOrNull() ?: 0)
            (if (tail[0] == '-') -m else m) * 60_000L
        } else 0L
        return cal.timeInMillis - off
    }
}
