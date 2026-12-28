/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Item 70: the app-wide coroutine handler's line, and that the service file names it. */
class CoroutineCrashRecorderTest {
    @Test fun line() {
        assertEquals(
            "uncaught in coroutine sync: SocketTimeoutException, Network (fatal)",
            CoroutineCrashRecorder.line("sync", java.net.SocketTimeoutException("timeout")),
        )
        assertTrue(CoroutineCrashRecorder.line(null, IllegalStateException()).startsWith("uncaught in coroutine (unnamed): "))
    }

    @Test fun serviceFileNamesTheHandler() {
        val f = File("src/main/resources/META-INF/services/kotlinx.coroutines.CoroutineExceptionHandler")
        assertEquals(CoroutineCrashRecorder::class.java.name, f.readText().trim())
    }
}
