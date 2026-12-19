/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r56

import dev.asfakul.yumeiro.cloud.CloudEntry
import dev.asfakul.yumeiro.cloud.CloudIndexData
import dev.asfakul.yumeiro.cloud.CloudPart
import dev.asfakul.yumeiro.cloud.CloudRestore
import dev.asfakul.yumeiro.cloud.CloudSplit
import dev.asfakul.yumeiro.cloud.CloudTd
import dev.asfakul.yumeiro.online.telegram.td.FakeTd
import dev.asfakul.yumeiro.online.telegram.td.TdException
import dev.asfakul.yumeiro.online.telegram.td.TdHub
import dev.asfakul.yumeiro.online.telegram.td.type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.long
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r56 item 27: YTG Cloud's list back from Telegram (GAP-A) and no leftover parts from a stopped send (GAP-B). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R56CloudTest {
    private val chat = 77L

    private fun seen(id: Long, name: String, set: String, i: Int, n: Int, total: Long, size: Long) =
        CloudRestore.Seen(id, name + "\n" + CloudSplit.caption(set, i, n, total), "r$id", size)

    @Test fun theListComesBackFromTheCaptions() {
        val seen = listOf(
            // A plain file in two parts and a copy of it (Files -> Copy keeps the set id).
            seen(10, "Frieren - S01E02.mp4.tdmp1.001of002", "aaaaaa", 0, 2, 300, 200),
            seen(11, "Frieren - S01E02.mp4.tdmp1.002of002", "aaaaaa", 1, 2, 300, 100),
            seen(20, "Frieren - S01E02.mp4.tdmp1.001of002", "aaaaaa", 0, 2, 300, 200),
            seen(21, "Frieren - S01E02.mp4.tdmp1.002of002", "aaaaaa", 1, 2, 300, 100),
            // A sealed single file: bigger in Telegram than its plain size.
            seen(30, "Secret.mkv", "bbbbbb", 0, 1, 1000, 1052),
            // Half a set (part 2 missing): not a file.
            seen(40, "Half.mp4.tdmp1.001of002", "cccccc", 0, 2, 500, 400),
            // Already in the index.
            seen(50, "Known.mp4", "dddddd", 0, 1, 9, 9),
            // Not a part at all.
            CloudRestore.Seen(60, "holiday.pdf", "r60", 5),
        )
        val have = CloudIndexData(listOf(CloudEntry("k", "Known.mp4", chatId = chat, parts = listOf(CloudPart(50, "", 9)), size = 9)))
        val got = CloudRestore.entries(chat, seen, have, account = "main", now = 1).sortedBy { it.parts.first().messageId }
        assertEquals(listOf(10L, 20L, 30L), got.map { it.parts.first().messageId })
        val (a, copy, sealed) = got
        assertEquals("Frieren - S01E02.mp4", a.name)
        assertEquals(listOf(10L, 11L), a.parts.map { it.messageId })
        assertEquals(listOf(20L, 21L), copy.parts.map { it.messageId })
        assertEquals(300L, a.size); assertFalse(a.encrypted); assertEquals("video/mp4", a.mime); assertEquals("aaaaaa", a.setId)
        assertTrue(sealed.encrypted); assertEquals("Secret.mkv", sealed.name); assertEquals("video/x-matroska", sealed.mime)
        assertTrue(got.all { it.chatId == chat && it.account == "main" })
        assertTrue("ids are unique", got.map { it.id }.toSet().size == got.size)
        // A second run adds nothing.
        val after = CloudIndexData(have.entries + got)
        assertTrue(CloudRestore.entries(chat, seen, after, "main", 2).isEmpty())
    }

    private fun msg(id: Long, pending: Boolean, caption: String = "x") = buildJsonObject {
        put("@type", "message"); put("id", id)
        if (pending) putJsonObject("sending_state") { put("@type", "messageSendingStatePending") }
        putJsonObject("content") {
            put("@type", "messageDocument")
            putJsonObject("caption") { put("@type", "formattedText"); put("text", caption) }
            putJsonObject("document") { put("@type", "document"); putJsonObject("document") { put("@type", "file"); put("id", 5); put("size", 9) } }
        }
    }

    @Test fun anUnsentPartIsNotListed() {
        assertNull(CloudRestore.seenOf(msg(1, pending = true, caption = "a\nTDMP1 abcdef 1/1 9")))
        assertEquals(9L, CloudRestore.seenOf(msg(2, pending = false, caption = "a\nTDMP1 abcdef 1/1 9"))?.size)
    }

    private fun answer(req: JsonObject, o: JsonObject) = JsonObject(o + ("@extra" to req["@extra"]!!))
    private fun deleted(td: FakeTd): List<Long> = td.sent.filter { it.type() == "deleteMessages" }
        .flatMap { (it["message_ids"] as JsonArray).map { id -> id.jsonPrimitive.long } }
    private val doc = CloudTd.Doc("/nowhere/p0", "n\nTDMP1 abcdef 1/1 9", "TDMP1 abcdef 1/1 9")

    @Test fun aStoppedSendTakesItsMessageBack() = runBlocking<Unit> {
        // Before r56 the pending message stayed; TDLib sends it again after a restart, next to the retry's own copy.
        val td = FakeTd { req ->
            when (req.type()) {
                "sendMessage" -> listOf(answer(req, msg(100, pending = true)))
                "deleteMessages" -> listOf(FakeTd.ok(req))
                else -> emptyList()
            }
        }
        val client = TdHub(td, pollSeconds = 0.02).newClient()
        val job = launch(Dispatchers.Default) { CloudTd(client).sendFile(chat, doc) }
        withTimeout(5_000) { while (td.sent.none { it.type() == "sendMessage" }) delay(20) }
        delay(400)
        job.cancelAndJoin()
        withTimeout(5_000) { while (deleted(td).isEmpty()) delay(20) }
        assertEquals(listOf(100L), deleted(td))
    }

    @Test fun aFastFailureIsSeenAndLeavesNoFailedMessage() = runBlocking<Unit> {
        // The failure came with the answer, before the temporary id was known: it used to be dropped (endless wait).
        val td = FakeTd { req ->
            when (req.type()) {
                "sendMessage" -> listOf(
                    buildJsonObject {
                        put("@type", "updateMessageSendFailed"); put("old_message_id", 100)
                        put("message", msg(101, pending = false))
                        putJsonObject("error") { put("@type", "error"); put("code", 400); put("message", "FILE_PART_0_MISSING") }
                    },
                    answer(req, msg(100, pending = true)),
                )
                "deleteMessages" -> listOf(FakeTd.ok(req))
                else -> emptyList()
            }
        }
        val client = TdHub(td, pollSeconds = 0.02).newClient()
        val failure = withTimeout(10_000) { runCatching { CloudTd(client).sendFile(chat, doc) }.exceptionOrNull() }
        assertTrue("got $failure", failure is TdException)
        assertEquals(listOf(100L, 101L), deleted(td))
    }
}
