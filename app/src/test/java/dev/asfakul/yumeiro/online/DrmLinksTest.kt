/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
// The test plays the part of an extension, which may use CloudStream's prerelease DRM constants.
@file:OptIn(com.lagradost.cloudstream3.Prerelease::class, kotlin.uuid.ExperimentalUuidApi::class)

package dev.asfakul.yumeiro.online

import com.lagradost.cloudstream3.utils.CLEARKEY_DRM_UUID
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.PLAYREADY_DRM_UUID
import com.lagradost.cloudstream3.utils.WIDEVINE_DRM_UUID
import com.lagradost.cloudstream3.utils.newDrmExtractorLink
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.stream.DrmScheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Q1 (r52): "39 protected sources were skipped" counted torrents, app links, extension errors and timeouts as
 * "protected", and every DRM link was dropped although Android plays ClearKey and Widevine with the license server
 * the link names. These pin the mapping and the wording.
 */
@RunWith(RobolectricTestRunner::class)
class DrmLinksTest {
    private val kidHex = "a7e61c373e219033c21091fa607bf3b8"
    private val keyHex = "76a6c65c5ea762046bd749a2e632ccbb"

    @Test fun keysAreAcceptedAsHexOrBase64Url() {
        assertEquals(kidHex, DrmLinks.toHex("p-YcNz4hkDPCEJH6YHvzuA"))
        assertEquals(kidHex, DrmLinks.toHex("p+YcNz4hkDPCEJH6YHvzuA=="))
        assertEquals(kidHex, DrmLinks.toHex(kidHex.uppercase()))
        assertNull(DrmLinks.toHex("abc"))
        assertNull(DrmLinks.toHex(""))
        assertNull(DrmLinks.toHex(null))
    }

    @Test fun clearKeyWithKeysPlays() = runBlocking {
        val l = newDrmExtractorLink("S", "CK", "https://h/m.mpd", ExtractorLinkType.DASH, CLEARKEY_DRM_UUID) {
            kid = "p-YcNz4hkDPCEJH6YHvzuA"; key = "dqbGXF6nYgRr10mi5jLMuw"
        }
        val ev = OnlineRepository.mapLink(l) as LinkEvent.Link
        assertEquals(DrmScheme.CLEARKEY, ev.link.drm?.scheme)
        assertEquals("$kidHex:$keyHex", ev.link.drm?.clearKeys)
        assertTrue(ev.link.isDash)
    }

    @Test fun widevineWithALicenseServerPlays() = runBlocking {
        val l = newDrmExtractorLink("S", "WV", "https://h/m.mpd", ExtractorLinkType.DASH, WIDEVINE_DRM_UUID) {
            licenseUrl = "https://h/license"
        }
        val ev = OnlineRepository.mapLink(l) as LinkEvent.Link
        assertEquals(DrmScheme.WIDEVINE, ev.link.drm?.scheme)
        assertEquals("https://h/license", ev.link.drm?.licenseUrl)
    }

    @Test fun whatCannotPlayIsSkippedWithItsRealReason() = runBlocking {
        val wv = OnlineRepository.mapLink(newDrmExtractorLink("S", "WV", "https://h/m.mpd", ExtractorLinkType.DASH, WIDEVINE_DRM_UUID)) as LinkEvent.Skipped
        assertEquals(SkipKind.DRM, wv.kind)
        assertTrue(wv.reason, wv.reason.contains("Widevine without a license server"))
        val pr = OnlineRepository.mapLink(newDrmExtractorLink("S", "PR", "https://h/m.mpd", ExtractorLinkType.DASH, PLAYREADY_DRM_UUID) { licenseUrl = "https://h/l" }) as LinkEvent.Skipped
        assertEquals(SkipKind.DRM, pr.kind)
        val mag = OnlineRepository.mapLink(newExtractorLink("S", "T", "magnet:?xt=urn:btih:00", ExtractorLinkType.MAGNET)) as LinkEvent.Skipped
        assertEquals(SkipKind.TORRENT, mag.kind)
        val app = OnlineRepository.mapLink(newExtractorLink("S", "A", "intent://x#Intent;end", ExtractorLinkType.VIDEO)) as LinkEvent.Skipped
        assertEquals(SkipKind.UNSUPPORTED, app.kind)
        assertTrue(app.reason, app.reason.contains("intent"))
    }

    @Test fun plainLinksAreUntouched() = runBlocking {
        val ev = OnlineRepository.mapLink(newExtractorLink("S", "MP4", "https://h/v.mp4", ExtractorLinkType.VIDEO)) as LinkEvent.Link
        assertNull(ev.link.drm)
    }

    @Test fun summaryNamesEachCategoryAndNeverSaysProtectedForTorrents() {
        val s = SkipReport.summary(mapOf(SkipKind.TORRENT to 30, SkipKind.FAILED to 6, SkipKind.DRM to 3))!!
        assertEquals("39 sources skipped: 30 torrent, 6 failed in their extension, 3 with DRM Android can't open.", s)
        assertFalse(s.contains("protected"))
        assertEquals("1 source skipped: 1 too slow to answer.", SkipReport.summary(mapOf(SkipKind.TIMEOUT to 1)))
        assertNull(SkipReport.summary(emptyMap()))
    }

    /** r53 item 7: several ClearKey pairs packed into one link the way CloudStream's JSON template allows. */
    @Test fun packedClearKeyPairsAreAllKept() {
        val kid2 = "00112233445566778899aabbccddeeff"; val key2 = "ffeeddccbbaa99887766554433221100"
        val drm = DrmLinks.of(
            uuid = "e2719d58-a985-b3c9-781a-b030af78d30e",
            keys = DrmLinks.Keys(
                kid = "p-YcNz4hkDPCEJH6YHvzuA",
                key = "ABEiM0RVZneImaq7zN3u_w\",\"kid\":\"ABEiM0RVZneImaq7zN3u_w\"},{\"kty\":\"oct\",\"k\":\"dqbGXF6nYgRr10mi5jLMuw",
                kty = "oct",
            ),
            licenseUrl = null, params = emptyMap(),
        )
        assertEquals(DrmScheme.CLEARKEY, drm?.scheme)
        assertEquals("$kid2:$kid2,$kidHex:$keyHex", drm?.clearKeys)
        // Garbage that isn't a key set stays skipped.
        assertNull(DrmLinks.of("e2719d58-a985-b3c9-781a-b030af78d30e", "x\"}]}", "y", null, emptyMap()))
        assertNull(DrmLinks.packedPairs("oct", "short", "short"))
    }
}
