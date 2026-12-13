/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.online.download

import dev.asfakul.yumeiro.online.OnlineEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoEpisodeDownloadTest {
    @Test
    fun usesLastAudioVersionAndQueuesOnlyNewestEpisodesInWatchOrder() {
        val selected = AutoEpisodeDownload.select(
            versions = listOf("Sub", "Dub"),
            episodesByVersion = mapOf("Sub" to (1..4).map(::episode), "Dub" to (1..4).reversed().map(::episode)),
            preferredVersion = "Dub",
            newCount = 2,
            maxEpisodes = 10,
        )

        assertEquals("Dub", selected?.version)
        assertEquals(listOf("3", "4"), selected?.episodes?.map { it.second.data })
        assertEquals(listOf(0, 1), selected?.episodes?.map { it.first })
    }

    @Test
    fun doesNotGuessWhenPreferredVersionHasAnIncompleteEpisodeList() {
        val selected = AutoEpisodeDownload.select(
            versions = listOf("Sub", "Dub"),
            episodesByVersion = mapOf("Sub" to (1..5).map(::episode), "Dub" to (1..3).map(::episode)),
            preferredVersion = "Dub",
            newCount = 1,
            maxEpisodes = 10,
        )

        assertNull(selected)
    }

    @Test
    fun refusesUnnumberedEpisodesAndCapsTheBatch() {
        val unnumbered = OnlineEpisode("unknown", "Episode", null, null, null, null, null)
        assertNull(
            AutoEpisodeDownload.select(
                listOf("Sub"), mapOf("Sub" to listOf(unnumbered)), "Sub", newCount = 1, maxEpisodes = 10,
            ),
        )

        val selected = AutoEpisodeDownload.select(
            listOf("Sub"), mapOf("Sub" to (1..12).map(::episode)), "Sub", newCount = 12, maxEpisodes = 10,
        )
        assertEquals((3..12).map { it.toString() }, selected?.episodes?.map { it.second.data })
    }

    private fun episode(number: Int) =
        OnlineEpisode(number.toString(), "Episode $number", 1, number, null, null, null)
}
