/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.content.Context
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.AccessLadder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val AGENT_BREAKS = Regex("[\\r\\n\\t]+")

/**
 * 22-Dec item 20: Settings → Quality & audio → Video user agent. The agent online videos are played with (every
 * request of both engines: page, manifest, segments, keys, subtitles). Automatic keeps the extension's own agent,
 * else a desktop browser one, like CloudStream. Any other choice replaces it for every online video; the refusal
 * retries still try the other agents after a 401 / 403.
 */
object VideoAgent {
    private const val PREFS = "yu_video_prefs"
    const val MAX = 400

    enum class Mode(val label: String, val detail: String) {
        AUTO(tr(R.string.ws_agent_auto, "Automatic (recommended)"), tr(R.string.video_agent_auto_line, "The extension's own agent, else a desktop browser")),
        BROWSER(tr(R.string.video_agent_browser, "Mobile browser"), tr(R.string.video_agent_browser_line, "Chrome on Android")),
        PLAYER(tr(R.string.video_agent_player, "Media player"), tr(R.string.video_agent_player_line, "What Android video players send")),
        VLC(tr(R.string.video_agent_vlc, "VLC"), tr(R.string.video_agent_vlc_line, "Many IPTV and file hosts expect it")),
        CUSTOM(tr(R.string.ws_agent_custom, "Custom"), tr(R.string.video_agent_custom_line, "The agent you type below")),
    }

    private val _mode = MutableStateFlow(Mode.AUTO); val mode: StateFlow<Mode> = _mode.asStateFlow()
    private val _custom = MutableStateFlow(""); val custom: StateFlow<String> = _custom.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _mode.value = Mode.entries.firstOrNull { it.name == p.getString("video_ua_mode", null) } ?: Mode.AUTO
        _custom.value = p.getString("video_ua_custom", null).orEmpty()
        loaded = true
    }

    fun set(c: Context, mode: Mode, custom: String = _custom.value) {
        val text = clean(custom)
        _mode.value = mode; _custom.value = text
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("video_ua_mode", mode.name).putString("video_ua_custom", text).apply()
    }

    /** One header line: no line breaks, at most [MAX] characters. Pure. */
    fun clean(s: String): String = s.replace(AGENT_BREAKS, " ").trim().take(MAX)

    /** The agent to send for an online video whose extension named [extension] (null: none). Pure. */
    fun agentFor(mode: Mode, custom: String, extension: String?, fallback: String): String = when (mode) {
        Mode.AUTO -> extension?.takeIf { it.isNotBlank() } ?: fallback
        Mode.BROWSER -> AccessLadder.BROWSER_UA
        Mode.PLAYER -> AccessLadder.PLAYER_UA
        Mode.VLC -> AccessLadder.VLC_UA
        Mode.CUSTOM -> clean(custom).ifEmpty { extension?.takeIf { it.isNotBlank() } ?: fallback }
    }

    fun agentFor(extension: String?, fallback: String): String = agentFor(_mode.value, _custom.value, extension, fallback)
}
