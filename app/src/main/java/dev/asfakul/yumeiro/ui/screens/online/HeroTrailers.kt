/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.asfakul.yumeiro.ui.screens.online

import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.components.Icon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 22-Dec item 11: the title page's background trailer, the way Netflix, Prime Video and Nuvio do it. The real
 * backdrop shows first; after [DELAY_MS] the title's YouTube trailer (login-free extractor, 360p target) starts
 * muted behind the gradient and fades in on its first frame. It never takes audio focus while muted (music keeps
 * playing), pauses when the app leaves the screen, is released with the page, and follows Settings → Quality and
 * audio → Trailers on title pages (Wi-Fi only by default).
 */
object HeroTrailers {
    const val DELAY_MS = 1_000L
    const val MAX_HEIGHT = 360
    private const val FADE_MS = 600

    fun allowed(mode: VideoPrefs.HeroTrailer, unmetered: Boolean): Boolean = when (mode) {
        VideoPrefs.HeroTrailer.OFF -> false
        VideoPrefs.HeroTrailer.ALWAYS -> true
        VideoPrefs.HeroTrailer.WIFI -> unmetered
    }

    /** The trailer to play: a YouTube one, an official "Trailer" before teasers and clips. */
    fun pick(trailers: List<TitleFacts.Trailer>): TitleFacts.Trailer? {
        val yt = trailers.filter { TitleFacts.youTubeId(it.url) != null }
        return yt.firstOrNull { it.name.contains("trailer", ignoreCase = true) } ?: yt.firstOrNull()
    }

    /** r72 item 43 C: what the page knows to look a dubbed trailer up by. [original] = the title's language code. */
    data class Ask(val title: String, val year: Int?, val original: String?, val aliases: List<String> = emptyList(), val revision: Int = 0)

    /** The trailer to play, the dub language it is in (null = original), and the dub wanted but not found. */
    data class Choice(val trailer: TitleFacts.Trailer, val lang: String?, val missing: String? = null)

    /** Dubbed when the switch says so; with no switch yet, dubbed when a dub language is listed before the title's. */
    fun wantsDub(choice: Boolean?, targets: List<String>): Boolean = targets.isNotEmpty() && (choice ?: true)

    private const val MAX_SEARCH_LANGS = 2
    private const val MAX_QUERIES = 2
    private const val MAX_CLIP_SEC = 600L
    private val chosen = android.util.LruCache<String, Choice>(64)

    /**
     * r72 items 43 C / D: the title's own trailers first (the name in the wanted language, ordered preference, first
     * match wins); none: YouTube is searched for that language's official trailer, then a dubbed clip, and a result
     * is used only when it names the title and the language. Still none: the original plays and [Choice.missing]
     * says which dub was not found, so a trailer is never passed off as another language.
     */
    internal suspend fun choose(context: Context, trailers: List<TitleFacts.Trailer>, ask: Ask, targets: List<String>, dub: Boolean): Choice? {
        val own = if (dub) dev.asfakul.yumeiro.online.meta.TrailerLanguage.pickDub(trailers, targets)?.let { Choice(it.first, it.second) } else null
        val found = own ?: if (dub) (listOf(ask.title) + ask.aliases).distinct().take(4)
            .firstNotNullOfOrNull { searched(context, ask.copy(title = it), targets) } else null
        return found ?: dev.asfakul.yumeiro.online.meta.TrailerLanguage.pickOriginal(trailers, targets)
            ?.let { Choice(it, null, missing = targets.firstOrNull().takeIf { dub }) }
    }

