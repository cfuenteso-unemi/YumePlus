/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.backup

import dev.asfakul.yumeiro.profiles.ProfilePrefs
import dev.asfakul.yumeiro.profiles.Profiles

/**
 * r44 N3 (owner: "every profile carries its own identity, own settings, even backups"). A backup made from a
 * profile holds that profile's own data and settings only (before, only *locked* other profiles were left out,
 * so a backup carried every unlocked profile). Restoring puts it into the profile that is open, whichever
 * profile made it. The profile list itself and the extension ownership table are not in a profile's backup;
 * the restored extensions are claimed for the open profile instead. Device-wide files and settings (network,
 * extension code, downloads folder ...) are shared by every profile and travel as before.
 */
object ProfileBackup {
    /**
     * Pref files that are a profile's own; for the main profile under their plain name. r62 item 7: its data files,
     * "yumix_defaults" and the extension settings files too (they leaked into another profile's backup).
     */
    val OWN_PREFS: Set<String> get() = ProfilePrefs.SETTINGS + ProfilePrefs.DATA + Profiles.SCOPED_PREFS.toSet() + ProfilePrefs.PER_PROFILE_TOO

    /** Pure: [b] (a plain pref name) is the main profile's own. */
    fun ownPref(b: String): Boolean = b in OWN_PREFS || ProfilePrefs.ownPattern(b)

    /** Never in a profile's backup: the profile list (names, PINs) and who owns which extension. */
    val EXCLUDED_PREFS = setOf(Profiles.PREFS)
    const val SCOPE_FILE = "profile_scope.json"
    /** Staged with a profile's restore: the extension keys to claim for the open profile. */
    const val CLAIMS = "_profile_claims.json"

    private fun base(name: String): Pair<String, String?> {
        val at = name.lastIndexOf("@p")
        return if (at > 0) name.substring(0, at) to name.substring(at + 2) else name to null
    }

    /** Pure: a pref file that does not belong in a backup made from profile [current]. */
    fun prefHidden(name: String, current: String): Boolean {
        if (name in EXCLUDED_PREFS) return true
        val (b, owner) = base(name)
        if (owner != null) return owner != current
        return current != Profiles.DEFAULT && ownPref(b)
    }

    /** Pure: a file (path under filesDir) that does not belong in a backup made from profile [current]. */
    fun fileHidden(rel: String, current: String): Boolean {
        if (rel == SCOPE_FILE) return true
        if (rel.startsWith("profiles/")) return rel.removePrefix("profiles/").substringBefore('/') != current
        return current != Profiles.DEFAULT && dev.asfakul.yumeiro.profiles.ProfileData.ownTopLevel(rel)
    }

    /** Pure: where pref file [name] of a backup made from profile [from] goes when restored into profile [to]. */
    fun mapPref(name: String, from: String, to: String): String {
        if (from == to) return name
        val (b, owner) = base(name)
        val own = owner != null || (from == Profiles.DEFAULT && ownPref(b))
        if (!own) return name
        return if (to == Profiles.DEFAULT) b else "$b@p$to"
    }

    /** Pure: where file [rel] (under filesDir) of a backup made from [from] goes when restored into [to]. */
    fun mapFile(rel: String, from: String, to: String): String {
        if (from == to) return rel
        val inner = when {
            rel.startsWith("profiles/$from/") -> rel.removePrefix("profiles/$from/")
            from == Profiles.DEFAULT && dev.asfakul.yumeiro.profiles.ProfileData.ownTopLevel(rel) -> rel
            else -> return rel
        }
        return if (to == Profiles.DEFAULT) inner else "profiles/$to/$inner"
    }
}
