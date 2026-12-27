/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.subtitles.translate

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import android.net.Uri
import android.util.Log
import dev.asfakul.yumeiro.intel.ai.AiError
import dev.asfakul.yumeiro.intel.ai.AiHttp
import dev.asfakul.yumeiro.intel.ai.AiMessage
import dev.asfakul.yumeiro.intel.ai.AiRequest
import dev.asfakul.yumeiro.intel.ai.AiSettings
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlinePlayback
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.OnlineSubtitle
import dev.asfakul.yumeiro.online.subtitles.SubtitleHit
import dev.asfakul.yumeiro.online.subtitles.SubtitleHub
import dev.asfakul.yumeiro.online.subtitles.SubtitleNet
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.manga.MangaTlPlan
import dev.asfakul.yumeiro.sources.manga.MangaTlOnline
import dev.asfakul.yumeiro.sources.manga.MangaTranslate
import dev.asfakul.yumeiro.subtitles.SubtitleCharset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * B20 S6: translates the playing episode's subtitles into the profile's language. The source is the English track
 * that came with the stream, else the best English match from the subtitle sites the user linked (SubDL, SubSource,
 * OpenSubtitles). Lines are translated in batches of 40, from where the person is watching, by ML Kit on the phone
 * (the manga/novel packs) or by the profile's AI provider (TV, or when chosen). Translated lines are kept per
 * episode, so reopening, switching to romanised, or resuming after a stop never translates a line twice. The new
 * track is added next to the original and turned on; the original stays selectable.
 */
object SubtitleTranslate {
    private const val TAG = "SubtitleTranslate"
    private const val PREFS = "sub_tl"
    const val BATCH = 40
    private const val MAX_SOURCE = 4L * 1024 * 1024

    enum class Mode(val code: String, val label: String) {
        NATIVE("native", "Translated"), LATIN("latin", "Romanised"), BOTH("both", "Both lines");
        companion object { fun of(c: String?) = entries.firstOrNull { it.code == c } ?: NATIVE }
    }

    /** Longest wait for an on-device language pack before Yumeiro AI takes over (or a clear message). */
    internal const val PACK_MS = 120_000L

    enum class Engine(val code: String, val label: String) {
        DEVICE("device", tr(R.string.on_this_phone, "On this phone")),
        /** #109 item 1: Google Translate (online, no key), the same engine the manga and novel readers offer. */
        GOOGLE("google", tr(R.string.mtl_engine_google, "Google Translate (online)")),
        AI("ai", tr(R.string.yumeiro_ai, "Yumeiro AI"));
        companion object { fun of(c: String?) = entries.firstOrNull { it.code == c } }
    }

    /**
     * Owner 2026-11-29: "everyday English words" style (Banglish for Bangla, Hinglish for Hindi). Banglish is Bangla
     * in Bangla script that keeps the English words people really say, written as they sound: "সব ক্যাটাগরি দেখুন",
     * not "সব বিভাগ দেখুন" (বিভাগ is an administrative division such as Dhaka). It is not Bangla in Latin letters.
     * Owner: "think like a human, all over the world": every language is written the way people in its country
     * really talk, so the style is on by default for every language; off gives a plainer, more formal wording.
     * Needs Yumeiro AI (on-device packs translate word for word).
     */
    data class Settings(val target: String, val mode: Mode, val engine: Engine?, val everyday: Boolean = target !in EVERYDAY_OFF)

    /** Languages where the everyday style starts off: none; everywhere, people talk the everyday way. */
    val EVERYDAY_OFF: Set<String> = emptySet()

    /** The saved style choice for [target], or its default. */
    fun everydayFor(c: Context, target: String): Boolean = prefs(c).getBoolean("everyday.$target", target !in EVERYDAY_OFF)

