/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.backup

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** B16: Vega / Nuvio / SkyStream plugins are part of a backup (list = sources, files = code). */
@RunWith(RobolectricTestRunner::class)
class GroupMBackupScriptsTest {
    @Test fun onlyMatchingSourceConsumesItsPendingSettings() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val queue = context.getSharedPreferences(PendingRestore.SOURCE_QUEUE, 0)
        val prefs = context.getSharedPreferences("source_42", 0)
        prefs.edit().putString("password", "local").commit()
        val incoming = PrefCodec.encode(mapOf("language" to "es", "password" to "foreign"))
        queue.edit().putString("source_42", incoming.toString()).commit()
        PendingRestore.applySource(context, 99)
        assertTrue(queue.contains("source_42"))
        PendingRestore.applySource(context, 42)
        assertFalse(queue.contains("source_42"))
        assertEquals("es", prefs.getString("language", null))
        assertEquals("local", prefs.getString("password", null))
    }

    @Test fun apkSettingsFollowSourcesWithoutCredentialsOrTrust() {
        val all = JSONObject()
            .put("source_-42", JSONObject().put("language", "es").put("access_token", "private"))
            .put("tachiyomi_bridge", JSONObject().put("trusted_v2", "local"))
        val sources = Backup.filterPrefs(all, setOf(Backup.Section.SOURCES))
        assertEquals("es", sources.getJSONObject("source_-42").getString("language"))
        assertFalse(sources.getJSONObject("source_-42").has("access_token"))
        assertFalse(sources.has("tachiyomi_bridge"))
        assertFalse(Backup.filterPrefs(all, setOf(Backup.Section.SETTINGS)).has("source_-42"))
        assertEquals(Backup.Section.SOURCES, PrefSections.sectionOf("source_42@p2", "language"))
    }

    @Test fun scriptPluginsAreBackedUp() {
        assertEquals(Backup.Section.SOURCES, Backup.sectionOf("files/scripts/registry.json"))
        assertFalse(Backup.isCode("files/scripts/registry.json"))
        val code = "files/scripts/vega/0123456789ab/openfilms/catalog.js"
        assertTrue(Backup.isCode(code))
        assertEquals(Backup.Section.EXTENSION_FILES, Backup.sectionOf(code))
        assertEquals(Backup.Section.EXTENSION_FILES, Backup.sectionOf("files/scripts/skystream/0123456789ab/p/plugin.sky"))
        assertTrue("scripts is a data folder", "scripts" in Backup.dataDirs)
        assertEquals(Backup.Section.SOURCES, PrefSections.sectionOf("script_kv_vega_0123456789ab_openfilms", "token"))
    }

    @Test fun restoreScreenCountsScriptPlugins() {
        val m = JSONObject().put("extensions", JSONArray().put(JSONObject())).put("tachiyomi", JSONArray())
            .put("scripts", JSONArray().put(JSONObject()).put(JSONObject()))
        assertEquals(3, Backup.infoOf(m, emptySet(), false).extensions)
    }
}
