package eu.kanade.tachiyomi.torrentutils.model

import java.net.URLEncoder

data class TorrentFile(
    val path: String,
    val indexFile: Int,
    val size: Long,
    private val torrentHash: String,
    private val trackers: List<String> = emptyList(),
) {
    /** r75: `magnet:?xt=urn:btih:<hash>[&tr=…]&index=<file id>`, the link Aniyomi's player (and Yumeiro's) plays one file of. */
    fun toMagnetURI(): String = buildString {
        append("magnet:?xt=urn:btih:").append(torrentHash)
        for (tr in trackers) append("&tr=").append(URLEncoder.encode(tr, "UTF-8"))
        append("&index=").append(indexFile)
    }
}
