/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r46

import dev.asfakul.yumeiro.online.download.OnlineDownloads.Item
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Kind
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import dev.asfakul.yumeiro.online.download.PhoneCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r46 Q2 (owner): a Permanent download must show in the gallery and file manager; Offline stays in the app. */
class GroupR46PhoneCopyTest {
    private fun ep(keep: Boolean = true, hidden: Boolean = false, publicUri: String? = null) = Item(
        id = "e1", title = "Frieren", api = "Ext", titleUrl = "u", episodeLabel = "E1", posterUrl = null, posterHeaders = emptyMap(), url = "", isHls = false, headers = emptyMap(), kind = Kind.EPISODE, status = Status.DONE,
        folder = "Frieren: Beyond Journey's End", fileName = "S01E01 The Journey's End.mp4", keep = keep, hidden = hidden, publicUri = publicUri,
    )

    @Test fun a_onlyPermanentPublicNotYetCopied() {
        assertTrue(PhoneCopy.wanted(ep(), fileExists = true))
        assertFalse("Offline stays in the app", PhoneCopy.wanted(ep(keep = false), true))
        assertFalse("private vault never leaves the app", PhoneCopy.wanted(ep(hidden = true), true))
        assertFalse("already on the phone", PhoneCopy.wanted(ep(publicUri = "content://media/1"), true))
        assertFalse("no file", PhoneCopy.wanted(ep(), false))
    }

    @Test fun b_seriesFolderAndName() {
        assertEquals("S01E01 The Journey's End.mp4", PhoneCopy.displayName(ep(), "S01E01 The Journey's End.mp4"))
        // r73 item 52: Movies/Yumeiro/<category>/<title> (was the series folder straight under Movies/Yumeiro).
        assertEquals("/Shows/Frieren", PhoneCopy.subFolder(ep()))
        assertEquals("/Anime/Frieren", PhoneCopy.subFolder(ep().copy(category = "Anime")))
        assertEquals("a film saved from a link", "/Movies/Frieren", PhoneCopy.subFolder(ep().copy(kind = Kind.LINK, episodeLabel = null, folder = "")))
        val yt = ep().copy(kind = Kind.YT_VIDEO, folder = "YouTube")
        assertEquals("", PhoneCopy.subFolder(yt))
        assertEquals("Song.m4a", PhoneCopy.displayName(yt, "Song-abc123.m4a"))
    }

    @Test fun c_mime() {
        assertEquals("video/mp4", PhoneCopy.mimeOf(ep(), "a.mp4"))
        assertEquals("video/mp2t", PhoneCopy.mimeOf(ep(), "a.ts"))
        assertEquals("video/x-matroska", PhoneCopy.mimeOf(ep(), "a.mkv"))
        assertEquals("audio/mp4", PhoneCopy.mimeOf(ep().copy(kind = Kind.YT_AUDIO, container = "m4a"), "a.m4a"))
    }
}
