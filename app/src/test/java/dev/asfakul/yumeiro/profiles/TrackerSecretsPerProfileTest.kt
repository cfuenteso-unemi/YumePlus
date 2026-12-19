/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import dev.asfakul.yumeiro.online.OnlineSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r63 item 7 (owner: "each profile has its own tracker state, no shared data between profiles, ever"). Old code kept
 * every tracker sign-in under one name for all profiles, and the tracker send queue and MAL links in one file.
 */
class TrackerSecretsPerProfileTest {
    @Test fun mainProfileKeepsThePlainNames() {
        assertEquals("secret:anilist_token", OnlineSettings.secretNameFor("anilist_token", Profiles.DEFAULT))
        assertEquals("secret:trakt_refresh", OnlineSettings.secretNameFor("trakt_refresh", null))
    }

    @Test fun otherProfilesHaveTheirOwnSignIns() {
        listOf("anilist_token", "anilist_user", "mal_token", "mal_refresh", "mal_expires", "mal_verifier", "mal_avatar",
            "trakt_token", "trakt_user", "simkl_token", "kitsu_uid", "lastfm_session", "lastfm_user", "subdl_user",
            "refract_key", "refract_user").forEach { k ->
            assertEquals(k, "secret:$k@p7", OnlineSettings.secretNameFor(k, "7"))
        }
    }

    @Test fun appKeysStayDeviceWide() {
        listOf("trakt_client", "trakt_secret", "mal_client", "simkl_client", "anilist_client", "kitsu_client_secret",
            "lastfm_key", "lastfm_secret").forEach { k ->
            assertEquals(k, "secret:$k", OnlineSettings.secretNameFor(k, "7"))
        }
    }

    @Test fun trackQueueAndMalLinksAreProfileFilesAndWipedWithTheProfile() {
        val src = File("src/main/java/dev/asfakul/yumeiro/tracking")
        assertTrue(File(src, "v2/TrackV2.kt").readText().contains("Profiles.file(app, \"tracking_v2.json\")"))
        assertTrue(File(src, "mal/MalTrack.kt").readText().contains("Profiles.file(app, \"mal_links.json\")"))
        assertTrue("tracking_v2.json" in ProfileData.OWN_FILES && "mal_links.json" in ProfileData.OWN_FILES)
        assertTrue(File("src/main/java/dev/asfakul/yumeiro/profiles/ProfileData.kt").readText().contains("forgetProfileSecrets(app, id)"))
    }
}
