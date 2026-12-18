package dev.asfakul.yumeiro.fork

import dev.asfakul.yumeiro.online.OnlineEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnimeMigrationTest {
    private fun episode(data: String, season: Int?, number: Int?) =
        OnlineEpisode(data, null, season, number, null, null, null)

    @Test fun mapsNumberWithinSeasonEvenAfterUrlChanges() {
        val previous = episode("old", 2, 4)
        val target = episode("new", 2, 4)
        assertEquals(target, AnimeMigration.matchEpisode(previous, listOf(episode("other", 1, 4), target)))
    }

    @Test fun doesNotGuessBetweenSeasonsOrRemakes() {
        assertNull(AnimeMigration.matchEpisode(
            episode("old", null, 4),
            listOf(episode("season-one", 1, 4), episode("season-two", 2, 4)),
        ))
        assertNull(AnimeMigration.matchEpisode(episode("old", 2, 4), listOf(episode("wrong", 1, 4))))
        assertNull(AnimeMigration.matchEpisode(episode("special", 1, null), listOf(episode("new", 1, null))))
    }

    @Test fun acceptsUnnumberedSeasonOnlyWhenTheEpisodeIsUnique() {
        val target = episode("new", null, 4)
        assertEquals(target, AnimeMigration.matchEpisode(episode("old", 1, 4), listOf(target)))
    }
}
