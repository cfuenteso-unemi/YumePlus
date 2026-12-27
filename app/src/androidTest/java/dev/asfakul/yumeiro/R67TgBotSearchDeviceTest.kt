/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.telegram.td.TdHub
import dev.asfakul.yumeiro.online.telegram.td.TdJson
import dev.asfakul.yumeiro.online.telegram.td.TdTransport
import dev.asfakul.yumeiro.online.telegram.td.TgBotSearch
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.online.telegram.td.type
import dev.asfakul.yumeiro.ui.screens.sites.BotActions
import dev.asfakul.yumeiro.ui.screens.sites.TgBotSearchPage
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * 22-Dec #3 "TG bot search" on a phone / TV emulator: the user adds a bot (@FileBot), types a movie name and presses
 * search. Yumeiro's bot engine talks to a scripted TDLib (the same JSON TDLib sends): it sends the query to the bot's
 * chat, reads the bot's answer (a text and two buttons, one an ad link that must not show), the user presses
 * "Dune 720p", the engine answers the callback and the video the bot then sends appears and plays. A real account
 * and real bots are MANUAL_TESTS M67-3. Fail-before: old code has no bot search at all. Log tag R67_BOTS, RESULT_BOTS PASS.
 */
@RunWith(AndroidJUnit4::class)
class R67TgBotSearchDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R67_BOTS", s)
    private val bot = 502L

    private val history = CopyOnWriteArrayList<JsonObject>()
    private val sent = CopyOnWriteArrayList<String>()

    private fun video(id: Int, name: String) = buildJsonObject {
        put("@type", "video"); put("file_name", name); put("mime_type", "video/mp4"); put("duration", 5400); put("width", 1280); put("height", 720)
        put("video", buildJsonObject { put("@type", "file"); put("id", id); put("size", 900_000_000L) })
    }
    private fun msg(id: Long, sender: Long, content: JsonObject, markup: JsonObject? = null) = buildJsonObject {
        put("@type", "message"); put("id", id); put("chat_id", bot); put("date", 1L); put("content", content)
        put("sender_id", buildJsonObject { put("@type", "messageSenderUser"); put("user_id", sender) })
        markup?.let { put("reply_markup", it) }
    }
    private fun button(text: String, type: JsonObject) = buildJsonObject { put("@type", "inlineKeyboardButton"); put("text", text); put("type", type) }

    private fun answer(req: JsonObject): JsonObject = when (req.type()) {
        "searchPublicChat", "getChat" -> buildJsonObject {
            put("@type", "chat"); put("id", bot); put("type", buildJsonObject { put("@type", "chatTypePrivate"); put("user_id", bot) })
        }
        "getUser" -> buildJsonObject { put("@type", "user"); put("id", bot); put("type", buildJsonObject { put("@type", "userTypeBot"); put("is_inline", false) }) }
        "getChatHistory" -> buildJsonObject { put("@type", "messages"); put("messages", buildJsonArray { history.reversed().forEach { add(it) } }) }
        "sendMessage" -> {
            history += msg(11, 1, buildJsonObject { put("@type", "messageText"); put("text", buildJsonObject { put("text", req.toString()) }) })
            history += msg(12, bot, buildJsonObject { put("@type", "messageText"); put("text", buildJsonObject { put("text", "Found 1 file for dune") }) },
                buildJsonObject {
                    put("@type", "replyMarkupInlineKeyboard")
                    put("rows", buildJsonArray { add(buildJsonArray {
                        add(button("Dune 720p", buildJsonObject { put("@type", "inlineKeyboardButtonTypeCallback"); put("data", "ZjE=") }))
                        add(button("Casino bonus", buildJsonObject { put("@type", "inlineKeyboardButtonTypeUrl"); put("url", "https://casino.example/x") }))
                    }) })
                })
            history.last()
        }
        "getCallbackQueryAnswer" -> {
            history += msg(13, bot, buildJsonObject { put("@type", "messageVideo"); put("video", video(72, "Dune.720p.mp4")); put("caption", buildJsonObject { put("text", "Dune (2021) 720p") }) })
            buildJsonObject { put("@type", "callbackQueryAnswer"); put("text", "") }
        }
        "getMessage" -> history.first { (it["id"] as JsonPrimitive).content == "12" }
        else -> buildJsonObject { put("@type", "ok") }
    }

    private inner class Scripted : TdTransport {
        private val queue = LinkedBlockingQueue<String>()
        override fun createClientId(): Int = 1
        override fun send(clientId: Int, request: String) {
            val o = TdJson.parseToJsonElement(request).jsonObject
            sent += o.type() + (if (o.type() == "sendMessage") ":" + o.toString() else "")
            val a = answer(o)
            queue.put(JsonObject(a + ("@extra" to o["@extra"]!!) + ("@client_id" to JsonPrimitive(clientId))).toString())
        }
        override fun receive(timeoutSeconds: Double): String? = queue.poll((timeoutSeconds * 1000).toLong(), TimeUnit.MILLISECONDS)
        override fun execute(request: String): String? = null
    }

    private fun waitFor(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        runCatching { compose.waitUntil(ms) { ok() } }.onFailure { throw AssertionError("timed out: $what · sent=$sent") }
    }

    @Test fun addABotSearchPressItsButtonAndPlayTheVideo() {
        dev.asfakul.yumeiro.profiles.Profiles.init(ctx)
        TgBotSearch.Bots.load(ctx)
        TgBotSearch.Bots.list.value.forEach { TgBotSearch.Bots.remove(ctx, it) }
        val client = TdHub(Scripted(), pollSeconds = 0.2).newClient()
        val engine = TgBotSearch(client, replyMs = 10_000, pollMs = 300)
        val played = CopyOnWriteArrayList<Pair<TgVideo, String>>()
        val saved = CopyOnWriteArrayList<Int>()
        compose.setContent {
            dev.asfakul.yumeiro.ui.theme.MTPlayerTheme {
                Box(Modifier.fillMaxSize().background(dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.background)) {
                    val bots by TgBotSearch.Bots.list.collectAsState()
                    TgBotSearchPage(bots, BotActions(
                        add = { TgBotSearch.Bots.add(ctx, it) }, remove = { TgBotSearch.Bots.remove(ctx, it) },
                        search = { b, q -> engine.search(b, q) }, press = { h -> engine.press(h.bot, h.button!!) },
                        thumb = { null }, open = { v, b, save -> if (save) saved += v.fileId else played += v to b },
                    ), onBack = {})
                }
            }
        }
        // 1. A bad name is refused in the sheet; @FileBot is added and shows as a chip (saved for this profile).
        compose.onNodeWithTag("tg_bot_add_open").performClick()
        waitFor("add sheet") { compose.onAllNodesWithTag("tg_bot_add_field").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("tg_bot_add_field").performTextInput("not a bot")
        compose.onNodeWithTag("tg_bot_add_add").performClick()
        waitFor("bad name refused") { compose.onAllNodesWithTag("tg_bot_add_error").fetchSemanticsNodes().isNotEmpty() }
        log("bad name refused")
        compose.onNodeWithTag("tg_bot_add_field").performTextClearance()
        compose.onNodeWithTag("tg_bot_add_field").performTextInput("https://t.me/FileBot")
        compose.onNodeWithTag("tg_bot_add_add").performClick()
        waitFor("chip") { compose.onAllNodesWithTag("tg_bot_chip_FileBot").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("FileBot"), TgBotSearch.Bots.list.value)
        log("bot added: ${TgBotSearch.Bots.list.value}")

        // 2. Search: the query goes to the bot's chat, the bot's text and its real button show, the ad link does not.
        compose.onNodeWithTag("tg_search_field").performTextInput("dune")
        compose.onNodeWithTag("tg_search_field").performImeAction()
        waitFor("bot answer") { compose.onAllNodesWithText("Found 1 file for dune").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("query sent to the bot: $sent", sent.any { it.startsWith("sendMessage:") && it.contains("\"text\":\"dune\"") && it.contains("\"chat_id\":$bot") })
        waitFor("button") { compose.onAllNodesWithText("Dune 720p").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("ad link hidden", compose.onAllNodesWithText("Casino bonus").fetchSemanticsNodes().isEmpty())
        log("answer shown, ad link hidden")

        // 3. Press the bot's button: the callback is answered and the video the bot sends appears and plays.
        compose.onAllNodesWithText("Dune 720p")[0].performClick()
        waitFor("video tile") { videoTile() != null }
        assertTrue("callback answered: $sent", sent.contains("getCallbackQueryAnswer"))
        compose.onNodeWithTag(videoTile()!!).performClick()
        waitFor("played") { played.isNotEmpty() }
        val (v, from) = played[0]
        assertEquals(72, v.fileId); assertEquals(13L, v.messageId); assertEquals(bot, v.chatId); assertEquals("FileBot", from)
        log("played file ${v.fileId} from @$from")
        // The same tile offers download (item 16 B: stream or download).
        compose.onNodeWithTag("tg_download_13").performClick()
        waitFor("download") { saved.contains(72) }
        log("download offered and started for file 72")

        // 4. Removing the chip forgets the bot.
        compose.onNodeWithTag("tg_bot_chip_FileBot").performClick()
        waitFor("chip gone") { TgBotSearch.Bots.list.value.isEmpty() }
        log("RESULT_BOTS PASS")
    }

    private fun videoTile(): String? = ((0..20).map { "tg_bot_video_$it" } + "tg_video_13").firstOrNull { compose.onAllNodesWithTag(it).fetchSemanticsNodes().isNotEmpty() }
}
