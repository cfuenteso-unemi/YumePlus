package dev.asfakul.yumeiro.online.upcoming

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Item 70 (`!!` audit): Upcoming calls TVmaze / the hub / Wikidata with `source!!`. Every plan that names one of
 * them must come with a source key, for every switch the screen can be in (feature flag on or off, Web chosen or
 * not, any country), or the list crashes the app on its IO thread.
 */
class R73UpcomingSourceTest {
    @Test fun everyPlanThatNeedsACountryKeyGetsOne() {
        val bad = ArrayList<String>()
        val countries = listOf(null, "US", "JP", "BD", TvmazeSchedule.STREAMING, "x")
        for (kind in Upcoming.Kind.values()) for (byCountry in listOf(true, false)) for (web in listOf(true, false))
            for (placeOn in listOf(true, false)) for (hubOn in listOf(true, false)) for (country in countries)
                for (origin in listOf(null, "KR")) {
                    val source = UpcomingHub.sourceFor(byCountry, web, placeOn, origin, country)
                    val plan = UpcomingHub.planFor(kind, web, source, hubOn)
                    if (plan.any { it != UpcomingHub.From.SIMKL } && source == null)
                        bad += "kind=$kind byCountry=$byCountry web=$web placeOn=$placeOn hub=$hubOn country=$country -> $plan, no key"
                }
        assertTrue("plans without the key they need:\n" + bad.distinct().take(8).joinToString("\n"), bad.isEmpty())
    }
}
