/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import android.content.Context
import dev.asfakul.yumeiro.profiles.Profiles
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 22-Dec item 3: search movies and videos through the user's Telegram bots from inside Yumeiro (signed-in account).
 *
 * Two kinds of bot, as Telegram has them:
 *  - inline bots (`@bot query` in any chat): asked with getInlineQueryResults; their video and video-file results
 *    play at once (the files are already on Telegram's servers);
 *  - chat bots (file / movie search bots): the query is sent to the bot's chat as the user would type it, and the
 *    bot's answers for the next [REPLY_MS] are read: videos play, buttons ("720p", "Next", t.me links,
 *    `?start=` links) are shown and pressed for the user, and what the bot sends then is read the same way.
 *
 * Nothing is sent anywhere but the bot the user added; the bot list is per profile.
 */
class TgBotSearch(private val client: TdClient, private val replyMs: Long = REPLY_MS, private val pollMs: Long = POLL_MS) {
    /** One row of results: a video that plays, or a bot button that leads on. */
    data class Hit(val bot: String, val title: String, val detail: String, val video: TgVideo? = null, val button: Button? = null)

    /** A bot's button. [data] for a callback button, [url] for a link button. */
    data class Button(val chatId: Long, val messageId: Long, val text: String, val data: String? = null, val url: String? = null)

    /** A bot of one search: its private chat, its user id and whether it answers inline queries. */
    internal data class Bot(val username: String, val chatId: Long, val userId: Long, val inline: Boolean)

    /** All bots asked together; a bot that fails or is not a bot gives a line saying so, the others still answer. */
    suspend fun search(bots: List<String>, query: String): List<Hit> = coroutineScope {
        val q = query.trim()
        if (q.isEmpty()) return@coroutineScope emptyList()
        bots.distinct().take(MAX_BOTS).map { name ->
            async {
                runCatching { one(name, q) }.getOrElse { e -> listOf(Hit(name, Words.failed(name), TgAuth.errorText(e))) }
            }
        }.awaitAll().flatten()
    }

    private suspend fun one(username: String, q: String): List<Hit> {
        val bot = resolve(username) ?: return listOf(Hit(username, Words.notABot(username), ""))
        // An inline bot with nothing inline, or a chat bot: the query is typed into its chat and its answers read.
        return (if (bot.inline) inline(bot, q) else emptyList()).ifEmpty {
            val from = lastMessageId(bot.chatId)
            client.call("sendMessage") {
                put("chat_id", bot.chatId)
                put("input_message_content", tdObject("inputMessageText") { put("text", tdObject("formattedText") { put("text", q) }) })
            }
            replies(bot, from).ifEmpty { listOf(Hit(bot.username, Words.noAnswer(bot.username), "")) }
        }
    }

    /** The bot behind [username] (with or without "@", or a t.me link); null when it is not a bot. */
    internal suspend fun resolve(username: String): Bot? {
        val name = cleanName(username) ?: return null
        val chat = client.call("searchPublicChat") { put("username", name) }
        val userId = chat.obj("type")?.takeIf { it.type() == "chatTypePrivate" }?.long("user_id") ?: 0L
        val kind = if (userId == 0L) null else client.call("getUser") { put("user_id", userId) }.obj("type")?.takeIf { it.type() == "userTypeBot" }
        return kind?.let { Bot(name, chat.long("id"), userId, it.bool("is_inline") || it.str("inline_query_placeholder").isNotBlank()) }
    }

