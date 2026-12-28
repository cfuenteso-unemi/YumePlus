/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.online.download.WebPageCheck
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r72 item 42: a web page saved in place of a video is recognised; real media files are not. */
class R72WebPageCheckTest {
    private fun file(bytes: ByteArray) = File.createTempFile("r72wp", ".part").apply { writeBytes(bytes); deleteOnExit() }

    @Test fun pagesAreRefused() {
        listOf(
            "<!DOCTYPE html><html><head><title>MP4Upload</title>",
            "\uFEFF\n  <html lang=\"en\">",
            "\r\n<HEAD><meta charset=utf-8>",
        ).forEach { assertTrue(it, WebPageCheck.isWebPage(file(it.toByteArray()))) }
    }

    /** Seen on an Android 7 TV: Mp4Upload's extractor gave ".../player/vjs10/m4.css" and the style sheet was saved. */
    @Test fun textFilesAreRefused() {
        listOf(
            ".vjs-big-play-button{display:none!important}\n.video-js .vjs-control-bar{background:#000}",
            "/*! video.js 8 */\n(function(){var a=1;})();",
            "{\"error\":\"File was deleted\",\"code\":404}",
            "File not found or has been removed by the owner.\r\n",
        ).forEach { assertTrue(it, WebPageCheck.isWebPage(file(it.toByteArray()))) }
    }

    @Test fun mediaIsKept() {
        val res = File("src/test/resources/r72dl")
        res.listFiles()!!.filter { it.isFile }.forEach { assertFalse(it.name, WebPageCheck.isWebPage(it)) }
        assertFalse(WebPageCheck.isWebPage(file(byteArrayOf(0, 0, 0, 0x20) + "ftypisom".toByteArray())))
        assertFalse(WebPageCheck.isWebPage(file("#EXTM3U\n".toByteArray())))
        assertFalse(WebPageCheck.isWebPage(file(ByteArray(0))))
    }
}
