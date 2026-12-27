/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.r72

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** 22-Dec item 33: page loads that became skeletons stay skeletons (a spinner coming back fails here). */
class R72NoSpinnerGuardTest {
    private val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
    private fun src(path: String) = File(root, "dev/asfakul/yumeiro/$path").readText()

    @Test fun telegramConnectingIsASkeleton() {
        val s = src("ui/screens/sites/TelegramHome.kt")
        assertEquals(0, Regex("""YuLoader\([^)]*tg_connecting""").findAll(s).count())
    }

    @Test fun pageLoadsUseSkeletons() {
        assertEquals("tracked lists", 0, Regex("""\bYuLoader\(""").findAll(src("ui/screens/library/TrackedListsScreen.kt")).count())
        assertEquals("tracking settings", 0, Regex("""tracking_loading[^\n]*YuLoader""").findAll(src("ui/screens/settings/PrivacyTrackingBackup.kt")).count())
    }
}