    /** item 43 D: YouTube, the official trailer in each wanted language, then a dubbed clip (remembered per title). */
    private suspend fun searched(context: Context, ask: Ask, targets: List<String>): Choice? {
        val key = "${ask.title}|${ask.year}|${targets.joinToString(",")}"
        val cache = dev.asfakul.yumeiro.cache.DataCache
        val days = if (searchForTest == null) dev.asfakul.yumeiro.online.meta.MetadataPolicy.days(context) else 7
        val previous = if (searchForTest == null) {
            cache.read("hero_choice", key, Long.MAX_VALUE)?.let { body ->
                if (body == "-") return@let null
                runCatching {
                    val json = org.json.JSONObject(body)
                    Choice(TitleFacts.Trailer(json.getString("name"), json.getString("url")), json.getString("lang"))
                }.getOrNull()
            }
        } else chosen.get(key)
        if (ask.revision == 0 && (days == 0 || previous != null && (searchForTest != null ||
                dev.asfakul.yumeiro.online.meta.MetadataPolicy.fresh(cache.ageOf("hero_choice", key), days, false)))) return previous
        val hit = targets.take(MAX_SEARCH_LANGS).asSequence().flatMap { lang ->
            dev.asfakul.yumeiro.online.meta.TrailerLanguage.queries(ask.title, ask.year, lang).take(MAX_QUERIES).asSequence().map { lang to it }
        }.firstNotNullOfOrNull { (lang, q) ->
            search(context, q).firstOrNull { dev.asfakul.yumeiro.online.meta.TrailerLanguage.accept(it.name, ask.title, lang) }?.let { Choice(it, lang) }
        }
        if (searchForTest == null) {
            val body = hit?.let {
                org.json.JSONObject().put("name", it.trailer.name).put("url", it.trailer.url)
                    .put("lang", it.lang).toString()
            }
            if (body != null) cache.write("hero_choice", key, body)
        }
        return hit?.also { chosen.put(key, it) } ?: previous
    }

    /** Tests: YouTube search results for a query (name, watch url). */
    @androidx.annotation.VisibleForTesting @Volatile var searchForTest: (suspend (String) -> List<TitleFacts.Trailer>)? = null

    private suspend fun search(context: Context, q: String): List<TitleFacts.Trailer> = searchForTest?.invoke(q) ?: runCatching {
        dev.asfakul.yumeiro.youtube.YouTube.search(context, q, dev.asfakul.yumeiro.youtube.YouTube.Filter.VIDEOS).items
            .filter { !it.live && !it.vertical && (it.durationSec <= 0 || it.durationSec <= MAX_CLIP_SEC) }
            .map { TitleFacts.Trailer(it.title, "https://www.youtube.com/watch?v=${it.id}") }
    }.getOrDefault(emptyList())

    /** Tests: the stream for a trailer without YouTube; and the network kind. */
    @androidx.annotation.VisibleForTesting @Volatile var resolveForTest: (suspend (TitleFacts.Trailer) -> StreamRequest?)? = null
    @androidx.annotation.VisibleForTesting @Volatile var unmeteredForTest: Boolean? = null

    /** Tests: when the last trailer was asked for, ms after its page's hero appeared (-1 = none yet). */
    @Volatile var lastStartAfterMs: Long = -1L; internal set

    internal fun unmetered(context: Context): Boolean = unmeteredForTest ?: run {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        cm?.activeNetwork != null && cm?.isActiveNetworkMetered == false
    }

    // Only the request is private here. Media3 owns the bounded cache of video bytes.
    private val recent = android.util.LruCache<String, Pair<Long, StreamRequest>>(16)

    private fun requestFile(context: Context, id: String) =
        java.io.File(context.cacheDir, "hero_requests/" + dev.asfakul.yumeiro.cache.EpisodeSources.key(id))

    private fun usable(at: Long, request: StreamRequest): Boolean {
        val now = System.currentTimeMillis()
        val expiry = runCatching { android.net.Uri.parse(request.url).getQueryParameter("expire")?.toLongOrNull() }.getOrNull()
        return at > dev.asfakul.yumeiro.cache.DataCache.Settings.clearedAt &&
            now - at in 0L until minOf(3_600_000L, dev.asfakul.yumeiro.cache.DataCache.Settings.freshMs) &&
            (expiry == null || expiry > now / 1000L + 60)
    }

