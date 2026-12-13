/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.diagnostics.DiagLog
import dev.asfakul.yumeiro.l10n.tr

/**
 * Q1 (r52): what the player says about sources it did not offer. It used to print "N protected sources skipped" for
 * every skip: torrents, links Android can't open, extensions that failed or ran out of time, and DRM alike, and
 * dropped the reasons. Now the line names the real reasons, largest first, and each distinct reason goes to the
 * private diagnostics log (scrubbed by [DiagLog]).
 */
object SkipReport {
    /** "39 sources skipped: 30 torrent, 6 failed in their extension, 3 with DRM Android can't open." or null. */
    fun summary(skips: Map<SkipKind, Int>, total: Int = skips.values.sum()): String? {
        if (total <= 0) return null
        val parts = skips.entries.filter { it.value > 0 }.sortedWith(compareByDescending<Map.Entry<SkipKind, Int>> { it.value }.thenBy { it.key.ordinal })
            .map { (k, n) -> part(k, n) }
        val head = if (total == 1) tr(R.string.one_source_skipped, "1 source skipped") else tr(R.string.n_sources_skipped, "%1\$d sources skipped", total)
        return if (parts.isEmpty()) "$head." else "$head: ${parts.joinToString(", ")}."
    }

    internal fun part(kind: SkipKind, n: Int): String = when (kind) {
        SkipKind.DRM -> tr(R.string.skip_part_drm, "%1\$d with DRM Android can't open", n)
        SkipKind.TORRENT -> tr(R.string.skip_part_torrent, "%1\$d torrent", n)
        SkipKind.UNSUPPORTED -> tr(R.string.skip_part_unsupported, "%1\$d unsupported link", n)
        SkipKind.FAILED -> tr(R.string.skip_part_failed, "%1\$d failed in their extension", n)
        SkipKind.TIMEOUT -> tr(R.string.skip_part_timeout, "%1\$d too slow to answer", n)
    }

    /** One diagnostics line for a skipped source: the extension, the category and its reason (no link, no key). */
    fun log(from: String, ev: LinkEvent.Skipped) {
        val cat = if (ev.kind == SkipKind.FAILED || ev.kind == SkipKind.TIMEOUT) DiagLog.Cat.ERROR else DiagLog.Cat.FEATURE
        runCatching { DiagLog.log(cat, "Sources", "$from: skipped (${ev.kind.name.lowercase()}): ${ev.reason}", key = "skip|$from|${ev.kind}") }
    }
}
