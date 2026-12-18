/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import android.content.Context
import dev.asfakul.yumeiro.online.telegram.td.TgAccountSlots
import dev.asfakul.yumeiro.online.telegram.td.long
import dev.asfakul.yumeiro.online.telegram.td.obj
import dev.asfakul.yumeiro.online.telegram.td.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * r56 item 27 (GAP-A): YTG Cloud's list put back together from Telegram. The index lives only on the phone, so after a
 * reinstall, "Clear data", a new phone or on the TV with the same account YTG Cloud was empty although every file was
 * still in Saved Messages / the own channels. Each part's caption carries its name and "TDMP1 <set> <n>/<count>
 * <bytes>", which is enough to list, play and delete the file again. Files already in the index are left alone.
 */
object CloudRestore {
    /** One message of a chat that may be a YTG Cloud part. */
    data class Seen(val messageId: Long, val caption: String, val remoteId: String, val size: Long)

    private val PART_SUFFIX = Regex("""\.tdmp1\.\d{3}of\d{3}$""")
    private const val PAGE = 100
    private const val MAX_PAGES = 50

    /** Searches Saved Messages and the account's own channels; adds what the index lacks. Returns how many were added. */
    suspend fun run(context: Context): Int = withContext(Dispatchers.IO) {
        CloudIndex.init(context)
        val td = CloudTd(CloudUpload.client(context))
        val account = TgAccountSlots.active(context)
        val chats = listOf(td.savedMessages()) + runCatching { td.ownChannels().map { it.chatId } }.getOrDefault(emptyList())
        var added = 0
        for (chat in chats.distinct()) {
            val found = entries(chat, scan(td, chat), CloudIndex.data.value, account, System.currentTimeMillis())
            found.forEach(CloudIndex::add)
            added += found.size
        }
        added
    }

    private suspend fun scan(td: CloudTd, chatId: Long): List<Seen> {
        val out = ArrayList<Seen>()
        var from = 0L
        repeat(MAX_PAGES) {
            val answer = td.client.call("searchChatMessages") {
                put("chat_id", chatId); put("query", "TDMP1"); put("from_message_id", from); put("offset", 0); put("limit", PAGE)
                putJsonObject("filter") { put("@type", "searchMessagesFilterDocument") }
            }
            val messages = (answer["messages"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            messages.mapNotNullTo(out) { seenOf(it) }
            from = answer.long("next_from_message_id")
            if (messages.isEmpty() || from == 0L) return out
        }
        return out
    }

    internal fun seenOf(m: JsonObject): Seen? {
        val doc = CloudTd.document(m)?.takeIf { m.obj("sending_state") == null } ?: return null
        val caption = m.obj("content")?.obj("caption")?.str("text").orEmpty()
        return Seen(m.long("id"), caption, doc.obj("remote")?.str("id").orEmpty(), doc.long("size"))
    }

    /**
     * Pure: the files in chat [chatId] that [have] doesn't list yet. Parts are grouped by their set id; a set is a file
     * only when every part is there. A copy (Files → Copy) carries the same set id, so the k-th message of every part
     * number is the k-th file. A sealed (TDENC2) file is bigger in Telegram than its plain size in the tag.
     */
    fun entries(chatId: Long, seen: List<Seen>, have: CloudIndexData, account: String, now: Long): List<CloudEntry> {
        val known = have.entries.filter { it.chatId == chatId }.flatMap { e -> e.parts.map { it.messageId } }.toSet()
        val tagged = seen.filter { it.messageId !in known }.mapNotNull { s -> CloudSplit.parse(s.caption)?.let { it to s } }
        return tagged.groupBy { it.first.setId }.flatMap { (setId, list) ->
            val count = list.first().first.count
            val total = list.first().first.total
            val byIndex = (0 until count).map { i -> list.filter { it.first.index == i && it.first.count == count }.map { it.second }.sortedBy { it.messageId } }
            val files = byIndex.minOf { it.size }
            (0 until files).map { k ->
                val parts = byIndex.map { it[k] }
                val name = parts.first().caption.lineSequence().first().trim().takeIf { CloudSplit.parse(it) == null }.orEmpty().replace(PART_SUFFIX, "")
                val ext = name.substringAfterLast('.', "").takeIf { it.length in 1..5 && it.all(Char::isLetterOrDigit) }.orEmpty()
                CloudEntry(
                    id = "tg-$chatId-${parts.first().messageId}", name = CloudNaming.sanitize(CloudNaming.withoutExt(name, ext), ext), chatId = chatId,
                    parts = parts.map { CloudPart(it.messageId, it.remoteId, it.size) }, size = total, encrypted = parts.sumOf { it.size } > total,
                    mime = mimeOf(ext), addedAt = now, setId = setId, account = account,
                )
            }
        }
    }

    private fun mimeOf(ext: String): String = dev.asfakul.yumeiro.online.download.CloudSave.mimeOf(ext, dev.asfakul.yumeiro.online.download.OnlineDownloads.Kind.LINK)
        ?: runCatching { android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase()) }.getOrNull() ?: "application/octet-stream"
}