    private suspend fun inline(bot: Bot, q: String): List<Hit> {
        val answer = client.call("getInlineQueryResults", timeoutMs = 20_000) {
            put("bot_user_id", bot.userId); put("chat_id", bot.chatId); put("query", q); put("offset", "")
        }
        return (answer["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { inlineHit(bot, it) }
    }

    private suspend fun lastMessageId(chatId: Long): Long = runCatching {
        val h = client.call("getChatHistory") { put("chat_id", chatId); put("from_message_id", 0L); put("offset", 0); put("limit", 1); put("only_local", false) }
        (h["messages"] as? JsonArray)?.firstOrNull()?.let { (it as? JsonObject)?.long("id") } ?: 0L
    }.getOrDefault(0L)

    /**
     * The bot's messages after [after], read until it has answered and gone quiet: [replyMs] at most, and
     * [QUIET_MS] after its last new message.
     */
    private suspend fun replies(bot: Bot, after: Long): List<Hit> {
        val seen = LinkedHashMap<Long, JsonObject>()
        var lastNew = 0L
        withTimeoutOrNull(replyMs) {
            var waited = 0L
            while (true) {
                delay(pollMs); waited += pollMs
                val page = client.call("getChatHistory") { put("chat_id", bot.chatId); put("from_message_id", 0L); put("offset", 0); put("limit", PAGE); put("only_local", false) }
                val fresh = (page["messages"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                    .filter { it.long("id") > after && fromBot(it, bot.userId) }
                var grew = false
                fresh.forEach { m -> if (seen.put(m.long("id"), m) != m) grew = true }
                if (grew) lastNew = waited
                if (seen.isNotEmpty() && waited - lastNew >= QUIET_MS) break
            }
        }
        return seen.values.sortedBy { it.long("id") }.flatMap { messageHits(bot.username, it, client) }
    }

    /** Presses a bot's button for the user; what the bot then sends (or edits) is read like an answer. */
    suspend fun press(botName: String, b: Button): List<Hit> {
        val bot = runCatching { client.call("getChat") { put("chat_id", b.chatId) } }.getOrNull()
            ?.obj("type")?.long("user_id")?.let { Bot(botName, b.chatId, it, false) } ?: return emptyList()
        return if (b.url != null) link(b.url, bot) else callback(bot, b)
    }

    private suspend fun callback(bot: Bot, b: Button): List<Hit> {
        val from = lastMessageId(b.chatId)
        runCatching {
            client.call("getCallbackQueryAnswer", timeoutMs = 20_000) {
                put("chat_id", b.chatId); put("message_id", b.messageId); put("payload", tdObject("callbackQueryPayloadData") { put("data", b.data.orEmpty()) })
            }
        }
        val after = replies(bot, from)
        // The bot may also edit the message with the button (a "page 2"): it is read again.
        val edited = runCatching { client.call("getMessage") { put("chat_id", b.chatId); put("message_id", b.messageId) } }.getOrNull()
            ?.let { messageHits(bot.username, it, client) }.orEmpty().filter { it.button?.text != b.text }
        return (after + edited).distinctBy { listOf(it.title, it.video?.fileId, it.button?.data, it.button?.url) }
    }

    /** A t.me link of a button: a post (plays), or the bot's own `?start=` link (sent as /start, then read). */
    private suspend fun link(url: String, bot: Bot): List<Hit> {
        val start = startParameter(url) ?: return post(url, bot)
        val target = if (start.first.equals(bot.username, true)) bot else resolve(start.first)
        return target?.let { t ->
            val from = lastMessageId(t.chatId)
            client.call("sendBotStartMessage") { put("bot_user_id", t.userId); put("chat_id", t.chatId); put("parameter", start.second) }
            replies(t, from)
        }.orEmpty()
    }

    /** A t.me post link: the video in it. */
    private suspend fun post(url: String, bot: Bot): List<Hit> {
        val info = if (isTelegramPost(url)) runCatching { client.call("getMessageLinkInfo") { put("url", url) } }.getOrNull() else null
        return info?.let { TgLibrary.videoOfLinkInfo(it) }?.let { listOf(Hit(bot.username, it.name, it.caption.lineSequence().firstOrNull().orEmpty(), video = it)) }.orEmpty()
    }

    companion object {
        const val REPLY_MS = 25_000L
        const val POLL_MS = 1_500L
        private const val QUIET_MS = 4_000L
        private const val PAGE = 30
        private const val MAX_BOTS = 8
        private const val MAX_BUTTONS = 12

        /** "@MovieBot", "MovieBot", "t.me/MovieBot" or "https://t.me/MovieBot?start=x" → "MovieBot"; null when not a name. Pure. */
        fun cleanName(raw: String): String? {
            val s = raw.trim().removePrefix("https://").removePrefix("http://").removePrefix("www.")
                .removePrefix("t.me/").removePrefix("telegram.me/").removePrefix("@").substringBefore('?').substringBefore('/')
            return s.takeIf { it.length in 4..40 && it.all { c -> c.isLetterOrDigit() || c == '_' } }
        }

        /** `t.me/Bot?start=abc` → ("Bot", "abc"). Pure. */
        fun startParameter(url: String): Pair<String, String>? {
            val p = url.substringAfter('?', "").split('&').firstOrNull { it.startsWith("start=") }?.removePrefix("start=")?.takeIf { it.isNotBlank() }
            val name = cleanName(url)
            return if (p == null || name == null) null else name to java.net.URLDecoder.decode(p, "UTF-8")
        }

        /** A public or private post link (t.me/channel/123, t.me/c/123/45). Pure. */
        fun isTelegramPost(url: String): Boolean = RX_POST.containsMatchIn(url)

        private val RX_POST = Regex("""^(https?://)?(t\.me|telegram\.me)/(c/\d+|[A-Za-z0-9_]{4,})/\d+""")

        internal fun fromBot(m: JsonObject, botUserId: Long): Boolean =
            m.obj("sender_id")?.let { it.type() == "messageSenderUser" && it.long("user_id") == botUserId } == true

        /** An inline result as a hit: a video / video file plays; anything else is skipped. Pure. */
        internal fun inlineHit(bot: Bot, r: JsonObject): Hit? {
            val content = when (r.type()) {
                "inlineQueryResultVideo" -> r.obj("video")?.let { v -> tdObjectOf("messageVideo", "video", v) }
                "inlineQueryResultDocument" -> r.obj("document")?.let { d -> tdObjectOf("messageDocument", "document", d) }
                "inlineQueryResultAnimation" -> r.obj("animation")?.let { a -> tdObjectOf("messageAnimation", "animation", a) }
                "inlineQueryResultAudio" -> r.obj("audio")?.let { a -> tdObjectOf("messageAudio", "audio", a) }
                else -> null
            }
            val title = r.str("title")
            val v = content?.let { c ->
                TgLibrary.parseVideo(buildJsonObject {
                    put("chat_id", bot.chatId); put("id", 0L); put("date", 0L)
                    put("content", JsonObject(c + ("caption" to buildJsonObject { put("text", title) })))
                })
            }
            return v?.let { Hit(bot.username, title.ifBlank { it.name }, r.str("description"), video = it) }
        }

        private fun tdObjectOf(type: String, key: String, value: JsonObject): JsonObject =
            buildJsonObject { put("@type", type); put(key, value) }

        /** One bot message: its video (if any), then its buttons; a text-only message is shown as a line. */
        internal fun messageHits(bot: String, m: JsonObject, client: TdClient? = null): List<Hit> {
            val out = ArrayList<Hit>()
            TgLibrary.parseVideo(m)?.let { v ->
                m.obj("content")?.let { c -> fileOfContent(c)?.let { f -> client?.remember(f) } }
                out += Hit(bot, v.caption.lineSequence().firstOrNull()?.trim()?.ifBlank { null } ?: v.name, sizeLine(v), video = v)
            }
            val buttons = buttonsOf(m)
            val text = m.obj("content")?.takeIf { it.type() == "messageText" }?.obj("text")?.str("text").orEmpty().trim()
            if (out.isEmpty() && text.isNotEmpty() && buttons.isEmpty()) out += Hit(bot, text.lineSequence().first().take(140), text.lines().drop(1).joinToString(" ").take(200))
            if (out.isEmpty() && text.isNotEmpty() && buttons.isNotEmpty()) out += Hit(bot, text.lineSequence().first().take(140), "")
            buttons.forEach { b -> out += Hit(bot, b.text, b.url.orEmpty(), button = b) }
            return out
        }

        private fun fileOfContent(c: JsonObject): JsonObject? = when (c.type()) {
            "messageVideo" -> c.obj("video")?.obj("video")
            "messageDocument" -> c.obj("document")?.obj("document")
            "messageAnimation" -> c.obj("animation")?.obj("animation")
            "messageAudio" -> c.obj("audio")?.obj("audio")
            else -> null
        }

        private fun sizeLine(v: TgVideo): String = listOfNotNull(
            v.name.takeIf { it != v.caption.lineSequence().firstOrNull()?.trim() },
            if (v.size > 0) "%.1f MB".format(java.util.Locale.US, v.size / 1_048_576.0) else null,
        ).joinToString(" · ")

        /** The inline-keyboard buttons of a bot message that lead somewhere: callbacks and links. Pure. */
        internal fun buttonsOf(m: JsonObject): List<Button> {
            val rows = m.obj("reply_markup")?.takeIf { it.type() == "replyMarkupInlineKeyboard" }?.get("rows") as? JsonArray ?: return emptyList()
            return rows.flatMap { (it as? JsonArray).orEmpty() }.mapNotNull { it as? JsonObject }.mapNotNull { b ->
                val t = b.obj("type") ?: return@mapNotNull null
                val text = b.str("text").trim().ifBlank { return@mapNotNull null }
                when (t.type()) {
                    "inlineKeyboardButtonTypeCallback" -> Button(m.long("chat_id"), m.long("id"), text, data = t.str("data"))
                    "inlineKeyboardButtonTypeUrl" -> t.str("url").takeIf { isTelegramPost(it) || startParameter(it) != null }
                        ?.let { Button(m.long("chat_id"), m.long("id"), text, url = it) }
                    else -> null
                }
            }.take(MAX_BUTTONS)
        }
    }

    /** The user's bots, per profile (names only). */
    object Bots {
        private val _list = MutableStateFlow<List<String>>(emptyList())
        val list: StateFlow<List<String>> = _list.asStateFlow()
        @Volatile private var loadedFor: String? = null

        private fun prefs(context: Context) = context.getSharedPreferences(Profiles.prefsName(context, "telegram_bots"), Context.MODE_PRIVATE)

        fun load(context: Context) {
            val name = Profiles.prefsName(context, "telegram_bots")
            if (loadedFor == name) return
            loadedFor = name
            _list.value = prefs(context).getString("bots", null).orEmpty().split(',').mapNotNull { cleanName(it) }.distinct()
        }

        /** Adds [raw] (any form [cleanName] reads); false when it isn't a bot name. */
        fun add(context: Context, raw: String): Boolean {
            load(context)
            val n = cleanName(raw) ?: return false
            if (_list.value.none { it.equals(n, true) }) save(context, (_list.value + n).takeLast(MAX_BOTS))
            return true
        }

        fun remove(context: Context, name: String) { load(context); save(context, _list.value.filterNot { it.equals(name, true) }) }

        private fun save(context: Context, v: List<String>) { _list.value = v; prefs(context).edit().putString("bots", v.joinToString(",")).apply() }
    }

    /** What the search page says. */
    object Words {
        fun failed(bot: String) = dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.tg_bot_failed, "@%1\$s didn't answer", bot)
        fun notABot(bot: String) = dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.tg_bot_not_a_bot, "@%1\$s isn't a Telegram bot", bot)
        fun noAnswer(bot: String) = dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.tg_bot_no_answer, "@%1\$s sent nothing back", bot)
    }
}
