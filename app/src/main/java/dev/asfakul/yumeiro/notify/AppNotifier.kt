/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.notify

import dev.asfakul.yumeiro.l10n.tr
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.asfakul.yumeiro.MainActivity
import dev.asfakul.yumeiro.R
import kotlinx.coroutines.launch
import androidx.core.graphics.drawable.toBitmap

/**
 * One place that posts Yumeiro notifications: every one goes to the in-app inbox and, when the
 * user allows it, to the system shade on its own channel with the Yumeiro chime.
 */
object AppNotifier {
    private const val TAG = "AppNotifier"
    private const val EPISODE_GROUP = "yumeiro_new_chapters"
    private const val EPISODE_SUMMARY_ID = 0x7ffffffe
    private val artworkScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private val artworkLoading = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    const val ACTION_OPEN_INBOX = "dev.asfakul.yumeiro.action.OPEN_INBOX"
    const val EXTRA_ITEM = "inbox_item"
    /** Optional deep link of the tapped notice: an https URL or an in-app action (see FcmPlan.ACTIONS). */
    const val EXTRA_LINK = "inbox_link"

    /**
     * Channels (v3 = the soft "tsuki" chime). Android never changes a channel's sound after it is
     * created, so a new sound needs new channel ids; the old ones are removed.
     */
    enum class Channel(val id: String, val title: String, val description: String, val importance: Int) {
        EPISODES("yumeiro_episodes_v3", tr(R.string.new_episodes, "New episodes"), tr(R.string.saved_series_with_new_episodes, "Saved series with new episodes"), NotificationManager.IMPORTANCE_DEFAULT),
        DISCOVER("yumeiro_discover_v3", tr(R.string.new_extensions_streams, "New extensions & streams"), tr(R.string.new_extensions_in_the_market_and, "New extensions in the market and new stream playlists"), NotificationManager.IMPORTANCE_DEFAULT),
        NEWS("yumeiro_news_v3", tr(R.string.whats_new, "What's new"), tr(R.string.new_features_releases_and_announcements, "New features, releases and announcements"), NotificationManager.IMPORTANCE_DEFAULT),
        MANGA_DOWNLOAD("yumeiro_manga_download", "Descargas de manga", "Progreso y resultado de capítulos descargados", NotificationManager.IMPORTANCE_LOW),
        NUDGE("yumeiro_suggestions_v3", "Suggestions", "An occasional idea for something to watch or listen to", NotificationManager.IMPORTANCE_LOW),
        ALERTS("yumeiro_alerts_v3", tr(R.string.service_alerts, "Service alerts"), tr(R.string.maintenance_outages_and_messages_for_this, "Maintenance, outages and messages for this device"), NotificationManager.IMPORTANCE_HIGH),
    }
    private val OLD_CHANNELS = listOf(
        "new_episodes", "discover_new", "discover_nudge",
        // v2 (the first, brighter chime)
        "yumeiro_episodes", "yumeiro_discover", "yumeiro_news", "yumeiro_suggestions",
    )

    fun soundUri(c: Context): Uri = Uri.parse("android.resource://${c.packageName}/raw/yumeiro_tsuki")

    fun ensureChannels(c: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        Channel.entries.forEach { ch ->
            if (nm.getNotificationChannel(ch.id) == null) runCatching {
                nm.createNotificationChannel(NotificationChannel(ch.id, ch.title, ch.importance).apply {
                    description = ch.description
                    setShowBadge(true)
                    if (ch.importance >= NotificationManager.IMPORTANCE_DEFAULT) setSound(soundUri(c), attrs)
                })
            }
        }
        OLD_CHANNELS.forEach { id -> runCatching { if (nm.getNotificationChannel(id) != null) nm.deleteNotificationChannel(id) } }
    }

    internal suspend fun mangaDownloadArtwork(c: Context, provider: String, cover: String?): android.graphics.Bitmap? {
        if (cover.isNullOrBlank() || !systemAllowed(c)) return null
        val item = Inbox.Item("manga-download", Inbox.Kind.INFO, "", "", 0, imageUrl = cover)
        return chapterArtwork(c, item, emptyMap(), dev.asfakul.yumeiro.ui.image.SourceCover(provider, cover))
    }

