/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.anticipation.Anticipator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r62 item 3: a signed link's end time is read from the link, and links kept for later that ran out are not played. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SignedUrlTest {
    private val now = 1_800_000_000_000L // 2027-01-15

    @Test fun a_epochParameters() {
        assertEquals(1_800_000_600_000L, SignedUrl.expiresAt("https://cdn.example/v.m3u8?token=x&expires=1800000600"))
        assertEquals(1_800_000_600_000L, SignedUrl.expiresAt("https://r1.example/videoplayback?expire=1800000600&ei=a"))
        assertEquals(1_800_000_600_000L, SignedUrl.expiresAt("https://cdn.example/v.mp4?e=1800000600&s=abc"))
        assertEquals(1_800_000_600_000L, SignedUrl.expiresAt("https://d1.cloudfront.net/v.m3u8?Expires=1800000600&Signature=x&Key-Pair-Id=K"))
        assertEquals("milliseconds too", 1_800_000_600_000L, SignedUrl.expiresAt("https://cdn.example/v.m3u8?exp=1800000600000"))
    }

    @Test fun b_akamaiTokenAndS3Presigned() {
        assertEquals(1_800_000_600_000L, SignedUrl.expiresAt("https://a.akamaihd.net/m.m3u8?hdnts=st%3D1800000000~exp%3D1800000600~acl%3D%2F*~hmac%3Dab"))
        // 2027-01-15T08:00:00Z + 3600 s
        val s3 = "https://b.s3.amazonaws.com/v.mp4?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20270115T080000Z&X-Amz-Expires=3600&X-Amz-Signature=f"
        assertEquals(java.time.Instant.parse("2027-01-15T09:00:00Z").toEpochMilli(), SignedUrl.expiresAt(s3))
    }

    @Test fun c_notTimesAreIgnored() {
        assertNull(SignedUrl.expiresAt("https://cdn.example/v.m3u8"))
        assertNull("a small number under a time's name is no time", SignedUrl.expiresAt("https://cdn.example/v.m3u8?e=1&exp=42"))
        assertNull(SignedUrl.expiresAt("https://cdn.example/v.m3u8?expires=never"))
        assertFalse("unknown links never count as expired", SignedUrl.expired("https://cdn.example/v.m3u8", now))
    }

    @Test fun d_expiredWithAMargin() {
        assertTrue(SignedUrl.expired("https://cdn.example/v.m3u8?expires=1799999999", now))
        assertTrue("ends within the margin", SignedUrl.expired("https://cdn.example/v.m3u8?expires=1800000030", now))
        assertFalse(SignedUrl.expired("https://cdn.example/v.m3u8?expires=1800003600", now))
    }

    private fun link(url: String) = OnlineLink("S", "Src", url, null, 720, true, false, emptyMap())

    @Test fun e_preparedLinksThatRanOutAreDropped() {
        val fresh = link("https://cdn.example/a.m3u8?expires=1800003600")
        val old = link("https://cdn.example/b.m3u8?expires=1799990000")
        val plain = link("https://cdn.example/c.m3u8")
        val p = Anticipator.Prepared("k", listOf(old, fresh, plain), emptyList(), emptyList(), true, now - 3_600_000)
        assertEquals(listOf(fresh, plain), Anticipator.unexpired(p, now)!!.links)
        val allOld = p.copy(links = listOf(old))
        assertNull("nothing left: the episode asks its source again", Anticipator.unexpired(allOld, now))
        assertNull(Anticipator.unexpired(null, now))
    }
}
