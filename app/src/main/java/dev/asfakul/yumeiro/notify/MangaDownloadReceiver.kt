package dev.asfakul.yumeiro.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.asfakul.yumeiro.sources.manga.MangaOffline

class MangaDownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        MangaOffline.notificationAction(context, id, action)
    }

    companion object {
        const val EXTRA_ID = "manga_download_id"
        const val PAUSE = "dev.asfakul.yumeiro.manga_download.PAUSE"
        const val RESUME = "dev.asfakul.yumeiro.manga_download.RESUME"
        const val RETRY = "dev.asfakul.yumeiro.manga_download.RETRY"
    }
}
