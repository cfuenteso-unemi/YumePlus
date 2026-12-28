/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.intel.ai.AiError
import dev.asfakul.yumeiro.intel.ai.AiMessage
import dev.asfakul.yumeiro.intel.ai.AiPreset
import dev.asfakul.yumeiro.intel.ai.AiProvider
import dev.asfakul.yumeiro.intel.ai.AiRequest
import dev.asfakul.yumeiro.intel.ai.AiSettings
import dev.asfakul.yumeiro.intel.ai.GeminiProvider
import dev.asfakul.yumeiro.intel.ai.OpenAiCompatProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * r62 item 10 (2): translation engines for manga pages. Text is always found on the phone (ML Kit text recognition,
 * bundled); only the found sentences go to an online engine, never the page image. The person picks the engine:
 *  - [Engine.MLKIT] on the phone, offline after a ~30 MB language pack per language ([MangaTranslate]).
 *  - [Engine.GOOGLE] Google Translate's free web endpoint (no key; may be rate limited, best effort).
 *  - [Engine.GEMINI] / [Engine.GROQ] with the person's own free key (kept encrypted per profile, like Yumeiro AI's).
 *  - [Engine.AI] whatever Yumeiro AI is set up with in Settings (any provider the app supports).
 * Online engines get the page's bubbles in reading order, numbered, so a sentence split over two bubbles keeps its
 * meaning; the answer must be a JSON list of the same length (checked: anything else is a failed page, not a
 * shifted one).
 */
enum class MangaTlEngineKind(val code: String, val online: Boolean, val needsKey: Boolean) {
    MLKIT("mlkit", false, false), GOOGLE("google", true, false), GEMINI("gemini", true, true), GROQ("groq", true, true), AI("ai", true, false);
    companion object { fun of(c: String?) = entries.firstOrNull { it.code == c } ?: MLKIT }
}

object MangaTlOnline {
    private const val TAG = "MangaTlOnline"
    const val GOOGLE_BASE = "https://translate.googleapis.com/translate_a/single"
    /** Free models tried in order (Google renames often; the \"-latest\" aliases follow the current Flash). */
    val GEMINI_MODELS = listOf("gemini-flash-lite-latest", "gemini-flash-latest", "gemini-2.5-flash-lite", "gemini-2.0-flash")
    val GROQ_MODELS = listOf("llama-3.3-70b-versatile", "openai/gpt-oss-20b", "llama-3.1-8b-instant")
    /** Google endpoint: parallel requests per page at most (one per bubble). */
    const val GOOGLE_PARALLEL = 3

    /** Tests point engines at a local server. */
    @Volatile internal var googleBase: String = GOOGLE_BASE
    @Volatile internal var providerForTests: ((MangaTlEngineKind) -> AiProvider?)? = null

    /** Translates [texts] (one page's bubbles, in reading order). [from] may be [MangaTlPlan.AUTO]. Network; IO. */
    suspend fun translate(c: Context, e: MangaTlEngineKind, texts: List<String>, from: String, dst: String): List<String> = withContext(Dispatchers.IO) {
        if (texts.isEmpty()) return@withContext texts
        when (e) {
            MangaTlEngineKind.MLKIT -> error("on-device engine")
            MangaTlEngineKind.GOOGLE -> google(texts, from, dst)
            MangaTlEngineKind.GEMINI -> llm(c, e, texts, from, dst)
            MangaTlEngineKind.GROQ -> llm(c, e, texts, from, dst)
            MangaTlEngineKind.AI -> {
                val reply = AiSettings.chat(c, MangaTlParse.request(AiSettings.get(c).model, texts, from, dst))
                MangaTlParse.parseList(reply.text, texts.size) ?: throw AiError.Failed("unexpected answer")
            }
        }
    }

    // region Google (free web endpoint)

    private suspend fun google(texts: List<String>, from: String, dst: String): List<String> = coroutineScope {
        val gate = Semaphore(GOOGLE_PARALLEL)
        texts.map { t -> async { if (t.isBlank()) "" else gate.withPermit { googleOne(t, from, dst) } } }.awaitAll()
    }

    /** #109 item 1: longest text sent to Google in one request (its web endpoint refuses much more). */
    const val GOOGLE_BATCH_CHARS = 4_000

