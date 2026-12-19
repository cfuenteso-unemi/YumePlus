/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

/**
 * r53 item 27 (2, 11): how a file is cut into Telegram objects. One object holds at most [MAX_OBJECT] bytes
 * (Telegram's 2 GB limit for every account); a bigger file becomes a TDMP1 set: parts named "<name>.tdmp1.001of003",
 * each with the TDMP1 caption line that lets the set be put back together from the chat alone. Pure.
 */
object CloudSplit {
    /** Telegram's limit per file for every account (2000 MiB), with a margin for the encryption overhead. */
    const val MAX_OBJECT = 2_000L * 1024 * 1024 - 64L * 1024 * 1024
    /** r62: Telegram Premium raises the per-file limit to 4000 MiB (same margin). */
    const val MAX_OBJECT_PREMIUM = 4_000L * 1024 * 1024 - 64L * 1024 * 1024

    fun maxObject(premium: Boolean): Long = if (premium) MAX_OBJECT_PREMIUM else MAX_OBJECT

    /** Byte ranges (inclusive) of the parts of a [size]-byte file. */
    fun plan(size: Long, part: Long = MAX_OBJECT): List<LongRange> {
        require(part > 0)
        if (size <= 0) return emptyList()
        return (0 until (size + part - 1) / part).map { i -> (i * part)..minOf(size - 1, (i + 1) * part - 1) }
    }

    fun partName(name: String, index: Int, count: Int): String =
        if (count <= 1) name else String.format(java.util.Locale.ROOT, "%s.tdmp1.%03dof%03d", name, index + 1, count)

    /** The caption line that marks a part: "TDMP1 <set id> <n>/<count> <total bytes>". */
    fun caption(setId: String, index: Int, count: Int, total: Long): String = "TDMP1 $setId ${index + 1}/$count $total"

    data class PartTag(val setId: String, val index: Int, val count: Int, val total: Long)

    private val TAG = Regex("""TDMP1 ([A-Za-z0-9_-]{6,40}) (\d{1,4})/(\d{1,4}) (\d{1,15})""")

    fun parse(caption: String): PartTag? {
        val m = TAG.find(caption) ?: return null
        val g = m.groupValues
        val index = g[2].toInt() - 1
        val count = g[3].toInt()
        return if (index in 0 until count) PartTag(g[1], index, count, g[4].toLong()) else null
    }
}
