package dev.asfakul.yumeiro.fork

import android.widget.Toast
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** forkbycarl: pull the shelf down to look for new chapters. Progress shows in the notification. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullToUpdate(novels: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    PullToRefreshBox(isRefreshing = false, onRefresh = {
        if (novels) NovelUpdateWorker.runNow(context) else MangaUpdateWorker.runNow(context)
        Toast.makeText(context, "Buscando capítulos…", Toast.LENGTH_SHORT).show()
    }) { content() }
}
