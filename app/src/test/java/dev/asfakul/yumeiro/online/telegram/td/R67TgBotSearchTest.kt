/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** 22-Dec item 3: searching movies through the account's Telegram bots (inline bots and chat / file bots). */
class R67TgBotSearchTest {
    private val inlineBot = 501L
    private val chatBot = 502L

    private fun videoFile(id: Int, name: String) = buildJsonObject {
        put("@type", "video"); put("file_name", name); put("mime_type", "video/mp4"); put("duration", 5400); put("width", 1280); put("height", 720)
        put("video", buildJsonObject { put("@type", "file"); put("id", id); put("size", 900_000_000L) })
    }

    private fun chat(id: Long) = buildJsonObject {
        put("@type", "chat"); put("id", id); put("title", "bot")
        put("type", buildJsonObject { put("@type", "chatTypePrivate"); put("user_id", id) })
    }

    private fun msg(id: Long, sender: Long, content: JsonObject, markup: JsonObject? = null) = buildJsonObject {
        put("@type", "message"); put("id", id); put("chat_id", chatBot); put("date", 1L); put("content", content)
        put("sender_id", buildJsonObject { put("@type", "messageSenderUser"); put("user_id", sender) })
        markup?.let { put("reply_markup", it) }
    }

    private fun keyboard(vararg b: Pair<String, JsonObject>) = buildJsonObject {
        put("@type", "replyMarkupInlineKeyboard")
        put("rows", buildJsonArray { add(buildJsonArray { b.forEach { (t, type) -> add(buildJsonObject { put("@type", "inlineKeyboardButton"); put("text", t); put("type", type) }) } }) })
    }

    /** A scripted account: @InlineFlix answers inline; @FileBot answers a typed query with a list and a 720p button. */
    private fun account(history: CopyOnWriteArrayList<JsonObject>): Pair<FakeTd, TdClient> {
        val td = FakeTd { req ->
            fun ans(o: JsonObject) = listOf(JsonObject(o + ("@extra" to req["@extra"]!!)))
            when (req.type()) {
                "searchPublicChat" -> when (req.str("username")) {
                    "InlineFlix" -> ans(chat(inlineBot)); "FileBot" -> ans(chat(chatBot))
                    "durov" -> ans(buildJsonObject { put("@type", "chat"); put("id", 9L); put("type", buildJsonObject { put("@type", "chatTypePrivate"); put("user_id", 9L) }) })
                    else -> listOf(FakeTd.error(req, 400, "USERNAME_NOT_OCCUPIED"))
                }
                "getUser" -> {
                    val id = req["user_id"]!!.jsonPrimitive.long
                    ans(buildJsonObject {
                        put("@type", "user"); put("id", id)
                        put("type", if (id == 9L) buildJsonObject { put("@type", "userTypeRegular") } else buildJsonObject { put("@type", "userTypeBot"); put("is_inline", id == inlineBot) })
                    })
                }
                "getInlineQueryResults" -> ans(buildJsonObject {
                    put("@type", "inlineQueryResults")
                    put("results", buildJsonArray {
                        add(buildJsonObject { put("@type", "inlineQueryResultVideo"); put("id", "a"); put("title", "Dune Part Two (2024) 1080p"); put("description", "2.1 GB"); put("video", videoFile(71, "dune2.mkv")) })
                        add(buildJsonObject { put("@type", "inlineQueryResultArticle"); put("id", "b"); put("title", "Join our channel") })
                    })
                })
                "getChat" -> ans(chat(req["chat_id"]!!.jsonPrimitive.long))
                "getChatHistory" -> ans(buildJsonObject { put("@type", "messages"); put("messages", buildJsonArray { history.reversed().forEach { add(it) } }) })
                "sendMessage" -> {
                    val me = msg(11, 1, buildJsonObject { put("@type", "messageText"); put("text", buildJsonObject { put("text", "dune") }) })
                    history += me
                    history += msg(12, chatBot, buildJsonObject { put("@type", "messageText"); put("text", buildJsonObject { put("text", "Found 2 files for dune") }) },
                        keyboard("Dune 720p" to buildJsonObject { put("@type", "inlineKeyboardButtonTypeCallback"); put("data", "ZjE=") },
                            "Ad: casino" to buildJsonObject { put("@type", "inlineKeyboardButtonTypeUrl"); put("url", "https://casino.example/x") },
                            "Get file" to buildJsonObject { put("@type", "inlineKeyboardButtonTypeUrl"); put("url", "https://t.me/FileBot?start=f2") }))
                    ans(me)
                }
                "getCallbackQueryAnswer" -> {
                    history += msg(13, chatBot, buildJsonObject { put("@type", "messageVideo"); put("video", videoFile(72, "Dune.720p.mp4")); put("caption", buildJsonObject { put("text", "Dune 720p") }) })
                    ans(buildJsonObject { put("@type", "callbackQueryAnswer"); put("text", "") })
                }
                "getMessage" -> ans(history.first { it.long("id") == 12L })
                else -> listOf(FakeTd.ok(req))
            }
        }
        return td to TdHub(td, pollSeconds = 0.05).newClient()
    }

