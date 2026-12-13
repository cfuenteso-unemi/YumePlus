/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r52

import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Q6 (r52): which title answers are never kept, and when a saved title page is refreshed in the background. */
class Q6HollowDetailsTest {
    private fun d(kind: OnlineKind, eps: Map<String, List<OnlineEpisode>>, play: String? = null, unsupported: String? = null) = OnlineDetail(
        "A", "u", "T", kind, "", null, null, emptyMap(), null, null, emptyList(), null, null, null, play, eps, emptyMap(), emptyList(),
        unsupportedReason = unsupported,
    )
    private val ep = OnlineEpisode("e1", null, 1, 1, null, null, null)

    @Test fun aSeriesWithNoEpisodesIsHollow() {
        assertTrue(OnlineRepository.isHollow(d(OnlineKind.SERIES, emptyMap())))
        assertTrue(OnlineRepository.isHollow(d(OnlineKind.ANIME, mapOf("Sub" to emptyList(), "Dub" to emptyList()))))
    }

    @Test fun anythingPlayableOrExplainedIsNot() {
        assertFalse(OnlineRepository.isHollow(d(OnlineKind.ANIME, mapOf("Sub" to listOf(ep), "Dub" to emptyList()))))
        assertFalse(OnlineRepository.isHollow(d(OnlineKind.MOVIE, emptyMap(), play = "m")))
        assertFalse(OnlineRepository.isHollow(d(OnlineKind.MOVIE, emptyMap())))
        assertFalse(OnlineRepository.isHollow(d(OnlineKind.SERIES, emptyMap(), unsupported = "Torrent sources aren't supported")))
    }

    @Test fun onlyOldSavedCopiesAreRefreshed() {
        assertFalse(OnlineRepository.shouldRevalidate(null))
        assertFalse(OnlineRepository.shouldRevalidate(5 * 60_000L))
        assertTrue(OnlineRepository.shouldRevalidate(2 * 3_600_000L))
    }
}