    /** The name people use for the mixed style of [target]: Banglish, Hinglish, or a plain description. */
    fun everydayName(target: String): String = when (target) {
        "bn" -> tr(R.string.st_everyday_bn, "Banglish (everyday English words)")
        "hi" -> tr(R.string.st_everyday_hi, "Hinglish (everyday English words)")
        else -> tr(R.string.st_everyday, "Everyday speech, as people talk")
    }

    /**
     * R28 item 6: what is being translated. An online episode (built from the session) or any other video the player
     * shows (Telegram posts, links, files, network shares): the same finder, the same engines, the same per-episode
     * cache. [tracks] are the subtitles that video already has (the source's, or ones the person loaded); [deliver]
     * puts the finished track into that player; [isCurrent] says the same video is still playing.
     */
    class Subject(
        val key: String,
        val folderApi: String,
        val folderData: String?,
        val title: String,
        val imdbId: String? = null,
        val tmdbId: Int? = null,
        val year: Int? = null,
        val season: Int? = null,
        val episode: Int? = null,
        val tracks: List<OnlineSubtitle> = emptyList(),
        val linkName: String? = null,
        val deliver: (OnlineSubtitle) -> Unit,
        val isCurrent: () -> Boolean,
    )

    /** The online episode that is playing, as a [Subject] (null when nothing is). */
    fun subjectOf(state: OnlineSession.State?): Subject? {
        val st = state ?: return null
        val key = keyOf(st) ?: return null
        return Subject(
            key = key, folderApi = st.api, folderData = st.episode?.data ?: st.detail.playData,
            title = dev.asfakul.yumeiro.online.anime.AnimeIds.cleanTitle(st.detail.name), imdbId = st.detail.imdbId,
            tmdbId = st.detail.tmdbId, year = st.detail.year, season = st.episode?.season, episode = st.episode?.episode,
            tracks = st.subtitles, linkName = st.link?.name,
            deliver = { OnlineSession.offerSubtitle(it) },
            isCurrent = { keyOf(OnlineSession.state.value) == key },
        )
    }

    /**
     * R28 item 6: a video outside the online sessions. The title is the file / post name; "S01E02" or "1x02" in it
     * picks the episode, the rest (cleaned of release words) is what the subtitle sites are asked for.
     */
    fun subjectForVideo(id: String, rawTitle: String, tracks: List<OnlineSubtitle>, deliver: (OnlineSubtitle) -> Unit, isCurrent: () -> Boolean): Subject {
        val t = parseVideoTitle(rawTitle)
        return Subject(
            key = SubtitleTemp.keyFor("player", id, null), folderApi = "player", folderData = id,
            title = t.name, year = t.year, season = t.season, episode = t.episode, tracks = tracks, linkName = rawTitle,
            deliver = deliver, isCurrent = isCurrent,
        )
    }

    /** What a file or post name says: the title to search for, and the season / episode / year in it. */
    internal data class VideoTitle(val name: String, val season: Int?, val episode: Int?, val year: Int?)

    /**
     * "Solo.Leveling.S01E03.1080p.WEB-DL.mkv" → Solo Leveling, 1, 3. Telegram captions too:
     * "🎬 Demon Slayer — Episode 5 [1080p] #anime @channel" → Demon Slayer, episode 5. Pure, for the unit tests.
     */
    internal fun parseVideoTitle(raw: String): VideoTitle {
        var t = raw.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        t = t.replace(RX_TAGS, " ")
        t = dev.asfakul.yumeiro.subtitles.cleanQuery(t)
        t = t.replace(RX_SYMBOLS, " ").replace(RX_SPACES, " ").trim()
        var (name, season, episode) = dev.asfakul.yumeiro.subtitles.SubtitleSitesProvider.splitEpisode(t)
        if (episode == null) RX_EPISODE.find(name)?.let { m ->
            episode = m.groupValues[1].toIntOrNull()
            name = name.substring(0, m.range.first)
        }
        val year = RX_YEAR.find(name)?.value?.toIntOrNull()
        if (year != null) name = name.replace(RX_YEAR, " ")
        name = name.replace(RX_SPACES, " ").trim().trim('-', ':', '|', '·').trim()
        return VideoTitle(name.ifBlank { t.ifBlank { raw.trim() } }, season, episode, year)
    }

