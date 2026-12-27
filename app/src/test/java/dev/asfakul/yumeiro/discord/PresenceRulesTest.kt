/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.discord

import dev.asfakul.yumeiro.discord.PresenceRules.Kind
import dev.asfakul.yumeiro.discord.PresenceRules.Now
import dev.asfakul.yumeiro.discord.PresenceRules.Options
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r76 DRP: the owner's status lines, toggles and privacy rules, exactly. */
@RunWith(RobolectricTestRunner::class)
class PresenceRulesTest {
    @Test fun watchingSplitsTheEpisode() {
        val a = PresenceRules.activity(Now(Kind.WATCHING, "Solo Leveling · S1 · E3", startMs = 1_000, endMs = 1_441_000), Options())!!
        assertEquals("Watching — Solo Leveling", a.getString("details"))
        assertEquals("S1 · E3", a.getString("state"))
        assertEquals(3, a.getInt("type"))
        assertEquals("Yumeiro", a.getString("name"))
        assertEquals(1_000L, a.getJSONObject("timestamps").getLong("start"))
        assertEquals(1_441_000L, a.getJSONObject("timestamps").getLong("end"))
    }

    @Test fun readingAndListeningLines() {
        val r = PresenceRules.activity(Now(Kind.READING, "One Piece", line = "Chapter 1100"), Options())!!
        assertEquals("Reading — One Piece", r.getString("details"))
        assertEquals("Chapter 1100", r.getString("state"))
        assertEquals(0, r.getInt("type"))
        val l = PresenceRules.activity(Now(Kind.LISTENING, "Idol", line = "YOASOBI"), Options())!!
        assertEquals("Listening to — Idol · YOASOBI", l.getString("details"))
        assertEquals(2, l.getInt("type"))
        assertFalse(l.has("state"))
    }

    @Test fun pausedOrSwitchedOffShowsNothing() {
        assertNull(PresenceRules.activity(Now(Kind.WATCHING, "X Y", playing = false), Options()))
        assertNull(PresenceRules.activity(Now(Kind.WATCHING, "X Y"), Options(watching = false)))
        assertNull(PresenceRules.activity(Now(Kind.READING, "X Y"), Options(reading = false)))
        assertNull(PresenceRules.activity(Now(Kind.LISTENING, "X Y"), Options(listening = false)))
        assertNull(PresenceRules.activity(null, Options()))
        assertNull(PresenceRules.activity(Now(Kind.WATCHING, "  "), Options()))
    }

    @Test fun progressAndNumbersToggles() {
        val a = PresenceRules.activity(Now(Kind.WATCHING, "Show · E1", startMs = 5), Options(progress = false, numbers = false))!!
        assertFalse(a.has("timestamps"))
        assertFalse(a.has("state"))
        val live = PresenceRules.activity(Now(Kind.WATCHING, "Live TV", startMs = 5, endMs = null), Options())!!
        assertFalse(live.getJSONObject("timestamps").has("end"))
    }

    @Test fun longTextIsCutToDiscordsLimit() {
        val a = PresenceRules.activity(Now(Kind.WATCHING, "x".repeat(300)), Options())!!
        assertEquals(128, a.getString("details").length)
    }

    @Test fun ownStatusIsKeptNeverForcedOnline() {
        val ready = JSONObject("""{"sessions":[{"status":"invisible"}]}""")
        assertEquals("invisible", PresenceRules.ownStatus(ready))
        assertEquals("online", PresenceRules.ownStatus(null))
        val d = PresenceRules.presence(null, "dnd")
        assertEquals("dnd", d.getString("status"))
        assertEquals(0, d.getJSONArray("activities").length())
        assertEquals("online", PresenceRules.presence(null, "weird").getString("status"))
    }

    @Test fun tokenReadOnlyOnDiscordHttpsAppPages() {
        assertTrue(TokenRules.mayRead("https", "discord.com", "/channels/@me"))
        assertTrue(TokenRules.mayRead("https", "discordapp.com", "/app"))
        assertFalse(TokenRules.mayRead("http", "discord.com", "/app"))
        assertFalse(TokenRules.mayRead("https", "evil-discord.com", "/app"))
        assertFalse(TokenRules.mayRead("https", "discord.com.evil.io", "/app"))
        assertFalse(TokenRules.mayRead("https", "discord.com", "/login"))
    }

    @Test fun tokenShapeAndJsDecoding() {
        val t = listOf("x".repeat(26), "y".repeat(6), "z".repeat(38)).joinToString(".") // made-up shape only, built at run time
        assertTrue(TokenRules.looksValid(t))
        assertEquals(t, TokenRules.fromJs("\"\\\"$t\\\"\""))
        assertEquals(t, TokenRules.fromJs("\"$t\""))
        assertNull(TokenRules.fromJs("null"))
        assertNull(TokenRules.fromJs("\"not a token\""))
        assertFalse(TokenRules.looksValid("a.b.c"))
    }

    @Test fun browsingSharesTheSiteNameOnly() {
        assertEquals("reddit.com", PresenceRules.siteName("https://m.reddit.com/r/anime/comments/abc?utm=1"))
        assertEquals("example.org", PresenceRules.siteName("https://user:pw@www.example.org:8443/secret/path#frag"))
        assertNull(PresenceRules.siteName("about:blank"))
        assertNull(PresenceRules.siteName("file:///sdcard/x.html"))
        val a = PresenceRules.activity(Now(Kind.BROWSING, "reddit.com"), Options())!!
        assertEquals("Browsing — reddit.com", a.getString("details"))
        assertFalse(a.has("state"))
        assertNull(PresenceRules.activity(Now(Kind.BROWSING, "reddit.com"), Options(browsing = false)))
    }

    @Test fun discordSessionNeverGoesIntoABackup() {
        assertFalse(dev.asfakul.yumeiro.backup.SecretsBackup.nameOk("secret:discord_token"))
        assertFalse(dev.asfakul.yumeiro.backup.SecretsBackup.nameOk("secret:discord_token@p2"))
        assertFalse(dev.asfakul.yumeiro.backup.SecretsBackup.nameOk("secret:discord_user"))
        assertTrue(dev.asfakul.yumeiro.backup.SecretsBackup.nameOk("secret:lastfm_session"))
    }
}
