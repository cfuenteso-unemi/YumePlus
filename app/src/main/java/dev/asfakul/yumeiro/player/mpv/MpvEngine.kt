/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player.mpv

import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.stream.DrmScheme
import dev.asfakul.yumeiro.stream.StreamRequest

/**
 * r65: when the second engine (libmpv) plays a video (pure, unit-tested in MpvSupportTest).
 * mpv has no Widevine / ClearKey, so protected streams always stay on Media3.
 */
object MpvEngine {
    fun protectedStream(request: StreamRequest?): Boolean = request != null && request.drmScheme != DrmScheme.NONE

    /**
     * Settings › Player engine = mpv: start every unprotected video on mpv. Auto (owner 2026-12-23, "3 to 5 sec"):
     * a container Media3 has no reader for ([media3CannotRead]) starts on mpv at once instead of failing on Media3
     * first (that took about 10 s on WMV).
     */
    fun startOnMpv(engine: VideoPrefs.Engine, request: StreamRequest?, media3CannotRead: () -> Boolean = { false }): Boolean =
        !protectedStream(request) && (engine == VideoPrefs.Engine.MPV || (engine == VideoPrefs.Engine.AUTO && media3CannotRead()))

    /** Containers Media3 has no extractor for, by file extension. */
    private val NO_MEDIA3_EXT = setOf("asf", "wmv", "wma", "rm", "rmvb", "ra", "ram", "ogm", "ogv", "divx")

    /** The same by MIME type (MediaStore content:// addresses have no extension). */
    private val NO_MEDIA3_MIME = setOf(
        "video/x-ms-wmv", "video/x-ms-asf", "audio/x-ms-wma", "video/x-ms-wvx", "application/vnd.ms-asf",
        "application/vnd.rn-realmedia", "application/vnd.rn-realmedia-vbr", "video/vnd.rn-realvideo", "audio/x-pn-realaudio",
        "video/ogg",
    )

    /** Whether Media3 can't read this file's container (extension of [address] or its [mime]). Pure. */
    fun media3CannotRead(address: String?, mime: String?): Boolean {
        val path = address?.substringBefore('?')?.substringBefore('#').orEmpty()
        val ext = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        return ext in NO_MEDIA3_EXT || mime?.lowercase()?.substringBefore(';')?.trim() in NO_MEDIA3_MIME
    }

    /** Auto: a video Media3 failed to decode or read moves to mpv once (never back and forth). */
    fun canSwitch(engine: VideoPrefs.Engine, onMpv: Boolean, request: StreamRequest?): Boolean =
        engine == VideoPrefs.Engine.AUTO && !onMpv && !protectedStream(request)

    /** [media3CannotRead] for an address; asks Android for the MIME type of a content:// one (no extension there). */
    fun media3CannotRead(context: android.content.Context, uri: String, request: StreamRequest?): Boolean {
        val address = request?.url ?: uri
        val mime = if (address.startsWith("content://")) runCatching { context.contentResolver.getType(android.net.Uri.parse(address)) }.getOrNull() else null
        return media3CannotRead(address, mime)
    }
}
