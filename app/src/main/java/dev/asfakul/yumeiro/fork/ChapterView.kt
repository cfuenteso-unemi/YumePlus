/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes: chapter list as plain rows or cards with the cover, and one header shared by manga and novels.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.theme.TextPrimary

/** Chapter rows as a plain list or as cards with the cover, like the square button on the episode list. */
object ChapterView {
    private var choice by mutableStateOf<Boolean?>(null)
    private fun prefs(c: Context) = c.getSharedPreferences("fork_chapter_view", Context.MODE_PRIVATE)

    /** Cards by default, like the anime episode list; the choice is kept. */
    fun withCover(c: Context): Boolean = choice ?: prefs(c).getBoolean("cover", true)
    fun set(c: Context, on: Boolean) { choice = on; prefs(c).edit().putBoolean("cover", on).apply() }
}

@Composable
fun ChapterViewToggle() {
    val context = LocalContext.current
    val on = ChapterView.withCover(context)
    IconButton(onClick = { ChapterView.set(context, !on) }, modifier = Modifier.testTag("chapter_view_toggle")) {
        Icon(if (on) Icons.AutoMirrored.Filled.ViewList else Icons.Default.ViewAgenda, if (on) "Ver como lista" else "Ver con portada", tint = TextPrimary)
    }
}

/**
 * The chapter section's header for manga and novels: the count and the icon buttons (view, filters, order) in one
 * row, and the filter chips in a second row that scrolls sideways, so nothing is pushed off the screen.
 */
@Composable
fun ChapterHeader(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    chips: @Composable RowScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).testTag("chapter_header")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            ChapterViewToggle()
            actions()
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) { chips() }
    }
}