    internal enum class DownloadNotice { RUNNING, PAUSED, DONE, FAILED }

    @android.annotation.SuppressLint("MissingPermission")
    internal fun mangaDownload(
        context: Context, id: String, title: String, link: String, notice: DownloadNotice,
        completed: Int, total: Int, artwork: android.graphics.Bitmap?, failure: String? = null,
    ) {
        if (!systemAllowed(context) || !NotifySettings.get(context, NotifySettings.Key.ENABLED)) return
        ensureChannels(context)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .setAction(ACTION_OPEN_INBOX).setData(Uri.parse("yumeiro-download://manga/$id")).putExtra(EXTRA_LINK, link)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val active = notice == DownloadNotice.RUNNING || notice == DownloadNotice.PAUSED
        val progress = if (total > 0) " ($completed/$total)" else ""
        val text = when (notice) {
            DownloadNotice.RUNNING -> "Descargando$progress"
            DownloadNotice.PAUSED -> "Descarga pausada$progress"
            DownloadNotice.DONE -> "Descarga completada"
            DownloadNotice.FAILED -> failure ?: "No se pudo descargar el capítulo"
        }
        val builder = NotificationCompat.Builder(context, Channel.MANGA_DOWNLOAD.id)
            .setSmallIcon(R.drawable.ic_stat_yumeiro).setContentTitle(title).setContentText(text)
            .setContentIntent(open).setSilent(true).setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(active).setAutoCancel(!active)
        if (artwork != null) builder.setLargeIcon(artwork)
        if (active) builder.setProgress(total, completed, total <= 0)
        fun action(action: String, label: String) {
            val intent = Intent(context, MangaDownloadReceiver::class.java).setAction(action)
                .setData(Uri.parse("yumeiro-download://manga/$id")).putExtra(MangaDownloadReceiver.EXTRA_ID, id)
            val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            builder.addAction(0, label, pending)
        }
        when (notice) {
            DownloadNotice.RUNNING -> action(MangaDownloadReceiver.PAUSE, "Pausar")
            DownloadNotice.PAUSED -> action(MangaDownloadReceiver.RESUME, "Reanudar")
            DownloadNotice.FAILED -> action(MangaDownloadReceiver.RETRY, "Reintentar")
            DownloadNotice.DONE -> Unit
        }
        builder.addAction(0, "Ver la obra", open)
        val manager = NotificationManagerCompat.from(context)
        runCatching {
            if (!active) manager.cancel("manga-download-progress:$id", 0)
            manager.notify(if (active) "manga-download-progress:$id" else "manga-download-result:$id", 0, builder.build())
        }.onFailure { Log.w(TAG, "Manga download notification", it) }
    }

    internal fun clearMangaDownload(context: Context, id: String) {
        val manager = NotificationManagerCompat.from(context)
        manager.cancel("manga-download-progress:$id", 0)
        manager.cancel("manga-download-result:$id", 0)
    }

    /** True when Android lets Yumeiro show notifications at all. */
    fun systemAllowed(c: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        return NotificationManagerCompat.from(c).areNotificationsEnabled()
    }

    /** Why a notification would stay in the inbox instead of reaching the status bar. */
    enum class Block(val title: String, val hint: String) {
        NONE("", ""),
        PERMISSION(tr(R.string.notifications_are_not_allowed, "Notifications are not allowed"), tr(R.string.android_hasnt_given_yumeiro_permission_yet, "Android hasn't given Yumeiro permission yet. Tap Turn on and allow notifications.")),
        APP_OFF(tr(R.string.notifications_are_off_for_yumeiro, "Notifications are off for Yumeiro"), tr(R.string.theyre_turned_off_in_android_settings, "They're turned off in Android settings. Tap Turn on to switch them back on.")),
        MASTER_OFF(tr(R.string.show_notifications_is_off, "Show notifications is off"), tr(R.string.settings_notifications_show_notifications_keeps, "Settings → Notifications → Show notifications keeps everything in the inbox only.")),
        CHANNEL_OFF(tr(R.string.some_notification_types_are_off, "Some notification types are off"), tr(R.string.one_or_more_yumeiro_categories_are, "One or more Yumeiro categories are turned off in Android settings. Tap Turn on to check them.")),
    }

