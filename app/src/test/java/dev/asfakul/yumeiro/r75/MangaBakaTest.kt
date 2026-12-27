/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r75

import dev.asfakul.yumeiro.tracking.MangaBaka
import dev.asfakul.yumeiro.tracking.MangaBakaParse
import dev.asfakul.yumeiro.tracking.MangaBakaRules
import dev.asfakul.yumeiro.tracking.MangaBakaRules.Entry
import dev.asfakul.yumeiro.tracking.TitleTrack
import dev.asfakul.yumeiro.tracking.TrackerLists.Service
import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r75 Q1 (owner message 14): MangaBaka's sync rules, checked on the pure parts. */
class MangaBakaTest {
    private fun e(state: String?, ch: Double? = null, vol: Double? = null) = Entry(state, ch, vol, null, null, null)

    @Test fun onlyMangaAndNovelsGetMangaBaka() {
        assertTrue(Service.MANGABAKA in TitleTrack.services(manga = true))
        assertFalse(Service.MANGABAKA in TitleTrack.services(manga = false))
    }

    @Test fun writeStatesNeverIncludeOnHoldOrPlanned() {
        assertEquals(setOf("considering", "plan_to_read", "reading", "completed", "paused", "dropped", "rereading"), MangaBakaRules.WRITE_STATES)
        Status.entries.forEach { assertTrue(MangaBakaRules.stateFor(it) in MangaBakaRules.WRITE_STATES) }
        assertEquals("plan_to_read", MangaBakaRules.stateFor(Status.PLANNING))
    }

    @Test fun existingStateIsKeptWhenItMeansTheSame() {
        assertEquals("considering", MangaBakaRules.stateFor(Status.PLANNING, "considering"))
        assertEquals("rereading", MangaBakaRules.stateFor(Status.CURRENT, "rereading"))
        assertEquals("reading", MangaBakaRules.stateFor(Status.CURRENT, "plan_to_read"))
    }

    @Test fun unknownStatesAreRefused() {
        assertNull(MangaBakaRules.statusOf("on_hold"))
        assertNull(MangaBakaRules.statusOf("planned"))
        assertNull(MangaBakaRules.statusOf(null))
        assertEquals(Status.REPEATING, MangaBakaRules.statusOf("rereading"))
    }

    @Test fun readingMovesOnlyForward() {
        assertEquals(12, MangaBakaRules.autoPatch(e("reading", 11.0), 12)!!.getInt("progress_chapter"))
        assertNull(MangaBakaRules.autoPatch(e("reading", 12.0), 12))
        assertNull(MangaBakaRules.autoPatch(e("reading", 20.0), 12))
        assertEquals(5, MangaBakaRules.autoPatch(e("rereading", 4.0), 5)!!.getInt("progress_chapter"))
    }

    @Test fun plannedOrConsideredBecomesReading() {
        val p = MangaBakaRules.autoPatch(e("plan_to_read"), 1)!!
        assertEquals("reading", p.getString("state")); assertEquals(1, p.getInt("progress_chapter"))
        assertEquals("reading", MangaBakaRules.autoPatch(e("considering", 3.0), 1)!!.getString("state"))
        assertEquals(3, MangaBakaRules.autoPatch(e("considering", 3.0), 1)!!.getInt("progress_chapter"))
    }

    @Test fun finishedPausedDroppedUnknownVolumeOnlyAndMissingAreLeftAlone() {
        listOf("completed", "paused", "dropped", "on_hold", null).forEach { assertNull(it, MangaBakaRules.autoPatch(e(it, 1.0), 9)) }
        assertNull(MangaBakaRules.autoPatch(e("reading", null, 3.0), 9))
        assertNull(MangaBakaRules.autoPatch(null, 9)) // never creates an entry
        assertNull(MangaBakaRules.autoPatch(e("reading", 1.0), 0))
    }

    @Test fun scoresFollowTheAccountSteps() {
        assertEquals(0, MangaBakaRules.snapScore(0, 10))
        assertEquals(70, MangaBakaRules.snapScore(73, 10))
        assertEquals(75, MangaBakaRules.snapScore(73, 25))
        assertEquals(73, MangaBakaRules.snapScore(73, 1))
        assertEquals(20, MangaBakaRules.snapScore(3, 20)) // a set score never rounds to "none"
        assertEquals(100, MangaBakaRules.snapScore(140, 5))
        assertEquals(1, MangaBaka.stepsOf(7)) // unknown step = 1
        assertEquals(25, MangaBaka.stepsOf(25))
    }

