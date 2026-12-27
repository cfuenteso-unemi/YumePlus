package dev.asfakul.yumeiro.stream.torrent

import eu.kanade.tachiyomi.torrentutils.model.TorrentFile
import eu.kanade.tachiyomi.torrentutils.model.TorrentInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * r75 bundle parity, Aniyomi TorrentUtils: .torrent reading (info-hash checked against Python's hashlib over the same
 * bytes), TorrServer's answer, the magnet links extensions build, and the `index=` those links carry back to the
 * player. Fail-before: TorrentInfoReader didn't exist, toMagnetURI/setTrackers threw "Stub!", index= was ignored.
 */
class R75TorrentUtilsTest {
    private fun b(vararg parts: Any): ByteArray = parts.fold(ByteArray(0)) { acc, p -> acc + (p as? ByteArray ?: p.toString().toByteArray()) }

    private val multi = b(
        "d8:announce18:udp://a.example:8013:announce-listll18:udp://a.example:80el20:udp://b.example:6969ee",
        "4:infod5:filesld6:lengthi100e4:pathl7:E01.mkveed4:attr1:p6:lengthi5e4:pathl4:.pad1:5eed6:lengthi300e4:pathl3:Sub7:E02.mkveee",
        "4:name8:Show S0112:piece lengthi16384e6:pieces20:", ByteArray(20) { 1 }, "ee",
    )
    private val single = b("d4:infod6:lengthi42e4:name9:Movie.mp412:piece lengthi16384e6:pieces20:", ByteArray(20) { 2 }, "ee")

    @Test fun readsAMultiFileTorrent() {
        val i = TorrentInfoReader.fromTorrentFile(multi)
        assertEquals("48b0bfbb51e1d10531159f467e12a57cef7e7390", i.hash)
        assertEquals("Show S01", i.title)
        assertEquals(405L, i.size)
        // The pad file is left out; ids stay TorrServer's 1-based positions.
        assertEquals(listOf(TorrentInfoReader.File("Show S01/E01.mkv", 1, 100), TorrentInfoReader.File("Show S01/Sub/E02.mkv", 3, 300)), i.files)
        assertEquals(listOf("udp://a.example:80", "udp://b.example:6969"), i.trackers)
    }

    @Test fun readsASingleFileTorrent() {
        val i = TorrentInfoReader.fromTorrentFile(single)
        assertEquals("3572e628890e7a7f9f10057b6ca4bdc7bd1d180c", i.hash)
        assertEquals(listOf(TorrentInfoReader.File("Movie.mp4", 1, 42)), i.files)
        assertEquals(emptyList<String>(), i.trackers)
    }

    @Test fun rejectsBrokenFiles() {
        assertThrows(IllegalArgumentException::class.java) { TorrentInfoReader.fromTorrentFile("<html>".toByteArray()) }
        assertThrows(IllegalArgumentException::class.java) { TorrentInfoReader.fromTorrentFile(single.copyOf(30)) }
        assertThrows(IllegalArgumentException::class.java) { TorrentInfoReader.fromTorrentFile("d3:fooi1ee".toByteArray()) }
        assertThrows(IllegalArgumentException::class.java) { TorrentInfoReader.fromTorrentFile("l".repeat(100).toByteArray()) }
        assertThrows(IllegalArgumentException::class.java) { TorrentInfoReader.fromTorrentFile("d4:info99:x".toByteArray()) }
    }

    @Test fun readsTorrServersAnswer() {
        val o = Json.parseToJsonElement(
            """{"title":"Show","hash":"48B0BFBB51E1D10531159F467E12A57CEF7E7390","torrent_size":400,
               "file_stats":[{"id":1,"path":"Show/E01.mkv","length":100},{"id":2,"path":"Show/E02.mkv","length":300}]}""",
        ) as JsonObject
        val i = TorrentInfoReader.fromTorrServer(o, listOf("udp://t"))
        assertEquals("48b0bfbb51e1d10531159f467e12a57cef7e7390", i.hash)
        assertEquals(listOf(1, 2), i.files.map { it.id })
        assertEquals(400L, i.size)
    }

    @Test fun engineMetaUsesOneBasedIdsAndSkipsPads() {
        val meta = TorrentMeta("h", "N", 16384, 1, listOf(engineFile("a", 0), engineFile(".pad/1", 1, pad = true), engineFile("b", 2)))
        assertEquals(listOf(1, 3), TorrentInfoReader.fromMeta(meta, emptyList()).files.map { it.id })
    }

    private fun engineFile(path: String, index: Int, pad: Boolean = false) = dev.asfakul.yumeiro.stream.torrent.TorrentFile(index, path, 10, 0, pad)

    @Test fun magnetTrackersAreDecoded() {
        assertEquals(listOf("udp://a:1/announce", "http://b/x?y=1"),
            TorrentInfoReader.magnetTrackers("magnet:?xt=urn:btih:h&tr=udp%3A%2F%2Fa%3A1%2Fannounce&dn=x&tr=http%3A%2F%2Fb%2Fx%3Fy%3D1&tr=udp%3A%2F%2Fa%3A1%2Fannounce"))
    }

    @Test fun extensionMagnetRoundTripsToTheRightFile() {
        val info = TorrentInfo("T", listOf(TorrentFile("a", 1, 1, "abc"), TorrentFile("b", 3, 1, "abc")), "abc", 2).setTrackers(listOf("udp://x:1"))
        assertEquals(listOf("udp://x:1"), info.trackers)
        val magnet = info.files[1].toMagnetURI()
        assertEquals("magnet:?xt=urn:btih:abc&tr=udp%3A%2F%2Fx%3A1&index=3", magnet)
        assertEquals(3, TorrentPlan.torrServerIndex(magnet))
        assertEquals(2, TorrentPlan.selectOnly(magnet)) // the engine's 0-based index of file id 3
        assertEquals(listOf("udp://x:1"), TorrentInfoReader.magnetTrackers(magnet))
    }

    @Test fun indexOnlyCountsOnMagnetsAndSoWins() {
        assertEquals(4, TorrentPlan.selectOnly("magnet:?xt=urn:btih:abc&so=4&index=9"))
        assertNull(TorrentPlan.torrServerIndex("https://site.example/get.torrent?index=2"))
        assertNull(TorrentPlan.selectOnly("https://site.example/get.torrent?index=2"))
        assertNull(TorrentPlan.selectOnly("magnet:?xt=urn:btih:abc&index=0"))
        assertNull(TorrentPlan.selectOnly("magnet:?xt=urn:btih:abc&index=x"))
    }
}
