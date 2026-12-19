/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r61

import dev.asfakul.yumeiro.tracking.RefractParse
import dev.asfakul.yumeiro.tracking.TitleTrack
import dev.asfakul.yumeiro.tracking.TrackerLists.Service
import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r61 (owner message 16): Refract's Library, Watchlist and Lists read into the app (OpenAPI shapes of getrefract.app/v1). */
class R61RefractTest {
    @Test fun everyLibraryStatusMapsBothWays() {
        assertEquals(Status.CURRENT, RefractParse.status("in_progress"))
        assertEquals(Status.CURRENT, RefractParse.status("up_to_date"))
        assertEquals(Status.PLANNING, RefractParse.status("planned"))
        assertEquals(Status.COMPLETED, RefractParse.status("completed"))
        assertEquals(Status.PAUSED, RefractParse.status("on_hold"))
        assertEquals(Status.DROPPED, RefractParse.status("dropped"))
        assertNull(RefractParse.status("weird"))
        Status.entries.forEach { assertTrue(it.name, RefractParse.status(RefractParse.refractStatus(it)) != null) }
        assertEquals("on_hold", RefractParse.refractStatus(Status.PAUSED))
    }

    @Test fun libraryItemsBecomeEntries() {
        val a = JSONArray("""[
          {"type":"show","is_anime":false,"ids":{"refract":"sh_1","tmdb":95396,"imdb":"tt11280740"},"title":"Severance","year":2022,
           "status":"in_progress","progress":{"watched_episodes":7},"revisit":null},
          {"type":"movie","ids":{"refract":"mv_2","imdb":null},"title":"","original_title":"Paprika","year":2006,"status":"completed","progress":null},
          {"type":"show","ids":{"refract":"sh_3"},"title":"Again","status":"in_progress","revisit":{"started_at":"2026-01-01"}},
          {"type":"show","ids":{},"title":"No id"}
        ]""")
        val e = RefractParse.parseItems(a)
        assertEquals(3, e.size)
        assertEquals(Service.REFRACT, e[0].service)
        assertEquals("sh_1", e[0].id); assertEquals(Status.CURRENT, e[0].status); assertEquals(7, e[0].progress); assertEquals(2022, e[0].year)
        assertEquals("https://images.metahub.space/poster/medium/tt11280740/img", e[0].poster)
        assertEquals("Paprika", e[1].title); assertNull(e[1].poster); assertEquals(Status.COMPLETED, e[1].status)
        assertEquals(Status.REPEATING, e[2].status)
    }

    @Test fun watchlistAndListItemsWithoutAStatusArePlanning() {
        val e = RefractParse.parseItems(JSONArray("""[{"type":"movie","ids":{"refract":"mv_9"},"title":"Dune","year":2021,"position":1,"note":"x"}]"""))
        assertEquals(Status.PLANNING, e.single().status)
    }

    @Test fun listsKeepNameCountAndSmart() {
        val l = RefractParse.parseLists(JSONArray("""[{"id":"l1","name":"Cozy","item_count":4,"is_smart":false},{"id":"l2","name":"","is_smart":true},{"name":"no id"}]"""))
        assertEquals(listOf("l1", "l2"), l.map { it.id })
        assertEquals("Cozy", l[0].name); assertEquals(4, l[0].count); assertTrue(l[1].smart)
    }

    @Test fun refractIsAVideoTrackerWithHistory() {
        assertTrue(Service.REFRACT in TitleTrack.services(false))
        assertTrue(Service.REFRACT !in TitleTrack.services(true))
        assertTrue(TitleTrack.forwardOnly(Service.REFRACT))
        assertEquals(5, TitleTrack.statuses(Service.REFRACT).size)
    }
}