    internal fun cached(context: Context, trailer: TitleFacts.Trailer): StreamRequest? {
        if (resolveForTest != null || !dev.asfakul.yumeiro.cache.DataCache.Settings.enabled) return null
        val id = TitleFacts.youTubeId(trailer.url) ?: return null
        recent.get(id)?.let { if (usable(it.first, it.second)) return it.second }
        return runCatching {
            val file = requestFile(context, id)
            if (!file.isFile || file.length() > 65536) return null
            val at = file.lastModified()
            val req = StreamRequest.fromJson(org.json.JSONObject(file.readText()))
            if (!usable(at, req)) { file.delete(); return null }
            recent.put(id, at to req)
            req
        }.getOrNull()
    }

    internal fun forget(context: Context, trailer: TitleFacts.Trailer) {
        val id = TitleFacts.youTubeId(trailer.url) ?: return
        recent.remove(id)
        requestFile(context, id).delete()
    }

    private fun store(context: Context, id: String, req: StreamRequest) {
        if (!dev.asfakul.yumeiro.cache.DataCache.Settings.enabled) return
        recent.put(id, System.currentTimeMillis() to req)
        if (req.audioTracks.isNotEmpty() || req.cookie != null || req.headers.isNotEmpty() || req.clearKeys != null) return
        runCatching {
            val file = requestFile(context, id)
            val dir = requireNotNull(file.parentFile)
            dir.mkdirs()
            val bytes = req.toJson().toString().toByteArray()
            if (bytes.size > 65536) return
            val tmp = java.io.File.createTempFile("hero", ".tmp", dir)
            try { tmp.writeBytes(bytes); tmp.renameTo(file) } finally { tmp.delete() }
            dir.listFiles()?.filterNot { it.extension == "tmp" }?.sortedByDescending { it.lastModified() }
                ?.drop(32)?.forEach { it.delete() }
        }
    }

    internal suspend fun resolve(context: Context, t: TitleFacts.Trailer): StreamRequest? {
        val test = resolveForTest
        val id = TitleFacts.youTubeId(t.url)
        return when {
            test != null -> test(t)
            id == null -> null
            else -> runCatching { dev.asfakul.yumeiro.youtube.YouTubeStreams.videoRequest(context, id, MAX_HEIGHT) }
                .onFailure { android.util.Log.w("HeroTrailer", "YouTube: ${it.message}") }.getOrNull()?.also { store(context, id, it) }
        }
    }

    /** A muted, looping player for [req] (no audio focus: the user's music keeps playing). */
    internal fun player(context: Context, req: StreamRequest, name: String, onFrame: (Boolean) -> Unit): ExoPlayer {
        dev.asfakul.yumeiro.stream.StreamRepository.register(req)
        val p = dev.asfakul.yumeiro.stream.StreamMediaFactory.createTrailerPlayer(context, req.url)
        p.setAudioAttributes(muteAttributes, false)
        p.volume = 0f
        p.repeatMode = Player.REPEAT_MODE_ONE
        p.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() = onFrame(true)
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                android.util.Log.w("HeroTrailer", "ExoPlayer: ${error.errorCodeName}", error)
                onFrame(false)
            }
        })
        dev.asfakul.yumeiro.stream.StreamMediaFactory.setMedia(p, req.url, title = name)
        p.prepare()
        p.playWhenReady = true
        return p
    }

    /** Sound on: a video like any other (takes audio focus); muted: none. */
    internal fun setMuted(p: ExoPlayer, muted: Boolean) {
        p.setAudioAttributes(muteAttributes, !muted)
        p.volume = if (muted) 0f else 1f
    }

    internal val fade = tween<Float>(FADE_MS)
}

private val muteAttributes = androidx.media3.common.AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()