    @Test fun inlineBotVideosPlayAndArticlesAreSkipped() = runBlocking {
        val (_, c) = account(CopyOnWriteArrayList())
        val hits = TgBotSearch(c, replyMs = 3_000, pollMs = 50).search(listOf("@InlineFlix"), "dune")
        assertEquals(1, hits.size)
        val v = hits[0].video!!
        assertEquals("Dune Part Two (2024) 1080p", hits[0].title)
        assertEquals(71, v.fileId); assertEquals(inlineBot, v.chatId); assertEquals("InlineFlix", hits[0].bot)
    }

    @Test fun chatBotGetsTheQueryAndItsButtonsLeadToTheVideo() = runBlocking {
        val history = CopyOnWriteArrayList<JsonObject>()
        val (td, c) = account(history)
        val engine = TgBotSearch(c, replyMs = 8_000, pollMs = 50)
        val hits = engine.search(listOf("t.me/FileBot"), "dune")
        val sent = td.sent.first { it.type() == "sendMessage" }
        assertEquals(chatBot, sent["chat_id"]!!.jsonPrimitive.long)
        assertTrue(sent.toString().contains("\"text\":\"dune\""))
        assertEquals("Found 2 files for dune", hits[0].title)
        // Only buttons that lead somewhere in Telegram: the casino link is not one.
        assertEquals(listOf("Dune 720p", "Get file"), hits.mapNotNull { it.button?.text })
        val after = engine.press("FileBot", hits.first { it.button?.text == "Dune 720p" }.button!!)
        val cb = td.sent.first { it.type() == "getCallbackQueryAnswer" }
        assertTrue(cb.toString().contains("ZjE="))
        val video = after.first { it.video != null }.video!!
        assertEquals(72, video.fileId); assertEquals(13L, video.messageId)
    }

    @Test fun aStartLinkButtonSendsStart() = runBlocking {
        val history = CopyOnWriteArrayList<JsonObject>()
        val (td, c) = account(history)
        val engine = TgBotSearch(c, replyMs = 1_000, pollMs = 50)
        val hits = engine.search(listOf("FileBot"), "dune")
        engine.press("FileBot", hits.first { it.button?.text == "Get file" }.button!!)
        val start = td.sent.first { it.type() == "sendBotStartMessage" }
        assertEquals("f2", start.str("parameter")); assertEquals(chatBot, start["bot_user_id"]!!.jsonPrimitive.long)
    }

    @Test fun notABotAndUnknownNamesSayWhyAndTheOthersStillAnswer() = runBlocking {
        val (_, c) = account(CopyOnWriteArrayList())
        val hits = TgBotSearch(c, replyMs = 1_000, pollMs = 50).search(listOf("durov", "NoSuchBot1", "InlineFlix"), "dune")
        assertEquals("@durov isn't a Telegram bot", hits[0].title)
        assertEquals("@NoSuchBot1 didn't answer", hits[1].title)
        assertEquals(71, hits[2].video!!.fileId)
    }

    @Test fun names() {
        assertEquals("MovieBot", TgBotSearch.cleanName("@MovieBot"))
        assertEquals("MovieBot", TgBotSearch.cleanName("https://t.me/MovieBot?start=x"))
        assertEquals("MovieBot", TgBotSearch.cleanName(" telegram.me/MovieBot "))
        assertNull(TgBotSearch.cleanName("bad name"))
        assertNull(TgBotSearch.cleanName("ab"))
        assertEquals("MovieBot" to "a b", TgBotSearch.startParameter("https://t.me/MovieBot?start=a%20b"))
        assertNull(TgBotSearch.startParameter("https://t.me/MovieBot"))
        assertTrue(TgBotSearch.isTelegramPost("https://t.me/c/123/45"))
        assertTrue(TgBotSearch.isTelegramPost("t.me/somechannel/9"))
        assertTrue(!TgBotSearch.isTelegramPost("https://casino.example/x/9"))
    }
}
