/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import dev.asfakul.yumeiro.R

/**
 * R70 item 6 (owner, 2026-12-23: "use real icon not the text/first letter as icon"): a profile without its own
 * picture wears one of [COUNT] built-in faces on its moon instead of its initial, the way streaming apps give every
 * profile a picture (StreamLah bundles 64 avatars; Netflix / Disney+ a picture grid). Faces are DiceBear "Lorelei",
 * CC0 1.0 (licenses/DiceBear-Lorelei-CC0.md). A profile that never picked one gets a stable face from its id.
 */
object ProfileFaces {
    const val COUNT = 16

    /** Pure: what is kept for a chosen [face] (-1 = not chosen). */
    fun stored(face: Int): Int = if (face in 0 until COUNT) face else -1

    /** Pure: the face shown for a profile: its choice, else one fixed by its id. */
    fun indexFor(id: String, face: Int): Int = if (face in 0 until COUNT) face else Math.floorMod(id.hashCode(), COUNT)

    fun indexFor(p: Profiles.Profile): Int = indexFor(p.id, p.face)

    /** Drawable of face [index] (0-based). */
    fun drawable(index: Int): Int = RES[Math.floorMod(index, COUNT)]

    private val RES = intArrayOf(
        R.drawable.yu_avatar_01, R.drawable.yu_avatar_02, R.drawable.yu_avatar_03, R.drawable.yu_avatar_04,
        R.drawable.yu_avatar_05, R.drawable.yu_avatar_06, R.drawable.yu_avatar_07, R.drawable.yu_avatar_08,
        R.drawable.yu_avatar_09, R.drawable.yu_avatar_10, R.drawable.yu_avatar_11, R.drawable.yu_avatar_12,
        R.drawable.yu_avatar_13, R.drawable.yu_avatar_14, R.drawable.yu_avatar_15, R.drawable.yu_avatar_16,
    )
}