    /** True when the user (or the system) turned this channel off in Android settings. */
    fun channelBlocked(c: Context, ch: Channel): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val nm = c.getSystemService(NotificationManager::class.java) ?: return false
        val channel = nm.getNotificationChannel(ch.id) ?: return false
        if (channel.importance == NotificationManager.IMPORTANCE_NONE) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val group = channel.group?.let { nm.getNotificationChannelGroup(it) }
            if (group?.isBlocked == true) return true
        }
        return false
    }

    /** The first reason notifications of [kind] (or any kind) can't reach the shade. */
    fun block(c: Context, kind: Inbox.Kind? = null): Block {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return Block.PERMISSION
        if (!NotificationManagerCompat.from(c).areNotificationsEnabled()) return Block.APP_OFF
        if (!NotifySettings.get(c, NotifySettings.Key.ENABLED)) return Block.MASTER_OFF
        val channels = if (kind != null) listOf(channelFor(kind)) else listOf(Channel.EPISODES, Channel.DISCOVER, Channel.NEWS)
        if (channels.any { channelBlocked(c, it) }) return Block.CHANNEL_OFF
        return Block.NONE
    }

    private fun settingFor(kind: Inbox.Kind): NotifySettings.Key? = when (kind) {
        Inbox.Kind.EPISODE -> NotifySettings.Key.EPISODES
        Inbox.Kind.EXTENSION -> NotifySettings.Key.EXTENSIONS
        Inbox.Kind.PLAYLIST -> NotifySettings.Key.PLAYLISTS
        Inbox.Kind.NEWS, Inbox.Kind.INFO -> NotifySettings.Key.NEWS
        Inbox.Kind.NUDGE -> NotifySettings.Key.NUDGES
        Inbox.Kind.ALERT -> NotifySettings.Key.SERVICE
        Inbox.Kind.UPDATE -> null
    }

    private fun channelFor(kind: Inbox.Kind): Channel = when (kind) {
        Inbox.Kind.EPISODE -> Channel.EPISODES
        Inbox.Kind.EXTENSION, Inbox.Kind.PLAYLIST -> Channel.DISCOVER
        Inbox.Kind.NUDGE -> Channel.NUDGE
        Inbox.Kind.ALERT -> Channel.ALERTS
        else -> Channel.NEWS
    }

    /**
     * Adds [item] to the inbox and, unless [inboxOnly], shows it as a system notification.
     * Nothing happens when the user switched this kind off. Returns true when it was new.
     */
    /**
     * [immediate]: PUSH-1 (A6) for notices the owner sends (FCM): shown now, never held in [NotifyPacer]'s 12-minute queue.
     * Before, a push that came within 12 min of any other notice waited for an inexact alarm (hours in Doze, or never on
     * phones that stop alarms of closed apps), so "push doesn't arrive when the app is closed".
     */
    fun post(c: Context, item: Inbox.Item, notificationId: Int = item.id.hashCode(), inboxOnly: Boolean = false, immediate: Boolean = false, imageHeaders: Map<String, String> = emptyMap(), artwork: android.graphics.Bitmap? = null, deferArtwork: Boolean = true): Boolean {
        NotifySettings.init(c)
        settingFor(item.kind)?.let { if (!NotifySettings.get(c, it)) return false }
        if (!Inbox.add(c, item)) return false
        if (inboxOnly) return true
        ensureChannels(c)
        val why = block(c, item.kind)
        if (why != Block.NONE) { Log.i(TAG, "inbox only (${why.name}): ${item.id}"); return true }
        if (item.kind == Inbox.Kind.EPISODE) {
            showEpisodeSummary(c)
            show(c, item, episodeNotificationId(item), largeIcon = artwork, imageHeaders = imageHeaders, loadArtwork = deferArtwork && artwork == null)
            return true
        }
        // Round 13: paced, so a catch-up run never drops a pile of notifications at once.
        if (immediate && dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PUSH_NOW)) { show(c, item, notificationId); return true }
        NotifyPacer.offer(c, item, notificationId) { i, n -> show(c, i, n) }
        return true
    }

    /** Awaits the thumbnail during the chapter worker so it is present on the initial notification. */
    suspend fun postChapter(
        c: Context,
        item: Inbox.Item,
        imageHeaders: Map<String, String>,
        sourceCover: dev.asfakul.yumeiro.ui.image.SourceCover? = null,
    ) {
        NotifySettings.init(c)
        val artwork = if (settingFor(item.kind)?.let { NotifySettings.get(c, it) } != false && block(c, item.kind) == Block.NONE) {
            chapterArtwork(c, item, imageHeaders, sourceCover)
        } else null
        post(c, item, imageHeaders = imageHeaders, artwork = artwork, deferArtwork = false)
    }

    private suspend fun chapterArtwork(
        c: Context,
        item: Inbox.Item,
        headers: Map<String, String>,
        sourceCover: dev.asfakul.yumeiro.ui.image.SourceCover? = null,
    ): android.graphics.Bitmap? {
        val url = item.imageUrl?.takeIf { it.isNotBlank() } ?: return null
        return kotlinx.coroutines.withTimeoutOrNull(4500) {
            try {
                val request = coil.request.ImageRequest.Builder(c).data(sourceCover ?: url)
                    .allowHardware(false).size(192, 288).apply {
                        if (sourceCover != null) {
                            fetcherFactory(dev.asfakul.yumeiro.ui.image.SourceCoverFetcher.Factory)
                            diskCacheKey(sourceCover.url)
                        } else headers.forEach { (name, value) -> runCatching { addHeader(name, value) } }
                    }.build()
                when (val result = coil.Coil.imageLoader(c).execute(request)) {
                    is coil.request.SuccessResult -> result.drawable.toBitmap(
                        width = result.drawable.intrinsicWidth.coerceIn(1, 192),
                        height = result.drawable.intrinsicHeight.coerceIn(1, 288),
                    )
                    is coil.request.ErrorResult -> {
                        Log.d(TAG, "Notification artwork unavailable: ${item.id}", result.throwable)
                        null
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Notification artwork: ${item.id}", error)
                null
            }
        }
    }

    /** Shows a queued item now ([NotifyPacer]); settings and system blocks are checked again. */
    fun showNow(c: Context, item: Inbox.Item, notificationId: Int) {
        NotifySettings.init(c)
        settingFor(item.kind)?.let { if (!NotifySettings.get(c, it)) return }
        ensureChannels(c)
        if (block(c, item.kind) != Block.NONE) return
        if (item.kind == Inbox.Kind.EPISODE) showEpisodeSummary(c)
        show(c, item, if (item.kind == Inbox.Kind.EPISODE) episodeNotificationId(item) else notificationId)
    }

    /**
     * Sends a sample notification so the user can check sound, pop-up and status-bar icon.
     * Returns the reason when Android would hide it.
     */
    fun sendTest(c: Context): Block {
        val why = block(c, Inbox.Kind.NEWS)
        if (why != Block.NONE) return why
        ensureChannels(c)
        val now = System.currentTimeMillis()
        show(c, Inbox.Item("test-$now", Inbox.Kind.NEWS, tr(R.string.notifications_work, "Notifications work"),
            tr(R.string.this_is_how_yumeiro_tells_you, "This is how Yumeiro tells you about new episodes, extensions and news."), now), 0x7199)
        return Block.NONE
    }

    /** "N more in your inbox" when a sync found more than fits in the shade. */
    fun postSummary(c: Context, more: Int) {
        if (more <= 0 || block(c, Inbox.Kind.NEWS) != Block.NONE) return
        ensureChannels(c)
        val now = System.currentTimeMillis()
        NotifyPacer.offer(c, Inbox.Item("summary-$now", Inbox.Kind.NEWS, tr(R.string.more_updates, "%1\$s more updates", more),
            tr(R.string.open_your_yumeiro_inbox_to_see, "Open your Yumeiro inbox to see everything that's new."), now), 0x7198) { i, n -> show(c, i, n) }
    }

    private fun episodeNotificationId(item: Inbox.Item): Int = 0x60000000 or (item.id.hashCode() and 0x0fffffff)

    private fun showEpisodeSummary(c: Context) {
        val count = Inbox.items.value.count { it.kind == Inbox.Kind.EPISODE && !it.read }
        val manager = NotificationManagerCompat.from(c)
        if (count == 0) { manager.cancel(EPISODE_SUMMARY_ID); return }
        val open = Intent(c, MainActivity::class.java).setAction(ACTION_OPEN_INBOX)
            .putExtra(EXTRA_LINK, "inbox")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(c, EPISODE_SUMMARY_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val summaryBuilder = NotificationCompat.Builder(c, Channel.EPISODES.id)
            .setSmallIcon(R.drawable.ic_stat_yumeiro)
            .setContentTitle(if (count == 1) "Un nuevo capítulo" else "$count obras con capítulos nuevos")
            .setContentText("Toca para ver las novedades en Yumeiro")
            .setNumber(count)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setGroup(EPISODE_GROUP)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .setColor(0xFF8B5CF6.toInt())
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
        if (NotifySettings.get(c, NotifySettings.Key.SOUND)) summaryBuilder.setSound(soundUri(c)) else summaryBuilder.setSilent(true)
        val summary = summaryBuilder.build()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        try { manager.notify(EPISODE_SUMMARY_ID, summary) } catch (e: Exception) { Log.w(TAG, "episode summary", e) }
    }

    private fun show(c: Context, item: Inbox.Item, notificationId: Int, largeIcon: android.graphics.Bitmap? = null, imageHeaders: Map<String, String> = emptyMap(), loadArtwork: Boolean = true) {
        val open = Intent(c, MainActivity::class.java).setAction(ACTION_OPEN_INBOX).putExtra(EXTRA_ITEM, item.id)
            .apply { item.link?.let { putExtra(EXTRA_LINK, it) } }
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(c, notificationId, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(c, channelFor(item.kind).id)
            .setSmallIcon(R.drawable.ic_stat_yumeiro)
            .setContentTitle(item.title)
            .setContentText(item.body)
            .setStyle(if (largeIcon == null) NotificationCompat.BigTextStyle().bigText(item.body) else NotificationCompat.BigPictureStyle().bigPicture(largeIcon).bigLargeIcon(largeIcon))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setColor(0xFF8B5CF6.toInt())
        if (largeIcon != null) b.setLargeIcon(largeIcon).setOnlyAlertOnce(true)
        if (item.kind == Inbox.Kind.EPISODE) b.setGroup(EPISODE_GROUP).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
        if (NotifySettings.get(c, NotifySettings.Key.SOUND)) b.setSound(soundUri(c)) else b.setSilent(true)
        b.setPriority(when (item.kind) {
            Inbox.Kind.NUDGE -> NotificationCompat.PRIORITY_LOW
            Inbox.Kind.ALERT -> NotificationCompat.PRIORITY_HIGH
            else -> NotificationCompat.PRIORITY_DEFAULT
        })
            .setWhen(item.at).setShowWhen(true)
            .setCategory(when (item.kind) {
                Inbox.Kind.EPISODE -> NotificationCompat.CATEGORY_RECOMMENDATION
                Inbox.Kind.ALERT -> NotificationCompat.CATEGORY_STATUS
                Inbox.Kind.UPDATE -> NotificationCompat.CATEGORY_RECOMMENDATION
                else -> NotificationCompat.CATEGORY_SOCIAL
            })
        // Never let a bad notification crash a background worker.
        if (Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) return
        try { NotificationManagerCompat.from(c).notify(notificationId, b.build()) }
        catch (e: Exception) { Log.w(TAG, "notify", e) }
        if (loadArtwork && largeIcon == null && item.kind == Inbox.Kind.EPISODE && !item.imageUrl.isNullOrBlank() && artworkLoading.add(item.id)) {
            artworkScope.launch {
                try {
                    chapterArtwork(c, item, imageHeaders)?.let { show(c, item, notificationId, it) }
                } finally {
                    artworkLoading.remove(item.id)
                }
            }
        }
    }
}