    /**
     * #109 item 1: Google Translate for many texts (novel paragraphs, subtitle lines): packed into few requests, one
     * text per line, instead of one request each (hundreds of requests hit Google's limit). A pack whose answer has a
     * different number of lines is done text by text. Network; IO.
     */
    suspend fun googleTexts(texts: List<String>, from: String, dst: String): List<String> = withContext(Dispatchers.IO) {
        val out = ArrayList<String>(texts.size)
        for (pack in googlePacks(texts)) {
            val flat = pack.map { it.replace('\n', ' ').trim() }
            val lines = googleOne(flat.joinToString("\n"), from, dst).split('\n').map { it.trim() }
            out += if (lines.size == pack.size) lines else google(flat, from, dst)
        }
        out
    }

    /** Consecutive texts grouped so each group stays under [GOOGLE_BATCH_CHARS] (a longer text goes alone). */
    internal fun googlePacks(texts: List<String>, max: Int = GOOGLE_BATCH_CHARS): List<List<String>> {
        val packs = ArrayList<List<String>>()
        var cur = ArrayList<String>(); var len = 0
        for (t in texts) {
            if (cur.isNotEmpty() && len + t.length + 1 > max) { packs += cur; cur = ArrayList(); len = 0 }
            cur += t; len += t.length + 1
        }
        if (cur.isNotEmpty()) packs += cur
        return packs
    }

    private fun googleOne(text: String, from: String, dst: String): String {
        val url = googleBase.toHttpUrl().newBuilder().addQueryParameter("client", "gtx").addQueryParameter("sl", if (from == MangaTlPlan.AUTO) "auto" else from)
            .addQueryParameter("tl", dst).addQueryParameter("dt", "t").addQueryParameter("ie", "UTF-8").addQueryParameter("oe", "UTF-8").build()
        // POST keeps long bubbles out of the URL (and out of any proxy log).
        val req = Request.Builder().url(url).post(FormBody.Builder().add("q", text).build()).header("Accept", "application/json").build()
        dev.asfakul.yumeiro.network.NetworkClient.get().newCall(req).execute().use { r ->
            if (r.code == 429) throw AiError.LimitReached()
            if (!r.isSuccessful) throw java.io.IOException("google ${r.code}")
            return MangaTlParse.parseGoogle(r.body.string())
        }
    }

    // endregion
    // region Gemini / Groq with the person's key

    private fun models(e: MangaTlEngineKind) = if (e == MangaTlEngineKind.GEMINI) GEMINI_MODELS else GROQ_MODELS

    private fun requireKey(c: Context, e: MangaTlEngineKind): String = MangaTlKeys.key(c, e).ifBlank { throw AiError.NotSetUp() }

    /** A model that is gone, busy or answered badly: the next one is tried; a key or limit problem stops at once. */
    private fun tryNext(x: AiError) = x is AiError.ModelGone || x is AiError.Busy || x is AiError.EmptyAnswer || x is AiError.Failed

    private suspend fun llm(c: Context, e: MangaTlEngineKind, texts: List<String>, from: String, dst: String): List<String> {
        val k = requireKey(c, e)
        val p = providerForTests?.invoke(e) ?: if (e == MangaTlEngineKind.GEMINI) GeminiProvider() else OpenAiCompatProvider(AiPreset.GROQ, AiPreset.GROQ.base)
        var last: AiError = AiError.EmptyAnswer()
        for (m in models(e)) {
            try {
                MangaTlParse.parseList(p.chat(k, MangaTlParse.request(m, texts, from, dst)).text, texts.size)?.let { return it }
                last = AiError.Failed("unexpected answer")
            } catch (x: AiError) {
                if (!tryNext(x)) throw x
                last = x
            }
            Log.w(TAG, "${e.code}: ${last.javaClass.simpleName}, next model")
        }
        throw last
    }

    // endregion
}

