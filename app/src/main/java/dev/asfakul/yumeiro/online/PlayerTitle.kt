package dev.asfakul.yumeiro.online

import android.content.Context
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.online.download.OfflineMeta
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A playback mirror is never the identity of the title. */
internal object PlayerTitle {
    private fun OnlineDetail.card() = OnlineItem(name, url, api, posterUrl, posterHeaders, type, year = year)

    suspend fun resolve(context: Context, video: VideoItem): OnlineItem? = withContext(Dispatchers.IO) {
        OnlineSession.state.value?.takeIf { it.videoId == video.id }?.detail
            ?.takeIf { it.api.isNotBlank() && it.url.isNotBlank() }?.let { return@withContext it.card() }

        val known = if (video.id.startsWith("download:")) {
            OnlineDownloads.ensureLoaded(context)
            val saved = OnlineDownloads.items.value.firstOrNull { it.id == video.id.removePrefix("download:") }
                ?: return@withContext null
            if (saved.titleUrl.isBlank() || saved.api.isBlank()) return@withContext null
            OnlineItem(saved.title, saved.titleUrl, saved.api, saved.posterUrl, saved.posterHeaders)
        } else {
            if (!video.id.startsWith("online:")) return@withContext null
            OnlineHistory.ensureLoaded(context)
            OnlineHistory.entries.value.singleOrNull { entry ->
                entry.api == video.folderName && entry.episodeData?.let {
                    video.id.substringBeforeLast(':') == OnlineSession.videoIdFor(entry.api, it)
                } == true
            }?.toItem()
        }
        if (known != null && OfflineMeta.snapshot(known.api, known.url) != null) return@withContext known
        val origin = known?.api ?: video.folderName.orEmpty()
        val title = known?.name ?: video.title.substringBefore(" · ")
        if (title.isBlank() || origin.isBlank()) return@withContext known
        if (ExtensionManager.provider(origin) == null) {
            dev.asfakul.yumeiro.sources.Bridges.start(context)
            withTimeoutOrNull(8_000) {
                ExtensionManager.ensureLoaded(context)
                dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.ensureLoaded(context)
            }
        }
        val own = ExtensionManager.provider(origin)
        if (own != null) {
            if (known != null && load(own, known) != null) return@withContext known
            find(listOf(own), title, known)?.let { return@withContext it }
        }
        OtherSources.init(context)
        if (OtherSources.mode.value == OtherSources.Mode.OFF) return@withContext known
        val candidates = OtherSources.candidates(origin, OtherSources.seriesOf(known?.type),
            AdultContent.isAdult(origin, known?.type.orEmpty()), ExtensionManager.providers(),
            { it is dev.asfakul.yumeiro.sources.lookup.StreamLookupProvider })
        val anime = own?.let(OtherSources::isAniyomi) ?: origin.contains("Aniyomi", true)
        val (same, other) = candidates.partition { OtherSources.isAniyomi(it) == anime }
        find(same, title, known) ?: find(other, title, known) ?: known
    }

    private suspend fun find(apis: List<MainAPI>, title: String, known: OnlineItem?): OnlineItem? =
        withTimeoutOrNull(7_000) {
            OnlineRepository.search(OtherSources.queryFor(title), apis).mapNotNull { result ->
                val provider = apis.firstOrNull { it.name == result.api } ?: return@mapNotNull null
                val matches = OtherSources.picks(title, known?.year, OtherSources.seriesOf(known?.type), result.items)
                val match = matches.filterNot { it.key == known?.key }.singleOrNull() ?: return@mapNotNull null
                load(provider, match)?.card()
            }.firstOrNull()
        }

    private suspend fun load(api: MainAPI, item: OnlineItem): OnlineDetail? = try {
        withTimeoutOrNull(8_000) { OnlineRepository.load(api, item.url) }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    }
}
