package dev.asfakul.yumeiro.online.download

import dev.asfakul.yumeiro.data.model.AudioTrack

/**
 * 22-Dec item 23: the Offline gallery sorts every download into what it is — a movie, an episode of a series, a
 * video (YouTube) or a song — so a person finds and plays it in one place. Pure, so it is unit-tested.
 */
object OfflineKinds {
    enum class Kind { MOVIE, SERIES, VIDEO, SONG }

    private val AUDIO_FILES = setOf("m4a", "mp3", "opus", "ogg", "aac", "flac", "wav")

    fun of(d: OnlineDownloads.Item): Kind = when {
        d.kind == OnlineDownloads.Kind.YT_AUDIO || d.toMusic -> Kind.SONG
        d.fileName.substringAfterLast('.', "").lowercase() in AUDIO_FILES -> Kind.SONG
        d.kind == OnlineDownloads.Kind.YT_VIDEO -> Kind.VIDEO
        d.kind == OnlineDownloads.Kind.EPISODE || !d.episodeLabel.isNullOrBlank() -> Kind.SERIES
        else -> Kind.MOVIE
    }

    /** Downloads of [kind] (null = all). */
    fun filter(items: List<OnlineDownloads.Item>, kind: Kind?): List<OnlineDownloads.Item> =
        if (kind == null) items else items.filter { of(it) == kind }

    fun counts(items: List<OnlineDownloads.Item>): Map<Kind, Int> = items.groupingBy { of(it) }.eachCount()

    /** A downloaded song as a track of the music player (file [uri] on this phone). */
    fun track(d: OnlineDownloads.Item, uri: String): AudioTrack = AudioTrack(
        id = "download:${d.id}", title = d.title, artist = d.episodeLabel.orEmpty(), album = d.folder,
        durationMs = 0L, uri = uri, albumArtUri = d.posterUrl, sizeBytes = d.bytes,
        folderName = d.folder.ifBlank { "Downloads" }, dateAdded = d.finishedAt,
    )
}