/** The trailer layer of the backdrop (tag "hero_trailer", state "playing" once its first frame is drawn). */
@Composable
internal fun HeroTrailer(
    trailers: List<TitleFacts.Trailer>, ask: HeroTrailers.Ask, modifier: Modifier = Modifier,
    onVisible: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    remember(context) { VideoPrefs.init(context); VideoPrefs }
    val mode by VideoPrefs.heroTrailer.collectAsState()
    val langs by VideoPrefs.audioLangs.collectAsState()
    val dubChoice by VideoPrefs.trailerDub.collectAsState()
    val targets = remember(langs, ask.original) { dev.asfakul.yumeiro.online.meta.TrailerLanguage.dubTargets(langs, ask.original) }
    if (!worthTrying(mode, trailers, targets)) return
    val dub = HeroTrailers.wantsDub(dubChoice, targets)
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var choice by remember { mutableStateOf<HeroTrailers.Choice?>(null) }
    var framed by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(true) }
    var full by remember { mutableStateOf(false) }
    val shownAt = remember { android.os.SystemClock.elapsedRealtime() }
    var external by remember(ask, trailers) { mutableStateOf<String?>(null) }
    var retryUrl by remember(ask) { mutableStateOf<String?>(null) }
    LaunchedEffect(trailers, ask, dub, targets, mode, retryUrl) {
        // The real poster / backdrop first; a wall-clock second (not the frame clock, which a test may fast-forward).
        if (!HeroTrailers.allowed(mode, HeroTrailers.unmetered(context))) return@LaunchedEffect
        val c = withContext(Dispatchers.IO) { HeroTrailers.choose(context, trailers, ask, targets, dub) } ?: return@LaunchedEffect
        val retry = retryUrl == c.trailer.url
        if (!retry && c.trailer.url == choice?.trailer?.url && player != null) { choice = c; return@LaunchedEffect }
        val cached = withContext(Dispatchers.IO) {
            if (retry || ask.revision > 0) null
            else HeroTrailers.cached(context, c.trailer)
        }
        if (cached == null && !retry) delay(HeroTrailers.DELAY_MS)
        HeroTrailers.lastStartAfterMs = android.os.SystemClock.elapsedRealtime() - shownAt
        val req = cached ?: withContext(Dispatchers.IO) { HeroTrailers.resolve(context, c.trailer) } ?: run {
            android.util.Log.w("HeroTrailer", "YouTube no devolvió un flujo reproducible")
            external = c.trailer.url
            return@LaunchedEffect
        }
        // ExoPlayer lives on the main thread; never build it on whatever thread the effect resumed on.
        withContext(Dispatchers.Main.immediate) {
            player?.release(); framed = false; muted = true; choice = c
            player = HeroTrailers.player(context, req, c.trailer.name) {
                framed = it
                if (!it && cached != null) retryUrl = c.trailer.url
                else external = if (it) null else c.trailer.url
            }
            tellMissingDub(context, c)
        }
    }
    DisposableEffect(Unit) { onDispose { player?.release(); player = null } }
    external?.let { url ->
        Box(modifier) {
            androidx.compose.material3.FilledTonalButton(
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(8.dp),
                onClick = {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                        .onFailure { android.util.Log.w("HeroTrailer", "No se pudo abrir YouTube", it) }
                },
            ) { androidx.compose.material3.Text("Ver tráiler") }
        }
    }
    PauseWhenStopped(player)
    player?.let { p ->
        TrailerSurface(p, framed, full, modifier)
        if (framed) DisposableEffect(Unit) {
            onVisible(true)
            onDispose { onVisible(false) }
        }
        if (framed) HeroTrailerButtons(
            muted = muted, dubLabel = targets.takeIf { it.isNotEmpty() }?.let { trailerAudioLabel(dub, choice?.lang ?: targets.first()) },
            onSound = { muted = !muted; HeroTrailers.setMuted(p, muted) },
            onDub = { VideoPrefs.setTrailerDub(context, !dub) },
            onFull = { full = true; muted = false; HeroTrailers.setMuted(p, false) },
        )
        if (full) TrailerFullscreen(p, choice?.trailer?.name.orEmpty()) { full = false; muted = true; HeroTrailers.setMuted(p, true) }
    }
}

/** Off, or nothing to play and no dub to look for: no trailer layer at all. */
private fun worthTrying(mode: VideoPrefs.HeroTrailer, trailers: List<TitleFacts.Trailer>, targets: List<String>): Boolean =
    mode != VideoPrefs.HeroTrailer.OFF && (targets.isNotEmpty() || trailers.any { TitleFacts.youTubeId(it.url) != null })

