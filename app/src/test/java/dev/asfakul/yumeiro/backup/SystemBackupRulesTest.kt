/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.backup

import dev.asfakul.yumeiro.network.AppProxy
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r54 security audit: android:allowBackup="false" turns off cloud backup, but on Android 12+ it does NOT turn off
 * device-to-device transfer; only data_extraction_rules.xml decides what moves. Sign-in material (sealed account tokens,
 * the proxy password, the WebView cookie store) must be excluded from every section of both rule files.
 */
class SystemBackupRulesTest {
    private fun xml(name: String) = listOf("src/main/res/xml/$name", "app/src/main/res/xml/$name")
        .map(::File).first { it.exists() }.readText()

    private val required = listOf(
        """domain="sharedpref" path="online_secrets.xml"""",
        """domain="sharedpref" path="${AppProxy.SECRET_PREFS}.xml"""",
        """domain="root" path="app_webview/"""",
    )

    private fun missingIn(section: String) = required.filterNot { section.contains(it) }

    @Test fun deviceTransferAndCloudBackupKeepSignInsOnTheDevice() {
        val rules = xml("data_extraction_rules.xml")
        for (tag in listOf("cloud-backup", "device-transfer")) {
            val section = rules.substringAfter("<$tag>").substringBefore("</$tag>")
            assertTrue("$tag misses ${missingIn(section)}", missingIn(section).isEmpty())
        }
    }

    @Test fun legacyFullBackupKeepsSignInsOnTheDevice() {
        val rules = xml("backup_rules.xml")
        assertTrue("backup_rules.xml misses ${missingIn(rules)}", missingIn(rules).isEmpty())
    }

    @Test fun appBackupExcludesTheSamePrefs() {
        assertTrue(Backup.excludedPrefs.containsAll(listOf("online_secrets", AppProxy.SECRET_PREFS)))
    }
}
