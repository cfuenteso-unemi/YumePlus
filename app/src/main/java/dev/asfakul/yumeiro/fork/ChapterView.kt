package dev.asfakul.yumeiro.fork

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.theme.TextPrimary

/** Chapter rows as a plain list or with the cover, like the square button on the episode list. */
object ChapterView {
    private var choice by mutableStateOf<Boolean?>(null)
    private fun prefs(c: Context) = c.getSharedPreferences("fork_chapter_view", Context.MODE_PRIVATE)

    fun withCover(c: Context): Boolean = choice ?: prefs(c).getBoolean("cover", false)
    fun set(c: Context, on: Boolean) { choice = on; prefs(c).edit().putBoolean("cover", on).apply() }
}

@Composable
fun ChapterViewToggle() {
    val context = LocalContext.current
    val on = ChapterView.withCover(context)
    IconButton(onClick = { ChapterView.set(context, !on) }) {
        Icon(if (on) Icons.AutoMirrored.Filled.ViewList else Icons.Default.ViewAgenda, if (on) "Ver como lista" else "Ver con portada", tint = TextPrimary)
    }
}