    private val RX_YEAR = Regex("""\b(19[3-9]\d|20[0-4]\d)\b""")
    private val RX_SPACES = Regex("""\s+""")
    private val RX_TAGS = Regex("""[#@][\p{L}\p{N}_]+""")
    private val RX_SYMBOLS = Regex("""[^\p{L}\p{N}\s'&:!?,-]""")
    private val RX_EPISODE = Regex("""(?i)\b(?:episode|ep|e)[ .#-]*(\d{1,4})\b""")

    /** The id of the video the player shows (set by the player while it is open): a finished track only goes in there. */
    @Volatile var playerVideo: String? = null

    sealed interface Status {
        data object Idle : Status
        data class Finding(val what: String) : Status
        data class Translating(val done: Int, val total: Int, val engine: Engine, val source: String) : Status
        data class Ready(val label: String, val source: String, val engine: Engine) : Status
        data class Failed(val message: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status.asStateFlow()
    @Volatile private var job: Job? = null
    @Volatile private var jobKey: String? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // region settings (per profile)

    private fun prefs(c: Context) = c.getSharedPreferences(Profiles.prefsName(c, PREFS), Context.MODE_PRIVATE)

    fun settings(c: Context): Settings {
        val p = prefs(c)
        val device = java.util.Locale.getDefault().language
        // R28 item 51: any language the platform knows can be the target (the AI writes every one; ML Kit its own set).
        val target = p.getString("target", null)?.takeIf { it in ANY && it != "en" } ?: device.takeIf { it in ANY && it != "en" } ?: "bn"
        return Settings(
            target = target,
            mode = Mode.of(p.getString("mode", null)),
            engine = Engine.of(p.getString("engine", null)),
            everyday = p.getBoolean("everyday.$target", target !in EVERYDAY_OFF),
        )
    }

    fun save(c: Context, s: Settings) {
        prefs(c).edit().putString("target", s.target).putString("mode", s.mode.code).putString("engine", s.engine?.code)
            .putBoolean("everyday.${s.target}", s.everyday).apply()
    }

    /** Engines usable now: ML Kit on phones (Google's terms exclude TVs), the AI when set up and allowed for subtitles. */
    fun engines(c: Context): List<Engine> = buildList {
        if (MangaTranslate.allowedOn(c)) add(Engine.DEVICE)
        val ai = AiSettings.get(c)
        if (ai.ready && ai.forSubtitles) add(Engine.AI)
        // #109 item 1: last, so it is the default only where nothing else can translate (a TV with no AI key).
        add(Engine.GOOGLE)
    }

    /** The engine to use: the chosen one when it can write [Settings.target], otherwise one that can. */
    fun engineFor(c: Context, s: Settings): Engine? = engines(c).let { e ->
        val able = e.filter { supports(it, s.target) }
        s.engine?.takeIf { it in able } ?: able.firstOrNull() ?: s.engine?.takeIf { it in e } ?: e.firstOrNull()
    }

    /** Every language code the platform knows (the AI engine's targets). */
    private val ANY: Set<String> by lazy { dev.asfakul.yumeiro.l10n.WorldLanguages.codes.toSet() }

    /** ML Kit's on-device languages (packs shared with manga and novels). */
    val DEVICE_TARGETS: Set<String> by lazy {
        runCatching { com.google.mlkit.nl.translate.TranslateLanguage.getAllLanguages().map { dev.asfakul.yumeiro.l10n.WorldLanguages.canonical(it) }.toSet() }
            .getOrDefault(MangaTlPlan.TARGETS.keys)
    }

    fun supports(engine: Engine?, target: String): Boolean = when (engine) {
        Engine.DEVICE -> target in DEVICE_TARGETS
        else -> target in ANY
    }

    /** R28 item 51: target codes offered for [engine] (all languages for the AI, ML Kit's for the device), never English. */
    fun targets(engine: Engine?): Set<String> = (if (engine == Engine.DEVICE) DEVICE_TARGETS else ANY) - "en"

    /** Name of [code] in the app language ("Tamil"). */
    fun nameOf(code: String): String = dev.asfakul.yumeiro.l10n.WorldLanguages.name(code)

    // endregion

    // region pure helpers

    /**
     * r53 item 24: the saved source text is used again unless an English file is loaded now that isn't the one it came
     * from (a subtitle picked in "Search subtitles online" replaces the earlier source). Pure → unit tested.
     */
    internal fun reuseSaved(savedUrl: String?, ownUrl: String?): Boolean = ownUrl == null || ownUrl == savedUrl

    /** The English track among the stream's own subtitles (by language tag or label); translated ones never count. */
    internal fun englishTrack(subs: List<OnlineSubtitle>): OnlineSubtitle? = subs.filter { !it.auto }.firstOrNull { s ->
        val tag = OnlinePlayback.languageTag(s.language)
        tag == "en" || tag?.startsWith("en-") == true || s.language.contains("english", true)
    }

    /**
     * Release-name match for an automatic pick: shared words (group, source, resolution) count, hearing-impaired
     * tracks and season packs lose a little (both add lines or need the episode picked out).
     */
    internal fun score(hit: SubtitleHit, linkName: String?): Double {
        fun words(s: String) = s.lowercase().split(' ').flatMap { it.split('.', '-', '_', '[', ']', '(', ')') }.filter { it.length >= 2 }.toSet()
        val a = words(hit.release)
        val b = linkName?.let(::words).orEmpty()
        val overlap = if (b.isEmpty()) 0.0 else a.intersect(b).size.toDouble() / b.size
        return overlap * 10 + (if (hit.hearingImpaired) -1.5 else 0.0) + (if (hit.seasonPack) -0.5 else 0.0) + (if (hit.machine) -6.0 else 0.0) + kotlin.math.ln(1.0 + hit.downloads) * 0.2
    }

    /** The unit to start from: the first that is still on screen at or after [positionMs]. */
    internal fun startUnit(cues: List<SubCues.Cue>, units: List<SubCues.Unit>, positionMs: Long): Int =
        units.indexOfFirst { u -> cues[u.parts.last().first].endMs >= positionMs }.takeIf { it >= 0 } ?: 0

    /** Batch order: from [start] to the end, then the beginning (so what is on screen comes first). */
    internal fun order(total: Int, start: Int, batch: Int = BATCH): List<IntRange> {
        val ranges = ArrayList<IntRange>()
        var i = start.coerceIn(0, total)
        while (i < total) { ranges += i until minOf(total, i + batch); i += batch }
        i = 0
        while (i < start.coerceIn(0, total)) { ranges += i until minOf(start, i + batch); i += batch }
        return ranges
    }

    /** The AI prompt for one batch: numbered lines in, the same count out. */
    internal fun aiRequest(lines: List<String>, target: String, title: String, personal: String = "", everyday: Boolean = false, country: String = ""): AiRequest {
        val name = (MangaTlPlan.TARGETS[target] ?: dev.asfakul.yumeiro.l10n.WorldLanguages.englishName(target)) + if (country.isNotBlank()) " as spoken in $country" else ""
        val system = """You translate film and TV subtitles from English into $name.
Write natural, spoken $name as people really talk, keeping meaning, tone, jokes and politeness level.
Keep names, places and made-up terms as they are (write them in $name script only when that is the usual way).
Each input line is one subtitle; return exactly the same number of lines in the same order, never merge or split lines, never add notes.
Answer with one JSON object: {"t": ["line 1", "line 2", ...]}.
The show is: ${title.take(120)}.""" + (if (everyday) everydayRule(target, name) else "") + personal
        val body = JSONObject().put("lines", JSONArray(lines)).toString()
        return AiRequest(model = "", system = system, messages = listOf(AiMessage(true, body)), json = true, maxTokens = 4096, temperature = 0.2)
    }

    /**
     * The mixed-speech rule. Bangla gets its own examples (the owner's: category is ক্যাটাগরি, never বিভাগ);
     * other languages get the same rule in general words.
     */
    internal fun everydayRule(target: String, name: String): String = if (target == "bn") """
Write Banglish as people in Bangladesh really talk and text: Bangla script and Bangla grammar, but the English words
people normally say in English stay English, written in Bangla letters as they sound: category = ক্যাটাগরি,
episode = এপিসোড, phone = ফোন, plan = প্ল্যান, sorry = সরি, okay = ওকে, office = অফিস, doctor = ডাক্তার,
problem = প্রবলেম, actually = আসলে. Never swap such a word for a formal or bookish Bangla word people don't use for
that meaning: "Show all categories" is "সব ক্যাটাগরি দেখুন", never "সব বিভাগ দেখুন" (বিভাগ means an administrative
division, like Dhaka division). Keep plain Bangla words where people use them (ভাই, খাবার, বাড়ি, ঠিক আছে).
Never write Bangla in Latin letters."""
    else """
Think like a native subtitler who grew up speaking $name: write each line the way people there really talk to each
other today, in their own script, word order, slang and politeness levels, never as a word-for-word or dictionary
translation. Where speakers normally use an English or other borrowed word (technology, school, office, film, sport),
keep that word, written in $name script as they say it, instead of a formal or bookish native word nobody uses for
that meaning. Keep native words where people use them. Short, easy to read at subtitle speed."""

    internal fun parseAi(text: String, expected: Int): List<String>? {
        val o = AiHttp.firstJson(text) ?: return null
        val a = o.optJSONArray("t") ?: o.optJSONArray("lines") ?: return null
        val out = (0 until a.length()).map { a.optString(it).trim() }
        return out.takeIf { it.size == expected }
    }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).take(10).joinToString("") { "%02x".format(it) }

