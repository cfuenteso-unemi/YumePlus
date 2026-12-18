/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import android.content.Context
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/** The added websites on disk: filesDir/websites/sites.json (all profiles; [WebsiteSources] keeps the person's own). */
internal object SiteStore {
    private val listSer = ListSerializer(SiteProbe.Profile.serializer())

    private fun file(context: Context) = File(File(context.filesDir, "websites").apply { mkdirs() }, "sites.json")

    fun load(context: Context): List<SiteProbe.Profile> =
        dev.asfakul.yumeiro.data.SafeJsonFile.read(file(context)) { WebsiteProvider.json.decodeFromString(listSer, it) }.value.orEmpty()

    fun save(context: Context, list: List<SiteProbe.Profile>) =
        dev.asfakul.yumeiro.data.SafeJsonFile.write(file(context), WebsiteProvider.json.encodeToString(listSer, list.distinctBy { it.base }))
}
