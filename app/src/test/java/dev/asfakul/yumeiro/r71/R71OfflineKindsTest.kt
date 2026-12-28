package dev.asfakul.yumeiro.r71

import dev.asfakul.yumeiro.online.download.OfflineKinds
import dev.asfakul.yumeiro.online.download.OfflineKinds.Kind
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import org.junit.Assert.assertEquals
import org.junit.Test

/** 22-Dec item 23: every download is a movie, an episode of a series, a video or a song. */
class R71OfflineKindsTest {
    private fun item(id: String, kind: OnlineDownloads.Kind, file: String, episode: String? = null, toMusic: Boolean = false) = OnlineDownloads.Item(
        id = id, title = "T$id", api = "x", titleUrl = "", episodeLabel = episode, posterUrl = null, posterHeaders = emptyMap(),
        url = "", isHls = false, headers = emptyMap(), fileName = file, kind = kind, toMusic = toMusic, folder = "F",
    )

    private val movie = item("1", OnlineDownloads.Kind.LINK, "Movie.mp4")
    private val episode = item("2", OnlineDownloads.Kind.EPISODE, "Ep 1.mp4", "Episode 1")
    private val linkEpisode = item("3", OnlineDownloads.Kind.LINK, "Ep 2.mkv", "Episode 2")
    private val ytVideo = item("4", OnlineDownloads.Kind.YT_VIDEO, "Clip (720p)-4.mp4", "Channel")
    private val ytSong = item("5", OnlineDownloads.Kind.YT_AUDIO, "Song-5.m4a", "Artist")
    private val playlistSong = item("6", OnlineDownloads.Kind.YT_VIDEO, "Song-6.webm", "Artist", toMusic = true)
    private val audioLink = item("7", OnlineDownloads.Kind.LINK, "Talk.mp3")

    @Test fun kinds() {
        assertEquals(Kind.MOVIE, OfflineKinds.of(movie))
        assertEquals(Kind.SERIES, OfflineKinds.of(episode))
        assertEquals(Kind.SERIES, OfflineKinds.of(linkEpisode))
        assertEquals(Kind.VIDEO, OfflineKinds.of(ytVideo))
        assertEquals(Kind.SONG, OfflineKinds.of(ytSong))
        assertEquals(Kind.SONG, OfflineKinds.of(playlistSong))
        assertEquals(Kind.SONG, OfflineKinds.of(audioLink))
    }

    @Test fun filterAndCounts() {
        val all = listOf(movie, episode, linkEpisode, ytVideo, ytSong, playlistSong, audioLink)
        assertEquals(all, OfflineKinds.filter(all, null))
        assertEquals(listOf(ytSong, playlistSong, audioLink), OfflineKinds.filter(all, Kind.SONG))
        assertEquals(mapOf(Kind.MOVIE to 1, Kind.SERIES to 2, Kind.VIDEO to 1, Kind.SONG to 3), OfflineKinds.counts(all))
    }

    @Test fun songIsAMusicPlayerTrack() {
        val t = OfflineKinds.track(ytSong.copy(posterUrl = "https://i.ytimg.com/vi/x/hq.jpg", bytes = 42), "file:///s.m4a")
        assertEquals("download:5", t.id)
        assertEquals("T5", t.title)
        assertEquals("Artist", t.artist)
        assertEquals("file:///s.m4a", t.uri)
        assertEquals("https://i.ytimg.com/vi/x/hq.jpg", t.albumArtUri)
        assertEquals(42L, t.sizeBytes)
    }
}
