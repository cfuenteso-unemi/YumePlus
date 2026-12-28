/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r17

import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * R17 G9 S23 (ledger ST-3): typing a setting's own name in Settings search must open the page
 * that holds it. Before the fix 42 of 51 names found nothing.
 */
class SettingsSearchCoverageTest {

    /** Every switch and main action, mapped to the page it lives on (SettingsScreen.kt). */
    private val where: Map<String, Set<Category>> = buildMap {
        fun put(c: Category, vararg names: String) = names.forEach { put(it, setOf(c)) }
        put(Category.LANGUAGE, "Device language")
        put(Category.YOUTUBE, "Autoplay next", "Keep playing in the background") // r34 items 26/27
        put(Category.APPEARANCE, "Pure black (AMOLED)", "Ambient colour from artwork", "Japanese accents", "Compact text and corners", "Poster colours",
            "Show raw title names as given", // r72 item 43 A
            "Opening animation") // r73 item 53
        // FINAL-47: one subject per page (Profiles, Video player, Video quality, Subtitles, Music, Downloads).
        put(Category.PROFILES, "Add profile", "Show 18+ content", "Keep 18+ activity private")
        // r37 item 8: the Who's watching? page.
        put(Category.WHOS_WATCHING, "Ask who's watching at start", "Locked profiles ask to unlock")
        put(Category.PLAYER, "Background play", "Picture-in-picture", "Volume boost up to 200 %", "Player info overlay", "Back button while a video plays",
            // PC-1: player controls moved here from Video quality.
            "Previous and next video", "Rewind and forward buttons", "Seek step", "Fullscreen button",
            // r48 #91: open in full screen, hide the phone's own videos.
            "Start videos in full screen", "Player opens in", "Show device videos",
            // r53 item 28: device videos already in My titles stay out of All videos.
            "Hide videos that are in My titles",
            // r52 Q14/Q15: clock and battery in the player, stream read-ahead.
            "Show the time in the player", "Show the battery in the player", "Stream read-ahead",
            // r73 item 55.
            "Swipe between episodes")
        put(Category.VIDEO_QUALITY, "Default quality", "Default audio", "Default speed", "Resume playback", "Video decoder", "Video renderer",
            "Anime4K enhancement", "Anime4K preset", "Default player", "Play Live TV in", "Torrent streaming",
            // B23: the Anticipation Engine.
            "Prepare upcoming episodes", "Ask before playing from another source")
        put(Category.SUBTITLES, "Captions on by default", "Subtitle style", "Subtitle search language", "Skip intros & outros", "Skip automatically")
        put(Category.MUSIC, "Audio quality", "Equalizer & sound effects", "Find lyrics online", "Cache played songs for offline") // 22-Dec item 17
        put(Category.DOWNLOADS, "Ask before each download", "Permanent by default", "Save YouTube and link downloads to phone", "Show tips on the Downloads page",
            "Hide the Private entry", "Connections per download",
            // r62 item 11: new-episode auto-download (also on Downloads -> settings).
            "Download new episodes automatically", "Only on Wi-Fi")
        put(Category.LIBRARY, "Rescan this device")
        // r53 item 27: YTG Cloud.
        put(Category.YTG_CLOUD, "Default destination", "File name template", "Parallel chunks")
        put(Category.TRACKING, "Scrobble what I play", "Tracking V2")
        // r76 Discord Rich Presence.
        put(Category.TRACKING, "Show what I'm doing on Discord", "Watching", "Reading", "Listening", "Browsing", "Show progress", "Show episode or chapter")
        put(Category.NOTIFICATIONS, "Show notifications", "New episodes", "New extensions", "New stream playlists",
            "Yumeiro news", "Service alerts", "Suggestions", "Yumeiro chime", "Instant alerts", "In-app reminders",
            "Send a test notification", "Reliable alerts (UnifiedPush)")
        put(Category.BACKGROUND, "Background checks", "Wi-Fi only")
        put(Category.NETWORK, "Get around blocked sites automatically", "Only when system DNS fails", "Automatic DNS fallback", "Modern TLS engine", "Use WireGuard")
        put(Category.PRIVACY, "Incognito", "Lock Yumeiro", "Hide content in recents", "Clear watch history",
            "Clear 18+ history", "Clear listening history", "Clear search history", "Clear notifications",
            "Clear cache", "All app permissions")
        put(Category.AI, "Assistant", "Subtitle translation", "Search the web", "Chat", "Recommendations", "Keep honorifics")
        // R28 item 43: extensions never update unless this is on.
        put(Category.FORK_UPDATES, "Saltar capítulos duplicados", "Actualizar portadas al revisar")
        put(Category.ADDONS, "Update add-ons automatically")
        // 22-Dec item 30: Streaming.
        put(Category.VIDEO_QUALITY, "Switch to the next source", "Autoplay", "Play the next episode", "Skip recaps too", "Quality on sources", "Quality on posters", "Starting a video")
        // 22-Dec items 29 / 31: Settings → Title pages & ratings.
        put(Category.TITLE_PAGES, "Scores on posters", "Show the poster", "Age rating", "Cast, characters and staff", "Related titles", "More like this", "Watch progress", "Poster size")
        // 22-Dec items 68 D / 83 E (Look & feel) and 63 (Privacy > Manage my feedback).
        put(Category.APPEARANCE, "Show provider logos", "Snowfall", "Seasonal message")
        put(Category.PRIVACY, "Auto-detect what I skip", "Quick hide on cards")
        put(Category.BACKUP, "Back up automatically", "Save loaded pages on the phone", "Erase everything")
    }

    @Test fun `every setting name finds its own page`() {
        val misses = where.filter { (name, pages) -> SettingsCatalog.search(name).none { it in pages } }
        assertTrue("not found by their own name: ${misses.keys}", misses.isEmpty())
    }

    @Test fun `a setting name ranks its page near the top`() {
        // A full name should not be buried under pages that only share one common word.
        where.forEach { (name, pages) ->
            val r = SettingsCatalog.search(name)
            val at = r.indexOfFirst { it in pages }
            assertTrue("$name: page at $at in $r", at in 0..2)
        }
    }

    @Test fun `partial and case-insensitive names work`() {
        assertEquals(Category.VIDEO_QUALITY, SettingsCatalog.search("anime4k").first())
        assertTrue(Category.APPEARANCE in SettingsCatalog.search("JAPANESE"))
        assertTrue(Category.TRACKING in SettingsCatalog.search("scrobble"))
        assertTrue(Category.BACKUP in SettingsCatalog.search("back up auto"))
    }

    @Test fun `every literal switch in the code is in the table`() {
        // Guard so a new switch cannot be added without being searchable.
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val ui = File(root, "dev/asfakul/yumeiro/ui")
        val titles = ui.walkTopDown().filter { it.extension == "kt" }
            .flatMap { f -> TOGGLE.findAll(f.readText()).map { it.groupValues[1] } }
            .toSet()
        assertTrue("scan found too few switches (${titles.size}); pattern broken?", titles.size >= 35)
        val missing = titles - where.keys
        assertTrue("switches missing from search table: $missing", missing.isEmpty())
    }

    private companion object {
        val TOGGLE = Regex("""SettingsToggleRow\(\s*(?:title\s*=\s*)?(?:tr\(R\.string\.\w+,\s*)?"([^"$]+)"""")
    }
}
