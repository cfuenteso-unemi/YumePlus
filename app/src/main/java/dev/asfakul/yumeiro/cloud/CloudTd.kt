/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import dev.asfakul.yumeiro.online.telegram.td.TdClient
import dev.asfakul.yumeiro.online.telegram.td.TdException
import dev.asfakul.yumeiro.online.telegram.td.int
import dev.asfakul.yumeiro.online.telegram.td.long
import dev.asfakul.yumeiro.online.telegram.td.obj
import dev.asfakul.yumeiro.online.telegram.td.str
import dev.asfakul.yumeiro.online.telegram.td.type
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * r53 item 27 (4, 8, 11): YTG Cloud's Telegram calls, on the Telegram tab's own TDLib client (no second MTProto
 * stack). Files go to Saved Messages or a channel the account owns or runs; each message is one part with a
 * "TDMP1 <set> <n>/<count> <bytes>" caption line, so a part can always be found again.
 */
class CloudTd(internal val client: TdClient) {
    /** A channel the account can post to. */
    data class Channel(val chatId: Long, val title: String)

    /** Telegram asked us to slow down: wait [seconds] (FLOOD_WAIT / 429). */
    class Cooldown(val seconds: Int) : Exception("Telegram asked to wait $seconds s")

    suspend fun savedMessages(): Long {
        val me = client.call("getMe").long("id")
        return client.call("createPrivateChat") { put("user_id", me); put("force", true) }.long("id")
    }

    /** Channels the account created or runs with the right to post (folders for YTG Cloud). */
    suspend fun ownChannels(): List<Channel> {
        val ids = (client.call("getChats") { putJsonObject("chat_list") { put("@type", "chatListMain") }; put("limit", 200) }["chat_ids"] as? JsonArray).orEmpty()
        return ids.mapNotNull { id ->
            runCatching {
                val chat = client.call("getChat") { put("chat_id", id.toString().toLong()) }
                val t = chat.obj("type") ?: return@runCatching null
                if (t.type() != "chatTypeSupergroup" || t.str("is_channel") != "true") return@runCatching null
                val sg = client.call("getSupergroup") { put("supergroup_id", t.long("supergroup_id")) }
                val st = sg.obj("status")
                val ok = st?.type() == "chatMemberStatusCreator" || (st?.type() == "chatMemberStatusAdministrator" && st.obj("rights")?.str("can_post_messages") == "true")
                if (ok) Channel(chat.long("id"), chat.str("title")) else null
            }.getOrNull()
        }
    }

    data class Sent(val messageId: Long, val remoteFileId: String, val size: Long)

    /** r55 item 27 (8): a JPEG picture (at most 320 px a side, its own size) shown on the file in Telegram. */
    data class Thumb(val path: String, val width: Int, val height: Int)

    /** One document to send: the local [path], its [caption], the [setTag] that finds it again, an optional [thumb]. */
    data class Doc(val path: String, val caption: String, val setTag: String, val thumb: Thumb? = null)

    /**
     * Uploads [doc] as a document; returns the final message. [onProgress] gets uploaded bytes. Throws [Cooldown]
     * when Telegram asks to wait, [TdException] for other refusals.
     */

