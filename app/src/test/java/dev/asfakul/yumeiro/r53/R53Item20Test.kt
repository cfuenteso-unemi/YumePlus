/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.online.ExtensionFormats
import dev.asfakul.yumeiro.online.ExtensionRepo
import org.junit.Assert.assertEquals
import org.junit.Test

/** r53 item 20: "CNC Verse" (a name with a space) was dropped from the CNC repo; unsafe names still are. */
class R53Item20Test {
    @Test fun namesWithInnerSpacesAreKept() {
        val repo = ExtensionRepo(url = "https://r.example/CNC.json", name = "CNC", description = null, iconUrl = null, pluginLists = emptyList())
        val list = """[
          {"internalName":"CNC Verse","name":"CNC Verse","url":"https://r.example/builds/CNC Verse.cs3","version":117},
          {"internalName":"CNC Verse Mobile","url":"https://r.example/builds/CNC Verse Mobile.cs3"},
          {"internalName":"Watch32","url":"https://r.example/builds/Watch32.cs3"},
          {"internalName":"../evil","url":"https://r.example/x.cs3"},
          {"internalName":" lead","url":"https://r.example/y.cs3"},
          {"internalName":"a/b","url":"https://r.example/z.cs3"}
        ]"""
        val names = ExtensionFormats.parsePlugins("https://r.example/builds/plugins.json", list, repo).map { it.internalName }
        assertEquals(listOf("CNC Verse", "CNC Verse Mobile", "Watch32", "lead"), names)
    }
}