    // endregion

    // region the work

    /** Episode key of the session that is playing (null when nothing is). */
    fun keyOf(s: OnlineSession.State?): String? = s?.let { SubtitleTemp.keyFor(it.api, it.detail.url, it.episode?.data ?: it.detail.playData) }

    fun cancel() { job?.cancel(); job = null; jobKey = null; _status.value = Status.Idle }

    /** Starts (or restarts with new settings) the translation of the playing episode; [positionMs] picks the first batch. */
    fun start(c: Context, positionMs: Long, s: Settings = settings(c), subject: Subject? = null) {
        val app = c.applicationContext
        val target = subject ?: subjectOf(OnlineSession.state.value)
            ?: run { _status.value = Status.Failed(tr(R.string.nothing_is_playing, "Nothing is playing")); return }
        val key = target.key
        val engine = engineFor(app, s) ?: run {
            _status.value = Status.Failed(if (MangaTranslate.allowedOn(app)) tr(R.string.translation_needs_a_language_pack_or, "Translation needs a language pack or Yumeiro AI") else tr(R.string.on_tv_subtitles_are_translated_by, "On TV, subtitles are translated by Yumeiro AI. Add a free key in Settings → Yumeiro AI"))
            return
        }
        job?.cancel()
        jobKey = key
        // Right away, so a Ready / Failed from the last run is never read as this run's result.
        _status.value = Status.Finding(tr(R.string.finding_an_english_subtitle, "Finding an English subtitle"))
        SubtitleTemp.keepOnly(app, key)
        job = scope.launch {
            try {
                save(app, s) // B20 S8: preferences off the main thread
                run(app, target, key, positionMs, s, engine)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "translate: ${e.javaClass.simpleName}")
                _status.value = Status.Failed(friendly(e))
            }
        }
    }