/** Pure, unit-tested parts of the online engines. */
object MangaTlParse {
    /** Pure: the prompt. Numbered bubbles in reading order; one JSON object {"t":[...]} back. */
    fun request(model: String, texts: List<String>, from: String, dst: String): AiRequest {
        val src = if (from == MangaTlPlan.AUTO) "the original language" else (MangaTlPlan.FROM[from] ?: from)
        val to = MangaTlPlan.TARGETS[dst] ?: java.util.Locale.forLanguageTag(dst).getDisplayLanguage(java.util.Locale.ENGLISH)
        val system = "You translate manga speech bubbles from $src into $to. The bubbles are given in reading order; use them as context " +
            "for each other. Keep names, honorifics and tone; write natural, short dialogue that fits a bubble. Text that is noise from OCR " +
            "(single letters, sound-effect gibberish) is returned unchanged. Answer with one JSON object: {\"t\": [<exactly ${texts.size} strings, same order>]}."
        val user = JSONObject().put("bubbles", JSONArray(texts)).toString()
        return AiRequest(model = model, system = system, messages = listOf(AiMessage(true, user)), json = true, maxTokens = 2048, temperature = 0.2)
    }

    /** Pure: the answer's list when it has exactly [n] strings (a shorter or longer list would put text in the wrong bubble). */
    fun parseList(text: String, n: Int): List<String>? {
        val o = dev.asfakul.yumeiro.intel.ai.AiHttp.firstJson(text)
        val a = o?.optJSONArray("t") ?: o?.optJSONArray("translations") ?: runCatching { JSONArray(text.trim().removePrefix("```json").removeSuffix("```").trim()) }.getOrNull()
        if (a == null || a.length() != n) return null
        return (0 until n).map { a.optString(it).trim() }
    }

    /** Pure: the free endpoint's nested arrays → the translated text (segments joined). */
    fun parseGoogle(raw: String): String {
        val segs = JSONArray(raw).optJSONArray(0) ?: return ""
        val sb = StringBuilder()
        for (i in 0 until segs.length()) segs.optJSONArray(i)?.optString(0)?.takeIf { it != "null" }?.let { sb.append(it) }
        return sb.toString().trim()
    }
}

/** r62: the person's own keys for the online engines (encrypted, per profile; never logged). */
object MangaTlKeys {
    private fun keyName(c: Context, e: MangaTlEngineKind) = "manga_tl_key_${e.code}_p" + dev.asfakul.yumeiro.profiles.Profiles.currentId(c)

    /** The person's own key for [e] (Gemini, Groq), or Yumeiro AI's key when that is the same provider. Never logged. */
    internal fun key(c: Context, e: MangaTlEngineKind): String {
        dev.asfakul.yumeiro.online.OnlineSettings.init(c)
        val own = dev.asfakul.yumeiro.online.OnlineSettings.secret(keyName(c, e)).orEmpty()
        if (own.isNotBlank()) return own
        val ai = AiSettings.get(c)
        val same = (e == MangaTlEngineKind.GEMINI && ai.preset == AiPreset.GEMINI) || (e == MangaTlEngineKind.GROQ && ai.preset == AiPreset.GROQ)
        return if (same) AiSettings.key(c) else ""
    }

    fun hasKey(c: Context, e: MangaTlEngineKind): Boolean = !e.needsKey || key(c, e).isNotBlank()
    /** True when the key comes from the engine's own field (shown as \"saved\"), not from Yumeiro AI. */
    fun hasOwnKey(c: Context, e: MangaTlEngineKind): Boolean {
        dev.asfakul.yumeiro.online.OnlineSettings.init(c)
        return !dev.asfakul.yumeiro.online.OnlineSettings.secret(keyName(c, e)).isNullOrBlank()
    }
    fun setKey(c: Context, e: MangaTlEngineKind, value: String?) =
        dev.asfakul.yumeiro.online.OnlineSettings.setSecret(c, keyName(c, e), value?.trim()?.takeIf { it.isNotEmpty() })

    /** Ready to translate without asking the person for anything (Yumeiro AI needs its setup). */
    fun usable(c: Context, e: MangaTlEngineKind): Boolean = when (e) {
        MangaTlEngineKind.MLKIT, MangaTlEngineKind.GOOGLE -> true
        MangaTlEngineKind.GEMINI, MangaTlEngineKind.GROQ -> hasKey(c, e)
        MangaTlEngineKind.AI -> AiSettings.get(c).ready
    }
}
