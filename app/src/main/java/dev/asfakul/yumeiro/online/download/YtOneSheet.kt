/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

/**
 * DL-ONE (owner 2026-11-22): every download, YouTube too, uses the one shared download popup (DownloadPrompt /
 * the OL-6 sheet). YouTube's own quality list is mapped onto the popup's choices: Quality chips are the video
 * heights; the "Audio track" chips are the audio-only downloads (Default = the video with sound, or for a song the
 * best audio). Pure, unit-tested.
 */
object YtOneSheet {
    /** Label of an audio-only choice in the popup's audio row. */
    fun audioLabel(c: YtDownloadOptions.Choice): String =
        // r44 N7: the real format of the file ("Audio only · Opus · 160 kbps", "Audio only · AAC · 128 kbps").
        // r62 item 5 (owner: "audio file size is not shown"): each audio chip ends with its own size ("≈" = worked out
        // from the bitrate because YouTube sent no byte count).
        listOf("Audio only", c.audioCodec, c.label.removePrefix("Audio ").trim().ifEmpty { c.container }, YtDownloadOptions.sizeLabel(c.sizeBytes, c.sizeEstimated))
            .filter { it.isNotBlank() }.joinToString(" · ")

    /**
     * r62 items 5, 6: the size used to follow only the height, so an audio-only pick showed the video's size and a codec
     * switch (H.264 → VP9 / AV1) kept the old number. Now the exact choice [choose] queues for [pick] (video + the audio
     * joined with it, or the audio file alone) gives both the quality line and the size. Pure.
     */
    fun pickInfo(choices: List<YtDownloadOptions.Choice>, music: Boolean, pick: DownloadTracks.Pick): dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.Described? {
        val c = choose(choices, music, pick) ?: return null
        val size = c.sizeBytes.takeIf { it > 0 }?.let { DownloadSize.Size(it, exact = !c.sizeEstimated) }
        return dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.Described(c.label + (c.detail.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), size)
    }

    fun offer(choices: List<YtDownloadOptions.Choice>, music: Boolean): DownloadTracks.Offer {
        val heights = if (music) emptyList() else choices.filter { !it.audioOnly && it.height > 0 }.map { it.height }.distinct().sortedDescending()
        val audios = choices.filter { it.audioOnly && it.audioItag > 0 }.map(::audioLabel).distinct()
        val audioOnly = !music && dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.YT_AUDIO_CHOICE)
        // r37 item 12: every video codec on offer (order of the list = the preferred one first).
        val codecs = if (music) emptyList() else choices.filter { !it.audioOnly && it.codec.isNotBlank() }.map { it.codec }.distinct()
        // r44 N7: each codec chip names the audio saved with it (H.264 + AAC, VP9 + Opus, AV1 + AAC).
        val labels = codecs.associateWith { c ->
            val a = choices.filter { !it.audioOnly && it.codec == c }.map { it.audioCodec }.filter { it.isNotBlank() }.distinct()
            if (a.isEmpty()) c else c + " + " + a.joinToString(" / ")
        }
        val asked = dev.asfakul.yumeiro.youtube.YtPrefs.downloadPref().codec
        val default = asked.takeIf { it != YtDownloadOptions.Codec.AUTO }?.label?.takeIf { it in codecs }
        return DownloadTracks.Offer(heights = heights, audios = audios, audioOnly = audioOnly, codecs = codecs, codecLabels = labels, defaultCodec = default)
    }

    /** OWN-11: a YouTube video with an audio-only choice always shows the popup, also with "Ask before download" off. */
    fun alwaysAsk(choices: List<YtDownloadOptions.Choice>, music: Boolean): Boolean = offer(choices, music).let { it.audioOnly && it.audios.isNotEmpty() }

    /** The choice the popup's [pick] means; null when there is nothing to save. */
    fun choose(choices: List<YtDownloadOptions.Choice>, music: Boolean, pick: DownloadTracks.Pick): YtDownloadOptions.Choice? {
        pick.audio?.let { a -> choices.firstOrNull { it.audioOnly && audioLabel(it) == a }?.let { return it } }
        if (music) return YtDownloadOptions.bestAudio(choices, dev.asfakul.yumeiro.youtube.YtPrefs.downloadPref().audioFormat) ?: choices.firstOrNull { it.audioOnly }
        val all = choices.filter { !it.audioOnly }
        // r37 item 12: the picked codec (falls back to every codec when this video has none of it).
        val video = pick.codec?.let { c -> all.filter { it.codec == c }.ifEmpty { null } } ?: all
        if (video.isEmpty()) return YtDownloadOptions.bestAudio(choices, dev.asfakul.yumeiro.youtube.YtPrefs.downloadPref().audioFormat)
        val max = pick.maxHeight
        if (max <= 0) return video.maxByOrNull { it.height }
        return video.filter { it.height in 1..max }.maxByOrNull { it.height } ?: video.minByOrNull { it.height }
    }
}
