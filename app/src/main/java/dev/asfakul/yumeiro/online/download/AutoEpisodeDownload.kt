/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineSession

internal object AutoEpisodeDownload {
    data class Selection(val version: String, val episodes: List<Pair<Int, OnlineEpisode>>)

    fun select(
        versions: List<String>,
        episodesByVersion: Map<String, List<OnlineEpisode>>,
        preferredVersion: String?,
        newCount: Int,
        maxEpisodes: Int,
    ): Selection? {
        if (newCount <= 0 || maxEpisodes <= 0) return null
        val availableVersions = episodesByVersion.keys.toList().ifEmpty { versions }
        val version = preferredVersion?.takeIf { it in episodesByVersion }
            ?: OnlineSession.defaultVersion(availableVersions)
        val episodes = episodesByVersion[version].orEmpty()
        val largestCount = episodesByVersion.values.maxOfOrNull { it.size } ?: return null
        // The bookmark tracks the largest version count; a shorter dub/sub list cannot identify the new items safely.
        if (episodes.isEmpty() || episodes.size != largestCount) return null
        if (episodes.any { it.episode == null || it.data.isBlank() } || episodes.map { it.data }.distinct().size != episodes.size) return null

        val newest = episodes.withIndex()
            .sortedWith(compareByDescending<IndexedValue<OnlineEpisode>> { it.value.season ?: 0 }.thenByDescending { it.value.episode })
            .take(minOf(newCount, maxEpisodes))
            .sortedWith(compareBy<IndexedValue<OnlineEpisode>> { it.value.season ?: 0 }.thenBy { it.value.episode })
        return Selection(version, newest.mapIndexed { index, item -> index to item.value })
    }
}