/** item 43 C: the dub that was asked for and not found is said, never passed off (the original plays). */
private fun tellMissingDub(context: Context, c: HeroTrailers.Choice) {
    val m = c.missing ?: return
    dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.r72_trailer_no_dub, "No %1\$s trailer found — the original plays",
        dev.asfakul.yumeiro.online.meta.TrailerLanguage.englishName(m)))
}

private fun trailerAudioLabel(dub: Boolean, lang: String): String =
    if (dub) tr(R.string.r72_trailer_dubbed, "Dubbed · %1\$s", dev.asfakul.yumeiro.online.meta.TrailerLanguage.englishName(lang))
    else tr(R.string.r72_trailer_original, "Original")

/** Pauses [player] while the app is off screen, plays it again on return. */
@Composable
private fun PauseWhenStopped(player: ExoPlayer?) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) player?.pause() else if (e == Lifecycle.Event.ON_START) player?.play()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

/** The video (TextureView, so it follows the hero's scale and clip), faded in on its first frame. */
@Composable
private fun TrailerSurface(p: ExoPlayer, framed: Boolean, full: Boolean, modifier: Modifier) {
    val alpha by animateFloatAsState(if (framed) 1f else 0f, HeroTrailers.fade, label = "hero_trailer")
    Box(modifier.semantics { stateDescription = if (framed) "playing" else "loading" }.testTag("hero_trailer")) {
        AndroidView(
            factory = { ctx ->
                (android.view.LayoutInflater.from(ctx).inflate(R.layout.yumeiro_player_view, null) as PlayerView).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
            },
            // r72 item 43 B: one player has one picture: the full-screen view takes it, the hero takes it back after.
            update = { v -> if (full) v.player = null else if (v.player !== p) v.player = p },
            onRelease = { v -> v.player = null },
            modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
        )
    }
}

/**
 * The shared header reserves its top strip for controls once the first frame is visible.
 * title: r72 item 43 C the Dubbed / Original switch (tag "hero_trailer_dub", only when a dub language is listed),
 * item 43 B full screen (tag "hero_trailer_fullscreen") and the sound toggle (tag "hero_trailer_sound", where it was).
 */
@Composable
private fun HeroTrailerButtons(muted: Boolean, dubLabel: String?, onSound: () -> Unit, onDub: () -> Unit, onFull: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            if (dubLabel != null) Text(
                dubLabel, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onDub)
                    .padding(horizontal = 12.dp, vertical = 9.dp).testTag("hero_trailer_dub"),
            )
            IconButton(onClick = onFull, modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).testTag("hero_trailer_fullscreen")) {
                Icon(Icons.Filled.Fullscreen, tr(R.string.r72_trailer_fullscreen, "Watch the trailer full screen"), tint = Color.White)
            }
            IconButton(onClick = onSound, modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).testTag("hero_trailer_sound")) {
                Icon(
                    if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    if (muted) tr(R.string.r70_trailer_sound_on, "Turn the trailer sound on") else tr(R.string.r70_trailer_sound_off, "Mute the trailer"),
                    tint = Color.White,
                )
            }
        }
    }
}

/**
 * r72 item 43 B: the trailer full screen, with sound and the player's own seek bar (tag "hero_trailer_full"). On a
 * phone it turns to landscape and back; Back or the close button returns to the title page with the trailer muted.
 */
@Composable
private fun TrailerFullscreen(p: ExoPlayer, name: String, onClose: () -> Unit) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()
        val before = activity?.requestedOrientation
        if (!dev.asfakul.yumeiro.Edition.isTv) activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (before != null) activity.requestedOrientation = before }
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("hero_trailer_full")) {
            AndroidView(
                factory = { ctx ->
                    (android.view.LayoutInflater.from(ctx).inflate(R.layout.yumeiro_player_view, null) as PlayerView).apply {
                        useController = true
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        contentDescription = name
                    }
                },
                update = { v -> if (v.player !== p) v.player = p },
                onRelease = { v -> v.player = null },
                modifier = Modifier.fillMaxSize(),
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopStart).statusBarsPadding().padding(8.dp).size(40.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)).testTag("hero_trailer_full_close"),
            ) { Icon(Icons.Filled.Close, tr(R.string.close, "Close"), tint = Color.White) }
        }
    }
}
