/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.sources.lookup.StreamLookup
import dev.asfakul.yumeiro.tracking.Refract
import dev.asfakul.yumeiro.tracking.RefractApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r53 item 10: the Refract tracker (https://getrefract.app/developers), its pure parts. */
class R53Item10Test {
    @Test fun onlyPersonalKeysAreAccepted() {
        assertTrue(Refract.looksLikeKey("rfk_abcdefghijklmnop"))
        assertTrue(Refract.looksLikeKey("  rfk_abcdefghijklmnop \n"))
        assertFalse(Refract.looksLikeKey("abcdefghijklmnop"))
        assertFalse(Refract.looksLikeKey("rfk_short"))
        assertFalse(Refract.looksLikeKey("rfk_abc def ghijklmnop"))
    }

    @Test fun memberNameIsTheDisplayNameElseTheUsername() {
        assertEquals("Mika", RefractApi.memberName("""{"username":"mika_k","display_name":"Mika"}"""))
        assertEquals("mika_k", RefractApi.memberName("""{"username":"mika_k","display_name":null}"""))
        assertNull(RefractApi.memberName("not json"))
    }

    @Test fun searchPathsFollowTheApi() {
        assertEquals("/v1/search/tmdb/603?type=movie", RefractApi.searchPath("tmdb", "603", null, null))
        assertEquals("/v1/search/tmdb/1399?type=episode&number=4&season=2", RefractApi.searchPath("tmdb", "1399", 2, 4))
        // No season known (anime numbering): the absolute number.
        assertEquals("/v1/search/imdb/tt0388629?type=episode&number=1100&numbering=absolute", RefractApi.searchPath("imdb", "tt0388629", null, 1100))
    }

    @Test fun searchAnswersGiveTheRefractPlace() {
        val movie = """{"data":[{"type":"movie","ids":{"refract":"mv_9","tmdb":603},"title":"The Matrix"}]}"""
        assertEquals("mv_9", RefractApi.parseSearch(movie)?.id)
        val episode = """{"data":[{"type":"episode","show":{"type":"show","ids":{"refract":"sh_4"}},"episode":{"season":2,"number":4}}]}"""
        val t = RefractApi.parseSearch(episode)!!
        assertEquals("sh_4", t.id); assertEquals(2, t.season); assertEquals(4, t.number)
        assertNull(RefractApi.parseSearch("""{"data":[]}"""))
        assertNull(RefractApi.parseSearch("""{"data":[{"type":"episode","show":{"ids":{}},"episode":{"season":1,"number":1}}]}"""))
    }

    @Test fun imdbFallbackNeedsTheSameTitleAndYear() {
        val hits = listOf(
            StreamLookup.Hit("movie", "tt0133093", "The Matrix", 1999, null),
            StreamLookup.Hit("movie", "tt0234215", "The Matrix Reloaded", 2003, null),
        )
        assertEquals("tt0133093", RefractApi.pickImdb(hits, "The Matrix", 1999))
        assertEquals("tt0133093", RefractApi.pickImdb(hits, "The Matrix", 2000))
        assertNull(RefractApi.pickImdb(hits, "The Matrix", 2010))
        assertNull(RefractApi.pickImdb(hits, "Totally Different Film", null))
    }
}
