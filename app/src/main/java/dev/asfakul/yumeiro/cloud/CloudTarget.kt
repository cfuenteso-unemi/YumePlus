/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

/**
 * r53 item 27 (1, 9): "save this download to YTG Cloud", carried by the download itself (OnlineDownloads.Item.cloud),
 * so the download queue's pause / resume / retry / cancel and restart survival work for cloud saves too.
 * [folder] and [name] override the defaults for this download ("" = default); [encrypt] seals it with TDENC2.
 */
data class CloudTarget(
    val folder: String = "",
    val name: String = "",
    val encrypt: Boolean = false,
    /** r55: [DEFAULT_DEST] = the default destination, [SAVED_DEST] = Saved Messages for this download only. */
    val dest: String = DEFAULT_DEST,
) {
    fun encode(): String = listOf(if (encrypt) "1" else "0", folder.replace("\n", " "), name.replace("\n", " "), dest).joinToString("\n")

    companion object {
        fun decode(s: String?): CloudTarget? {
            if (s.isNullOrEmpty()) return null
            val p = s.split("\n")
            return CloudTarget(p.getOrElse(1) { "" }, p.getOrElse(2) { "" }, p.getOrNull(0) == "1", p.getOrElse(3) { DEFAULT_DEST })
        }

        const val DEFAULT_DEST = ""
        const val SAVED_DEST = "saved"

        /**
         * The target picked in the download popup while its start callback runs: every download that callback
         * queues (one link, a season of episodes, a YouTube video) carries it. Main thread only.
         */
        @Volatile var pending: CloudTarget? = null

        inline fun <T> during(target: CloudTarget?, block: () -> T): T {
            pending = target
            try { return block() } finally { pending = null }
        }
    }
}
