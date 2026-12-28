package eu.kanade.tachiyomi.torrentutils.model

data class TorrentInfo(
    val title: String,
    val files: List<TorrentFile>,
    val hash: String,
    val size: Long,
    val trackers: List<String> = emptyList(),
) {
    /** r75: the same torrent with [trackers] (its files' magnet links carry them too). Was a stub that threw. */
    fun setTrackers(trackers: List<String>): TorrentInfo =
        copy(trackers = trackers, files = files.map { it.copy(trackers = trackers) })
}

class DeadTorrentException : Exception()
