/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

/**
 * r62 item 3: when a signed stream link stops working, read from the link itself.
 *
 * Video hosts sign their links with an end time in the query: an epoch (`expires`, `expire`, `exp`, `e`,
 * `Expires` of CloudFront, `exp=` inside an Akamai `hdnts` / `__token__`) or a start plus a lifetime
 * (`X-Amz-Date` + `X-Amz-Expires`, S3 / R2 presigned links). A link kept for later (the next episode prepared
 * in advance, a link list read a while ago) is checked before it is played: an expired one is dropped so the
 * source is asked again for a fresh one, instead of a 403 the player then has to recover from.
 *
 * Pure (no Android), so it is unit-tested. Unknown links have no known end (null): they are kept.
 */
object SignedUrl {
    /** Links ending within this margin count as expired (the player still needs to fetch the segments). */
    const val MARGIN_MS = 60_000L

    private val EPOCH_KEYS = listOf("expires", "expire", "expiry", "exp", "e", "validto", "valid_to", "deadline")
    private val TOKEN_KEYS = listOf("hdnts", "hdnea", "__token__", "token")
    private val EPOCH = Regex("^\\d{10}(\\d{3})?$")
    private val AMZ_DATE = Regex("^(\\d{4})(\\d{2})(\\d{2})T(\\d{2})(\\d{2})(\\d{2})Z$")
    private val TOKEN_EXP = Regex("(?:^|[~&])exp=(\\d{10})(?:$|[~&])")

    /** Earliest plausible end (2001) and latest (2100): other numbers under these names are not times. */
    private const val MIN_S = 1_000_000_000L
    private const val MAX_S = 4_102_444_800L

    /** When [url] stops working (epoch ms), or null when the link names no end time. */
    fun expiresAt(url: String): Long? {
        val q = query(url)
        return amz(q) ?: EPOCH_KEYS.firstNotNullOfOrNull { k -> q[k]?.let(::epochMs) }
            ?: TOKEN_KEYS.firstNotNullOfOrNull { k -> q[k]?.let { v -> TOKEN_EXP.find(v)?.groupValues?.get(1)?.let(::epochMs) } }
    }

    /** True when [url] has expired at [now] (or will within [marginMs]). Links without an end time never are. */
    fun expired(url: String, now: Long = System.currentTimeMillis(), marginMs: Long = MARGIN_MS): Boolean =
        expiresAt(url)?.let { it - marginMs <= now } == true

    private fun epochMs(v: String): Long? {
        if (!EPOCH.matches(v)) return null
        val s = if (v.length == 13) v.toLong() / 1000 else v.toLong()
        return if (s in MIN_S..MAX_S) s * 1000 else null
    }

    private fun amz(q: Map<String, String>): Long? {
        val life = q["x-amz-expires"]?.toLongOrNull()
        val g = q["x-amz-date"]?.let { AMZ_DATE.matchEntire(it) }?.groupValues?.drop(1)?.map(String::toInt)
        if (life == null || g == null) return null
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear(); set(g[0], g[1] - 1, g[2], g[3], g[4], g[5])
        }
        return cal.timeInMillis + life * 1000
    }

    /** The query's keys (lower case) and decoded values; the first value of a repeated key wins. */
    private fun query(url: String): Map<String, String> {
        val raw = url.substringAfter('?', "").substringBefore('#')
        if (raw.isEmpty()) return emptyMap()
        val out = HashMap<String, String>()
        for (part in raw.split('&')) {
            val k = part.substringBefore('=').lowercase()
            if (k.isEmpty() || k in out) continue
            out[k] = runCatching { java.net.URLDecoder.decode(part.substringAfter('=', ""), "UTF-8") }.getOrDefault(part.substringAfter('=', ""))
        }
        return out
    }
}
