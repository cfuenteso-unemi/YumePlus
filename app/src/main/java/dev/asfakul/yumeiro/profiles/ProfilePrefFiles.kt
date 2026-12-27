/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.content.Context

/** r62 item 7: a profile's preference files on disk ([ProfilePrefs] decides the names): new, removed, reset. */
object ProfilePrefFiles {
    /**
     * [id] was made (or reset) just now. 22-Dec item 21: none of its files is a copy of the main profile's: settings,
     * extension settings and data all start at their defaults, like a new install ([ProfilePrefs.FRESH]).
     */
    fun markNew(context: Context, id: String) {
        if (id == Profiles.DEFAULT) return
        val e = ProfilePrefs.raw(context, ProfilePrefs.SEEDED).edit()
        ProfilePrefs.DATA.forEach { e.putBoolean("$it@p$id", true) }
        e.putBoolean(ProfilePrefs.FRESH + "@p$id", true)
        e.commit()
    }

    /**
     * A removed profile's settings files and seed marks go with it. r62: every file with its "@p<id>" suffix, not
     * only the [ProfilePrefs.SETTINGS] list (data files, extension settings and the [Profiles.SCOPED_PREFS] ones too).
     */
    fun removeProfile(context: Context, id: String) {
        val app = context.applicationContext
        val suffix = "@p$id"
        val seeded = ProfilePrefs.raw(app, ProfilePrefs.SEEDED)
        val e = seeded.edit()
        (ProfilePrefs.SETTINGS + ProfilePrefs.DATA).forEach { n -> runCatching { app.deleteSharedPreferences("$n$suffix") } }
        filesOf(app, id).forEach { n -> runCatching { ProfilePrefs.raw(app, n).edit().clear().commit(); app.deleteSharedPreferences(n) } }
        seeded.all.keys.filter { it.endsWith(suffix) }.forEach { e.remove(it) }
        e.commit()
    }

    /** r62: the preference files on disk that belong to profile [id] (for the main profile: its own plain names). */
    fun filesOf(context: Context, id: String): List<String> {
        val dir = java.io.File(context.applicationContext.applicationInfo.dataDir, "shared_prefs")
        val names = dir.listFiles()?.filter { it.name.endsWith(".xml") }?.map { it.name.removeSuffix(".xml") }.orEmpty()
        // The plain "online_settings" is device-wide (only the main profile's adult switch in it is its own).
        return if (id == Profiles.DEFAULT) names.filter { !it.contains("@p") && ProfilePrefs.isMainOwnFile(context, it) }
        else names.filter { it.endsWith("@p$id") }
    }

    /**
     * r62 item 7: [id]'s settings and data files are emptied (reset). 22-Dec item 21: every profile starts again at
     * the defaults (another profile's files are no longer copied from the main profile's).
     */
    fun resetProfile(context: Context, id: String) {
        val app = context.applicationContext
        if (id != Profiles.DEFAULT) { removeProfile(app, id); markNew(app, id); return }
        filesOf(app, id).forEach { n -> runCatching { ProfilePrefs.raw(app, n).edit().clear().commit() } }
    }
}

/** r62 item 7: settings files that extension code opened under a name of its own (a profile's own too). */
internal object ExtensionPrefNames {
    /** r62: names of files extension code opened under a name of its own (kept in [ProfilePrefs.SEEDED] as "ext:<name>"). */
    private val extNames = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    @Volatile private var extLoaded = false

    fun known(context: Context, name: String): Boolean {
        if (!extLoaded) synchronized(this) {
            if (!extLoaded) {
                runCatching { ProfilePrefs.raw(context, ProfilePrefs.SEEDED).all.keys.filter { it.startsWith("ext:") }.forEach { extNames[it.removePrefix("ext:")] = true } }
                extLoaded = true
            }
        }
        return extNames[name] == true
    }

    /**
     * r62: a file first asked for by extension code (a class the app's loader can't load) under a name the app
     * doesn't know is that extension's settings: the profile's own too. Decided once per name and remembered.
     */
    private val decided = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    fun openedBy(context: Context, name: String): Boolean = decided.getOrPut(name) {
        if (known(context, name)) return@getOrPut true
        val frames = Thread.currentThread().stackTrace.map { it.className }.filterNot { c -> OWN_FRAMES.any { c.startsWith(it) } }
        val caller = dev.asfakul.yumeiro.online.ExtensionPrefs.firstCaller(frames)
        val ext = caller != null && !dev.asfakul.yumeiro.online.ExtensionPrefs.loadable(caller, ProfilePrefs::class.java.classLoader!!)
        if (ext) { extNames[name] = true; runCatching { ProfilePrefs.raw(context, ProfilePrefs.SEEDED).edit().putBoolean("ext:$name", true).apply() } }
        ext
    }

    /** This code's own frames (the lookup itself, not who asked). */
    private val OWN_FRAMES = listOf("dev.asfakul.yumeiro.profiles.ProfilePrefs", "dev.asfakul.yumeiro.profiles.ExtensionPrefNames")

    fun forget() { decided.clear(); extNames.clear(); extLoaded = false }
}