    private fun friendly(e: Throwable): String = when (e) {
        is AiError -> e.message ?: tr(R.string.the_ai_couldnt_translate_this, "The AI couldn't translate this")
        is java.io.IOException -> tr(R.string.couldnt_download_the_subtitle_check_the, "Couldn't download the subtitle. Check the connection")
        is IllegalStateException -> e.message ?: tr(R.string.couldnt_translate_the_subtitles, "Couldn't translate the subtitles")
        else -> tr(R.string.couldnt_translate_the_subtitles, "Couldn't translate the subtitles")
    }

    private suspend fun run(app: Context, state: Subject, key: String, positionMs: Long, s: Settings, picked: Engine) {
        var engine = picked
        if (!supports(engine, s.target)) {
            engine = if (Engine.AI in engines(app)) Engine.AI
            else throw IllegalStateException(tr(R.string.st_needs_ai, "The on-device translator has no %1\$s. Add a free Yumeiro AI key in Settings to translate into it", nameOf(s.target)))
        }
        val dir = SubtitleTemp.dir(app, key, state.folderApi, state.folderData)
        _status.value = Status.Finding(tr(R.string.finding_an_english_subtitle, "Finding an English subtitle"))
        val (text, sourceLabel) = source(app, state, dir)
        val cues = SubCues.parse(text)
        if (cues.isEmpty()) throw IllegalStateException("The English subtitle has no lines Yumeiro can read")
        val units = SubCues.units(cues)
        val styleTag = if (s.everyday) ".everyday" else ""
        var store = File(dir, "lines.${s.target}${if (engine == Engine.AI) styleTag else ""}.${engine.code}.${sha(text)}.json")
        val done = HashMap<Int, String>()
        runCatching { JSONObject(store.readText()) }.getOrNull()?.let { o -> o.keys().forEach { k -> k.toIntOrNull()?.let { done[it] = o.optString(k) } } }
        val start = startUnit(cues, units, positionMs)
        // R28 items 6/20 (device run 46194639209: "Translating 0 of 400" for minutes): the language pack download is a
        // step of its own the person can see, with a limit. If it can't finish, Yumeiro AI takes over when it is set up.
        if (engine == Engine.DEVICE && done.size < units.size) {
            val pack = MangaTranslate.Settings(true, "en", s.target, false)
            if (!MangaTranslate.ready(app, pack)) {
                val name = nameOf(s.target)
                _status.value = Status.Finding(tr(R.string.st_downloading_pack, "Downloading the %1\$s language pack (once, about 30 MB)", name))
                val ok = withTimeoutOrNull(PACK_MS) { withContext(Dispatchers.IO) { MangaTranslate.prepare(app, pack) } }?.isSuccess == true
                if (!ok) {
                    Log.w(TAG, "language pack ${s.target} not ready after ${PACK_MS / 1000} s")
                    engine = if (Engine.AI in engines(app)) Engine.AI
                    else throw IllegalStateException(tr(R.string.st_pack_failed, "The %1\$s language pack couldn't be downloaded. Check the connection, or add a free Yumeiro AI key in Settings", name))
                    // The AI's own saved lines (if any) from an earlier run of this episode.
                    store = File(dir, "lines.${s.target}$styleTag.${engine.code}.${sha(text)}.json")
                    done.clear()
                    runCatching { JSONObject(store.readText()) }.getOrNull()?.let { o -> o.keys().forEach { k -> k.toIntOrNull()?.let { done[it] = o.optString(k) } } }
                }
            }
        }
        _status.value = Status.Translating(done.size, units.size, engine, sourceLabel)
        var failures = 0
        for (range in order(units.size, start)) {
            val todo = range.filter { it !in done }
            if (todo.isEmpty()) continue
            val src = todo.map { units[it].text }
            val out = when (engine) {
                Engine.DEVICE -> MangaTranslate.texts(app, src, "en", s.target, wifiOnly = false)
                Engine.GOOGLE -> google(src, s.target)
                Engine.AI -> ai(app, src, s.target, state.title, s.everyday, countryFor(s.target).ifBlank { countryFor(s.target, dev.asfakul.yumeiro.l10n.AppLanguage.deviceLocale()) })
            }
            todo.forEachIndexed { i, u -> out.getOrNull(i)?.takeIf { it.isNotBlank() }?.let { done[u] = it } ?: failures++ }
            store.writeText(JSONObject().apply { done.forEach { (k, v) -> put(k.toString(), v) } }.toString())
            _status.value = Status.Translating(done.size, units.size, engine, sourceLabel)
        }
        if (done.isEmpty()) throw IllegalStateException("No line could be translated")
        if (failures > units.size / 4) Log.w(TAG, "$failures of ${units.size} lines kept in English")
        val translated = units.indices.map { done[it] }
        val name = nameOf(s.target)
        val latinOk = Romanize.supports(s.target)
        val mode = if (latinOk) s.mode else Mode.NATIVE
        val outCues = when (mode) {
            Mode.NATIVE -> SubCues.apply(cues, units, translated)
            Mode.LATIN -> SubCues.apply(cues, units, translated.map { t -> t?.let { Romanize.text(it, s.target) } })
            Mode.BOTH -> SubCues.apply(cues, units, translated) { native -> Romanize.text(native, s.target) }
        }
        val shown = if (s.everyday && engine == Engine.AI) when (s.target) { "bn" -> "$name, Banglish"; "hi" -> "$name, Hinglish"; else -> name } else name
        val label = when (mode) { Mode.NATIVE -> "$shown (translated)"; Mode.LATIN -> "$shown (romanised)"; Mode.BOTH -> "$shown + romanised" }
        val file = File(dir, "translated.${s.target}${if (engine == Engine.AI) styleTag else ""}.${mode.code}.vtt")
        file.writeText(SubCues.toVtt(outCues), Charsets.UTF_8)
        // Still the same episode? Then the track goes in and is turned on.
        if (!state.isCurrent()) { _status.value = Status.Idle; return }
        withContext(Dispatchers.Main) { state.deliver(OnlineSubtitle(label, Uri.fromFile(file).toString(), emptyMap(), auto = true)) }
        _status.value = Status.Ready(label, sourceLabel, engine)
    }

