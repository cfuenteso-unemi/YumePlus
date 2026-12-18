package dev.asfakul.yumeiro.ui.screens.cloud

import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.cloud.CloudEntry
import dev.asfakul.yumeiro.cloud.CloudIndex
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.download.DownloadSize
import dev.asfakul.yumeiro.ui.screens.sites.durationText

/** The folders and files shown: one title's files when [titleKey] is set (no folders), else [folder]'s listing. */
internal fun listingFor(data: dev.asfakul.yumeiro.cloud.CloudIndexData, folder: String, titleKey: String?): Pair<List<String>, List<CloudEntry>> =
    if (titleKey == null) CloudIndex.Rules.listing(data, folder)
    else emptyList<String>() to data.entries.filter { it.titleKey == titleKey }.sortedBy { it.name.lowercase() }

/** One file row's detail line: size · length · height · part count. */
internal fun detailOf(e: CloudEntry): String = buildList {
    add(DownloadSize.sizeText(e.size))
    if (e.durationSec > 0) add(durationText(e.durationSec))
    if (e.height > 0) add("${e.height}p")
    if (e.parts.size > 1) add(tr(R.string.cloud_parts_n, "%1\$d parts", e.parts.size))
}.joinToString(" · ")