    @Test fun datesAreIsoOrBlank() {
        assertEquals("2026-12-25", MangaBakaRules.dateOrBlank(" 2026-12-25 "))
        assertEquals("", MangaBakaRules.dateOrBlank(""))
        assertNull(MangaBakaRules.dateOrBlank("2026-13-01"))
        assertNull(MangaBakaRules.dateOrBlank("25/12/2026"))
    }

    @Test fun idQueryAndNovelFilter() {
        assertEquals(123L, MangaBakaRules.idQuery("id:123"))
        assertEquals(9L, MangaBakaRules.idQuery("MB: 9"))
        assertEquals(84926L, MangaBakaRules.idQuery("https://mangabaka.org/novel/84926/Re-Zero"))
        assertNull(MangaBakaRules.idQuery("Solo Leveling"))
        assertEquals(listOf("novel"), MangaBakaRules.typesFor(novel = true))
        assertFalse("novel" in MangaBakaRules.typesFor(novel = false))
    }

    @Test fun mergedSeriesPointsToTheSurvivor() {
        val o = JSONObject("""{"id":10,"merged_with":77,"title":"Old","type":"manga","published":{"start_date":"2018-03-01"},"total_chapters":"12"}""")
        val l = MangaBakaParse.series(o)!!
        assertEquals("77", l.id); assertEquals(2018, l.year); assertEquals(12, l.total)
    }

    @Test fun titlePrefersPrimaryEnglish() {
        val o = JSONObject("""{"id":1,"titles":[{"title":"Ore dake","language":"ja-ro","is_primary":true},{"title":"Solo Leveling","language":"en","is_primary":true}]}""")
        assertEquals("Solo Leveling", MangaBakaParse.series(o)!!.title)
    }

    @Test fun libraryRowsSkipUnknownStatesAndPage() {
        val body = """{"data":[
            {"entry":{"state":"reading","progress_chapter":7,"rating":80},"series":{"id":5,"title":"A","type":"manga"}},
            {"entry":{"state":"on_hold","progress_chapter":2},"series":{"id":6,"title":"B","type":"manga"}},
            {"entry":{"state":"rereading","progress_chapter":1},"series":{"id":7,"merged_with":70,"title":"C","type":"novel"}}
        ],"pagination":{"next":"/v2/my/library?page=2"}}"""
        val (rows, more) = MangaBakaParse.library(body)
        assertTrue(more)
        assertEquals(listOf("5", "70"), rows.map { it.id })
        assertEquals(Status.CURRENT, rows[0].status); assertEquals(7, rows[0].progress); assertEquals(8.0, rows[0].score!!, 0.0)
        assertEquals(Status.REPEATING, rows[1].status)
        assertFalse(MangaBakaParse.library("""{"data":[],"pagination":{"next":null}}""").second)
    }

    @Test fun aniListBridgeAndSearchDedupe() {
        assertEquals("42", MangaBakaParse.bridge("""{"data":{"series":[{"id":42,"title":"X"}]}}"""))
        assertNull(MangaBakaParse.bridge("""{"data":{"series":[]}}"""))
        val hits = MangaBakaParse.search("""{"data":[{"id":1,"title":"A"},{"id":2,"merged_with":1,"title":"A old"}]}""")
        assertEquals(listOf("1"), hits.map { it.id })
    }

    @Test fun personalTokensAndPkce() {
        assertTrue(MangaBaka.looksLikePat("mb-" + "a".repeat(20)))
        assertFalse(MangaBaka.looksLikePat("Bearer " + "a".repeat(20)))
        assertFalse(MangaBaka.looksLikePat("mb-short"))
        val v = MangaBaka.newVerifier()
        assertEquals(64, v.length); assertTrue(v.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertEquals("rRbZqEa-4_0IgEQy_WioHK66Q75V4b8NgqIX1vslyJc", MangaBaka.challenge("yumeiro-pkce-test-verifier-0123456789abcdefghijklmnop"))
    }

    @Test fun retryAfterIsBounded() {
        assertEquals(12L, MangaBaka.retryAfter("12"))
        assertEquals(30L, MangaBaka.retryAfter("Wed, 21 Oct 2026 07:28:00 GMT"))
        assertEquals(600L, MangaBaka.retryAfter("99999"))
    }

    @Test fun profileReadsNameAndSteps() {
        val p = MangaBaka.parseProfile("""{"data":{"preferred_username":"maomao","picture":"https://x/a.png","rating_steps":20}}""")!!
        assertEquals("maomao", p.name); assertEquals(20, p.steps)
    }
}