    /**
     * The country whose way of speaking [target] fits this person: the app or device locale's region when it is the
     * same language (pt with Brazil, es with Mexico, ar with Egypt), else "" (the language's most common form).
     */
    internal fun countryFor(target: String, locale: java.util.Locale = java.util.Locale.getDefault()): String =
        if (locale.language == target && locale.country.isNotBlank()) locale.getDisplayCountry(java.util.Locale.ENGLISH) else ""

    /** #109 item 1: Google Translate; nothing back (the lines stay English) when it cannot be reached. */
    private suspend fun google(lines: List<String>, target: String): List<String> =
        runCatching { MangaTlOnline.googleTexts(lines, "en", target) }.getOrElse { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "google: ${e.javaClass.simpleName}")
            emptyList()
        }

    private suspend fun ai(app: Context, lines: List<String>, target: String, title: String, everyday: Boolean = false, country: String = ""): List<String> {
        // Two tries: models now and then return one line too few; the second try sends the same lines again.
        repeat(2) {
            // R28 item 31: the person's translation style and the glossary terms that appear in this batch.
            val personal = dev.asfakul.yumeiro.intel.ai.AiPersonal.block(dev.asfakul.yumeiro.intel.ai.AiPersonal.get(app), dev.asfakul.yumeiro.intel.ai.AiPersonal.Purpose.TRANSLATE, lines.joinToString("\n"))
            val reply = AiSettings.chat(app, aiRequest(lines, target, title, personal, everyday, country))
            parseAi(reply.text, lines.size)?.let { return it }
        }
        // Halves, so one odd line doesn't cost the whole batch.
        if (lines.size > 1) {
            val mid = lines.size / 2
            return ai(app, lines.take(mid), target, title, everyday, country) + ai(app, lines.drop(mid), target, title, everyday, country)
        }
        return listOf("")
    }

    /** The English source text and where it came from; kept in the episode folder for the next time. */
    private suspend fun source(app: Context, state: Subject, dir: File): Pair<String, String> = withContext(Dispatchers.IO) {
        val saved = File(dir, "source.txt")
        val savedFrom = File(dir, "source.from")
        val savedUrl = File(dir, "source.url")
        val own = englishTrack(state.tracks)
        if (saved.isFile && saved.length() > 0 && reuseSaved(savedUrl.takeIf { it.isFile }?.readText(), own?.url)) {
            return@withContext saved.readText() to savedFrom.takeIf { it.isFile }?.readText().orEmpty().ifBlank { tr(R.string.english_subtitle, "English subtitle") }
        }
        val client = NetworkClient.get(app)
        val (bytes, from) = if (own != null) {
            read(app, own.url, own.headers) to "${own.language} · from the source"
        } else {
            // R28 item 51: keyless sites are always searched, so no key is needed to find the English file.
            _status.value = Status.Finding("Searching ${SubtitleHub.all().joinToString(", ")}")
            val outcome = SubtitleHub.search(client, state.title, state.imdbId, state.season, state.episode, "en",
                tmdbId = state.tmdbId, year = state.year)
            val hit = outcome.hits.filter { it.language == "en" || it.language.startsWith("en") }.maxByOrNull { score(it, state.linkName) }
                ?: throw IllegalStateException("No English subtitle found for this episode")
            _status.value = Status.Finding("Downloading from ${hit.provider}")
            val url = SubtitleHub.resolve(app, client, hit, state.season, state.episode)
            read(app, url, emptyMap()) to "English · ${hit.provider}"
        }
        val text = SubtitleCharset.decode(bytes, "en")
        saved.writeText(text); savedFrom.writeText(from); savedUrl.writeText(own?.url.orEmpty())
        text to from
    }

    /** r54 item 8: the dub reads the subtitle file the same way. */
    internal fun readBytes(app: Context, url: String, headers: Map<String, String>): ByteArray = read(app, url, headers)

    /** The bytes of a subtitle at [url] (https, the app's cache, or a file the person picked). */
    private fun read(app: Context, url: String, headers: Map<String, String>): ByteArray {
        val uri = Uri.parse(url)
        if (uri.scheme == "file") {
            val f = File(uri.path ?: throw IllegalStateException("Bad subtitle file"))
            // Only Yumeiro's own cache (hub downloads) may be read this way.
            if (!f.canonicalPath.startsWith(app.cacheDir.canonicalPath)) throw IllegalStateException("Bad subtitle file")
            if (f.length() > MAX_SOURCE) throw IllegalStateException("The subtitle file is too large")
            return f.readBytes()
        }
        if (uri.scheme == "content") {
            // R28 item 6: a subtitle file the person picked for this video (Storage Access Framework).
            return app.contentResolver.openInputStream(uri)?.use { SubtitleNet.readCapped(it, MAX_SOURCE) }
                ?: throw IllegalStateException("This subtitle can't be read")
        }
        if (uri.scheme != "https" && uri.scheme != "http") throw IllegalStateException("This subtitle can't be read")
        val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> runCatching { header(k, v) } } }.build()
        return NetworkClient.get(app).newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            SubtitleNet.readCapped(r.body.byteStream(), MAX_SOURCE)
        }
    }

    // endregion
}
