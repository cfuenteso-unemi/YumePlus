/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r75 item 73: extension searches, title loads, links and Home rows (ExtensionCall.bounded) and plugin loading run
 * at THREAD_PRIORITY_BACKGROUND, so many extensions parsing at once never take CPU from the UI thread.
 * Fail-before: the lane was a view of Dispatchers.IO (normal priority 0).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R75ExtensionPriorityTest {
    @Test fun extensionCallsRunAtBackgroundPriority() = runBlocking {
        val prio = ExtensionCall.bounded(5_000) { Process.getThreadPriority(Process.myTid()) }
        assertEquals(Process.THREAD_PRIORITY_BACKGROUND, prio)
    }

    @Test fun extensionCallThreadsAreTheAppsOwn() = runBlocking {
        val name = ExtensionCall.bounded(5_000) { Thread.currentThread().name }
        assertTrue(name, name.startsWith("yu-call-"))
    }

    @Test fun atBackgroundGivesTheThreadItsPriorityBack() = runBlocking {
        withContext(Dispatchers.IO) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
            val inside = ExtensionThreads.atBackground { Process.getThreadPriority(Process.myTid()) }
            assertEquals(Process.THREAD_PRIORITY_BACKGROUND, inside)
            assertEquals(Process.THREAD_PRIORITY_DEFAULT, Process.getThreadPriority(Process.myTid()))
        }
    }
}
