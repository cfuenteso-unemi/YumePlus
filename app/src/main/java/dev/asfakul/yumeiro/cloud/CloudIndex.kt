/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** One Telegram message holding a file (or one TDMP1 part of it). */
@Serializable
data class CloudPart(val messageId: Long, val remoteFileId: String = "", val size: Long)

/** r53 item 27 (4, 8): one file in YTG Cloud: where its parts live and what it is. */
@Serializable
data class CloudEntry(
    val id: String,
    val name: String,
    val folder: String = "",
    val chatId: Long,
    val parts: List<CloudPart>,
    /** Bytes of the file itself (before encryption). */
    val size: Long,
    val encrypted: Boolean = false,
    val mime: String = "application/octet-stream",
    val durationSec: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    /** The library title it belongs to (Library badge, "Play from cloud"); "" when none. */
    val titleKey: String = "",
    val source: String = "",
    val addedAt: Long = 0,
    /** SHA-256 of the file (duplicates in the storage insights); "" when it wasn't measured. */
    val sha256: String = "",
    val thumbRemoteId: String = "",
    /** The TDMP1 set id in the parts' captions. */
    val setId: String = "",
    /** The Telegram account slot that holds the parts ("" = the first account). */
    val account: String = "",
) {
    val isVideo: Boolean get() = mime.startsWith("video/")
}

@Serializable
data class CloudIndexData(val entries: List<CloudEntry> = emptyList(), val folders: List<String> = emptyList())

/**
 * r53 item 27 (4): the YTG Cloud index of one profile: title → chat/messages → parts → metadata, and the folders made
 * in Yumeiro. Kept in the profile's private files (never on a server). Folder paths use
 * "/" ("Anime/Frieren"). The pure rules live in [Rules] (unit tested).
 */
object CloudIndex {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val _data = MutableStateFlow(CloudIndexData())
    val data: StateFlow<CloudIndexData> = _data.asStateFlow()
    @Volatile private var file: File? = null

    @Synchronized
    fun init(context: Context) {
        val f = dev.asfakul.yumeiro.profiles.Profiles.file(context, "ytg_cloud_index.json")
        if (file == f) return
        file = f
        _data.value = runCatching { json.decodeFromString(CloudIndexData.serializer(), f.readText()) }.getOrDefault(CloudIndexData())
    }

    @Synchronized
    private fun update(change: (CloudIndexData) -> CloudIndexData) {
        val next = change(_data.value)
        _data.value = next
        val f = file ?: return
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(json.encodeToString(CloudIndexData.serializer(), next))
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    fun add(e: CloudEntry) = update { Rules.add(it, e) }
    fun remove(id: String) = update { d -> d.copy(entries = d.entries.filterNot { it.id == id }) }
    fun rename(id: String, name: String) = update { d -> d.copy(entries = d.entries.map { if (it.id == id) it.copy(name = CloudNaming.sanitize(name)) else it }) }
    fun move(id: String, folder: String) = update { d -> Rules.withFolder(d.copy(entries = d.entries.map { if (it.id == id) it.copy(folder = Rules.cleanFolder(folder)) else it }), folder) }
    fun createFolder(path: String) = update { Rules.withFolder(it, path) }
    fun renameFolder(from: String, to: String) = update { Rules.renameFolder(it, from, to) }
    fun deleteFolder(path: String) = update { Rules.deleteFolder(it, path) }

    /** Pure index rules. */
    object Rules {
        fun cleanFolder(path: String): String =
            path.split('/').map { CloudNaming.sanitize(it).takeIf { s -> s != "Untitled" || it.isNotBlank() } ?: "" }
                .filter { it.isNotBlank() }.joinToString("/")

        /** A new entry replaces one with the same id (a retried upload). */
        fun add(d: CloudIndexData, e: CloudEntry): CloudIndexData =
            withFolder(d.copy(entries = d.entries.filterNot { it.id == e.id } + e), e.folder)

        /** Adds [path] and every parent of it. */
        fun withFolder(d: CloudIndexData, path: String): CloudIndexData {
            val clean = cleanFolder(path)
            if (clean.isEmpty()) return d
            val parts = clean.split('/')
            val all = (1..parts.size).map { parts.take(it).joinToString("/") }
            return d.copy(folders = (d.folders + all).distinct().sorted())
        }

        /** Renames a folder, its sub-folders and the files in them. */
        fun renameFolder(d: CloudIndexData, from: String, to: String): CloudIndexData {
            val a = cleanFolder(from); val b = cleanFolder(to)
            if (a.isEmpty() || b.isEmpty() || a == b) return d
            fun moved(p: String) = if (p == a) b else if (p.startsWith("$a/")) b + p.removePrefix(a) else p
            return withFolder(d.copy(folders = d.folders.map(::moved).distinct().sorted(), entries = d.entries.map { it.copy(folder = moved(it.folder)) }), b)
        }

        /** Deletes a folder and its sub-folders; their files move up to the parent (nothing in Telegram is deleted). */
        fun deleteFolder(d: CloudIndexData, path: String): CloudIndexData {
            val a = cleanFolder(path)
            if (a.isEmpty()) return d
            val parent = a.substringBeforeLast('/', "")
            fun inside(p: String) = p == a || p.startsWith("$a/")
            return d.copy(folders = d.folders.filterNot(::inside), entries = d.entries.map { if (inside(it.folder)) it.copy(folder = parent) else it })
        }

        data class Insights(val used: Long, val count: Int, val largest: List<CloudEntry>, val duplicates: List<List<CloudEntry>>, val recent: List<CloudEntry>)

        /** (8) storage insights: bytes used, the largest files, duplicate groups (same hash, else same name + size), recent. */
        fun insights(d: CloudIndexData, top: Int = 5): Insights {
            val e = d.entries
            val dup = e.groupBy { if (it.sha256.isNotBlank()) "h:${it.sha256}" else "n:${it.name.lowercase()}:${it.size}" }.values.filter { it.size > 1 }
            return Insights(e.sumOf { it.parts.sumOf { p -> p.size } }, e.size, e.sortedByDescending { it.size }.take(top), dup, e.sortedByDescending { it.addedAt }.take(top))
        }

        /** What a folder shows: its direct sub-folders and files. */
        fun listing(d: CloudIndexData, folder: String): Pair<List<String>, List<CloudEntry>> {
            val f = cleanFolder(folder)
            val subs = d.folders.filter { it.substringBeforeLast('/', "") == f && it != f }
            return subs to d.entries.filter { it.folder == f }.sortedBy { it.name.lowercase() }
        }
    }
}
