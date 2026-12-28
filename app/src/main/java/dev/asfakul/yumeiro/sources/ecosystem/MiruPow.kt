/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

/**
 * r75 bundle parity (MiruTime `pow_solve`): the memory-hard proof of work the filemoon/byse video hosts ask their
 * player page to solve before they hand out a stream. MiruTime's host solves it natively because its LuaJ port runs
 * at ~150 hashes/s while real answers need 35k-150k tries (the bysekoze hoster says so and calls only the host).
 *
 * The task: find the smallest decimal n so that digest("challenge:n") starts with at least `difficulty` zero bits.
 * The digest mixes a 4-word state with an add-rotate-xor step, fills a 512-word scratch table from it, stirs the
 * table twice with data-dependent reads, then folds it into 8 words. Pure; Yumeiro's own code.
 */
internal object MiruPow {
    private const val TABLE = 512
    private const val STIR_ROUNDS = 2
    private const val OUT = 8
    private const val WARMUP = 8
    private const val CHECK_EVERY = 1024
    const val BUDGET_MS = 15_000L
    const val MAX_DIFFICULTY = 64

    /** The nonce as a decimal string, "0" for no work, or null when [budgetMs] ran out first. */
    fun solve(challenge: String, difficulty: Int, budgetMs: Long = BUDGET_MS): String? = when {
        difficulty <= 0 -> "0"
        difficulty > MAX_DIFFICULTY -> null
        else -> search("$challenge:".toByteArray(Charsets.US_ASCII), difficulty, System.currentTimeMillis() + budgetMs)
    }

    private fun search(prefix: ByteArray, difficulty: Int, deadline: Long): String? {
        var n = 0L
        while (true) {
            repeat(CHECK_EVERY) {
                if (zeroBits(digest(prefix + n.toString().toByteArray(Charsets.US_ASCII))) >= difficulty) return n.toString()
                n++
            }
            if (System.currentTimeMillis() > deadline) return null
        }
    }

    /** Leading zero bits of the 8 words read as one big-endian number. */
    fun zeroBits(words: IntArray): Int {
        var bits = 0
        for (w in words) {
            if (w != 0) return bits + Integer.numberOfLeadingZeros(w)
            bits += Int.SIZE_BITS
        }
        return bits
    }

    fun digest(input: ByteArray): IntArray {
        val s = intArrayOf(0x6A09E667, 0xBB67AE85.toInt(), 0x3C6EF372, 0xA54FF53A.toInt())
        for (b in input) {
            s[0] = (s[0] + (b.toInt() and 0xFF)).rotateLeft(7)
            mix(s)
        }
        repeat(WARMUP) { mix(s) }
        val t = IntArray(TABLE) { mix(s); s[0] xor s[2] }
        repeat(STIR_ROUNDS) {
            for (i in 0 until TABLE) {
                val v = (t[i] + t[t[i] and (TABLE - 1)]).rotateLeft(13) xor (t[(i + 1) and (TABLE - 1)] * GOLDEN)
                t[i] = v
                s[0] = s[0] xor v
                mix(s)
            }
        }
        val span = TABLE / OUT
        return IntArray(OUT) { i ->
            mix(s)
            var acc = s[0]
            for (j in i * span until (i + 1) * span) acc = (acc + t[j]).rotateLeft(5) xor (t[j] * PRIME)
            acc xor s[2]
        }
    }

    /** One quarter-round style step over the 4-word state. */
    private fun mix(s: IntArray) {
        s[0] += s[1]; s[3] = (s[3] xor s[0]).rotateLeft(16)
        s[2] += s[3]; s[1] = (s[1] xor s[2]).rotateLeft(12)
        s[0] += s[1]; s[3] = (s[3] xor s[0]).rotateLeft(8)
        s[2] += s[3]; s[1] = (s[1] xor s[2]).rotateLeft(7)
    }

    private const val GOLDEN = 0x9E3779B1.toInt()
    private const val PRIME = 0x85EBCA77.toInt()
}