    suspend fun sendFile(chatId: Long, doc: Doc, onProgress: (Long) -> Unit = {}): Sent = coroutineScope {
        val done = CompletableDeferred<JsonObject>()
        var tempId = 0L
        var fileId = 0
        // r56: every send result seen while waiting, by temporary id: one that came before sendMessage answered (a fast
        // failure) was dropped and the send waited for ever.
        val results = java.util.concurrent.ConcurrentHashMap<Long, JsonObject>()
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            client.updates.collect { u ->
                if (u.type() == "updateMessageSendSucceeded" || u.type() == "updateMessageSendFailed") results[u.long("old_message_id")] = u
                onSendUpdate(u, tempId, fileId, done, onProgress)
            }
        }
        var sent = false
        try {
            val temp = client.call("sendMessage") {
                put("chat_id", chatId)
                putJsonObject("input_message_content") { documentContent(doc.path, doc.caption, doc.thumb) }
            }
            tempId = temp.long("id")
            fileId = document(temp)?.int("id") ?: 0
            // The answer can come before the watcher saw the id: a message that is already sent has no sending state.
            if (temp.obj("sending_state") == null) done.complete(temp)
            results[tempId]?.let { onSendUpdate(it, tempId, fileId, done, onProgress) }
            val msg = awaitSent(done, chatId, doc.setTag)
            val sentDoc = document(msg)
            sent = true
            Sent(msg.long("id"), sentDoc?.obj("remote")?.str("id").orEmpty(), sentDoc?.long("size") ?: 0L)
        } finally {
            watcher.cancel()
            // r56: a stopped or refused send leaves nothing behind. TDLib keeps an unsent message and sends it again
            // after a restart, so the retry's own send made a second copy of the part (or a failed message stayed).
            // A failed send has a new id of its own (updateMessageSendFailed.message).
            val failedId = results[tempId]?.takeIf { it.type() == "updateMessageSendFailed" }?.obj("message")?.long("id") ?: 0L
            val left = listOf(tempId, failedId).filter { it != 0L }.distinct()
            if (!sent && left.isNotEmpty()) withContext(NonCancellable) { runCatching { delete(chatId, left) } }
        }
    }

    /** r56: the chat's newest messages (part tags are looked up here). */
    suspend fun recent(chatId: Long): List<JsonObject> = runCatching {
        val h = client.call("getChatHistory") { put("chat_id", chatId); put("from_message_id", 0); put("offset", 0); put("limit", RECENT); put("only_local", false) }
        (h["messages"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    }.getOrDefault(emptyList())

    /** One TDLib update while [sendFile] waits: the send finished or failed, or the upload moved on. */
    private fun onSendUpdate(u: JsonObject, tempId: Long, fileId: Int, done: CompletableDeferred<JsonObject>, onProgress: (Long) -> Unit) {
        val ours = tempId != 0L && u.long("old_message_id") == tempId
        when (u.type()) {
            "updateMessageSendSucceeded" -> if (ours) done.complete(u.obj("message") ?: JsonObject(emptyMap()))
            "updateMessageSendFailed" -> if (ours) done.completeExceptionally(failure(u.obj("error")))
            "updateFile" -> u.obj("file")?.takeIf { fileId != 0 && it.int("id") == fileId }?.let { onProgress(it.obj("remote")?.long("uploaded_size") ?: 0L) }
        }
    }

    /** Waits for the send; if the update was missed, finds the message by its TDMP1 tag in the chat's newest posts. */
    private suspend fun awaitSent(done: CompletableDeferred<JsonObject>, chatId: Long, setTag: String, exclude: Set<Long> = emptySet()): JsonObject {
        while (true) {
            withTimeoutOrNull(POLL_MS) { done.await() }?.let { return it }
            recent(chatId).firstOrNull { m ->
                m.long("id") !in exclude && m.obj("sending_state") == null && m.obj("content")?.obj("caption")?.str("text")?.contains(setTag) == true
            }?.let { return it }
        }
    }

    suspend fun delete(chatId: Long, messageIds: List<Long>) {
        if (messageIds.isEmpty()) return
        client.call("deleteMessages") { put("chat_id", chatId); putJsonArray("message_ids") { messageIds.forEach { add(it) } }; put("revoke", true) }
    }

    /** Copies one part (no "forwarded" mark) to [toChat]; returns the new message id. */
    suspend fun copy(fromChat: Long, id: Long, toChat: Long, tag: String): Long = coroutineScope {
        val done = CompletableDeferred<JsonObject>()
        var tempId = 0L
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            client.updates.collect { u ->
                if (tempId == 0L || u.long("old_message_id") != tempId) return@collect
                if (u.type() == "updateMessageSendSucceeded") done.complete(u.obj("message") ?: JsonObject(emptyMap()))
                if (u.type() == "updateMessageSendFailed") done.completeExceptionally(failure(u.obj("error")))
            }
        }
        try {
            val m = client.call("forwardMessages") {
                put("chat_id", toChat); put("from_chat_id", fromChat)
                putJsonArray("message_ids") { add(id) }
                put("send_copy", true)
            }
            val temp = (m["messages"] as? JsonArray)?.firstOrNull() as? JsonObject ?: throw TdException(400, "Copy failed")
            tempId = temp.long("id")
            if (temp.obj("sending_state") == null) done.complete(temp)
            awaitSent(done, toChat, tag, exclude = setOf(id)).long("id")
        } finally {
            watcher.cancel()
        }
    }

    /** Puts [name] on the caption's first line, keeping its TDMP1 tag line. */
    suspend fun renameCaption(chatId: Long, messageId: Long, name: String) {
        val old = client.call("getMessage") { put("chat_id", chatId); put("message_id", messageId) }.obj("content")?.obj("caption")?.str("text").orEmpty()
        val tag = old.lines().firstOrNull { CloudSplit.parse(it) != null }.orEmpty()
        val text = if (tag.isEmpty()) name else name + "\n" + tag
        client.call("editMessageCaption") {
            put("chat_id", chatId); put("message_id", messageId)
            putJsonObject("caption") { put("@type", "formattedText"); put("text", text) }
        }
    }

    /** The current TDLib file of a part (file ids change between runs). */
    suspend fun fileOf(chatId: Long, messageId: Long): JsonObject? = runCatching {
        document(client.call("getMessage") { put("chat_id", chatId); put("message_id", messageId) })
    }.getOrNull()

    companion object {
        private const val POLL_MS = 60_000L
        /** Newest messages looked at for a part's tag (TDLib gives at most 100). */
        private const val RECENT = 50

        /**
         * The inputMessageDocument of one part (with its picture when there is one), in the TDLib 1.8.70 shape:
         * inputMessageDocument{document: inputDocument{document: InputFile, thumbnail, disable_content_type_detection}, caption}.
         * The older flat shape (InputFile straight under inputMessageDocument) reaches TDLib as "InputFile is not specified".
         */
        internal fun kotlinx.serialization.json.JsonObjectBuilder.documentContent(path: String, caption: String, thumb: Thumb?) {
            put("@type", "inputMessageDocument")
            putJsonObject("document") {
                put("@type", "inputDocument")
                putJsonObject("document") { put("@type", "inputFileLocal"); put("path", path) }
                if (thumb != null) putJsonObject("thumbnail") {
                    put("@type", "inputThumbnail")
                    putJsonObject("thumbnail") { put("@type", "inputFileLocal"); put("path", thumb.path) }
                    put("width", thumb.width.coerceAtMost(THUMB_MAX)); put("height", thumb.height.coerceAtMost(THUMB_MAX))
                }
                put("disable_content_type_detection", true)
            }
            putJsonObject("caption") { put("@type", "formattedText"); put("text", caption) }
        }
        const val THUMB_MAX = 320

        internal fun document(m: JsonObject): JsonObject? = m.obj("content")?.obj("document")?.obj("document")

        /** "FLOOD_WAIT_42" / "Too Many Requests: retry after 42" → [Cooldown]; anything else → [TdException]. */
        internal fun failure(e: JsonObject?): Exception {
            val code = e?.int("code") ?: 500
            val msg = e?.str("message").orEmpty()
            return waitOf(code, msg)?.let(::Cooldown) ?: TdException(code, msg)
        }

        /** Seconds Telegram asked to wait, from a refusal; null when it isn't a rate limit. Pure. */
        fun waitOf(code: Int, message: String): Int? {
            if (code != 429 && !message.contains("FLOOD_WAIT")) return null
            return message.takeLastWhile { it.isDigit() }.toIntOrNull()?.coerceIn(1, 3600) ?: 30
        }

        /** Waits out a cooldown, then runs [block] again (at most [tries] times). */
        suspend fun <T> withCooldown(tries: Int = 5, onWait: (Int) -> Unit = {}, block: suspend () -> T): T {
            var left = tries
            while (true) {
                try { return block() } catch (c: Cooldown) {
                    if (--left <= 0) throw c
                    onWait(c.seconds); delay(c.seconds * 1000L)
                } catch (e: TdException) {
                    val s = waitOf(e.code, e.message)
                    if (s == null || --left <= 0) throw e
                    onWait(s); delay(s * 1000L)
                }
            }
        }
    }
}
