package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YumePlus2141Test {
    @Test fun onlyEligibleInstalledPackagesOfTheReviewedKindAreOffered() {
        val apk = TachiyomiExtensions.Installed(
            "a", "Alpha", Kind.ANIME, "1", 1L, 1.0, false, "signer", false, 0,
        )
        val adult = apk.copy(pkg = "adult", nsfw = true)
        val manga = apk.copy(pkg = "manga", kind = Kind.MANGA)
        val all = listOf(apk, adult, manga, apk.copy(pkg = "known", trusted = true),
            apk.copy(pkg = "unsigned", signature = null), apk.copy(pkg = "broken", error = "unsupported"))
        assertEquals(listOf(apk), TachiyomiExtensions.pendingTrust(all, Kind.ANIME, false))
        assertEquals(listOf(apk, adult), TachiyomiExtensions.pendingTrust(all, Kind.ANIME, true))
        assertEquals(listOf(manga), TachiyomiExtensions.pendingTrust(all, Kind.MANGA, false))
    }

    @Test fun seriesOpenImmediatelyWithoutChangingMovieOrLivePlayback() {
        val item = OnlineItem("Series", "url", "api", null, type = "Anime")
        assertTrue(OpenFlow.episodicCard(item))
        assertTrue(OpenFlow.episodicCard(item.copy(type = "TV series")))
        assertTrue(OpenFlow.episodicCard(item.copy(type = null, episodes = 12)))
        for (type in listOf("Anime movie", "Movie", "Live", null)) {
            assertFalse(OpenFlow.episodicCard(item.copy(type = type)))
        }
    }

    @Test fun indexedHistoryMatchesPerEpisodeChecksAcrossSeasonsAndVersions() {
        fun entry(season: Int?, number: Int?, position: Long) = OnlineHistory.Entry(
            "api", "url", "Series", null, emptyMap(), null, "Sub", "ep", null,
            position, 100L, 1L, season = season, number = number,
        )
        val history = listOf(entry(1, 5, 92), entry(1, 5, 3), entry(2, 7, 91),
            entry(null, 3, 100), entry(3, null, 100))
        for (list in listOf(history, history.reversed(), emptyList())) {
            val index = DetailProgress.WatchedIndex(list)
            for (season in listOf(null, 1, 2, 3)) for (number in (1..10).toList() + null) {
                val ep = OnlineEpisode("data", null, season, number, null, null, null)
                assertEquals(list.any { DetailProgress.watchedBy(ep, it) }, index.contains(ep))
            }
        }
    }
}
