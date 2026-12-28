package dev.asfakul.yumeiro.online.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPerExtensionTest {
    @Test fun oneExtensionAtATimeLetsTheOtherOneRun() = runTest {
        val slots = DownloadSlots(MutableStateFlow(3), MutableStateFlow(1))
        launch { slots.acquire("a1", "site-a") }
        launch { slots.acquire("a2", "site-a") }
        launch { slots.acquire("b1", "site-b") }
        advanceUntilIdle()
        assertEquals(setOf("a1", "b1"), slots.runningNow())
        assertEquals(listOf("a2"), slots.waitingNow())
        slots.release("a1")
        advanceUntilIdle()
        assertTrue("a2" in slots.runningNow())
    }

    @Test fun noLimitPerExtensionKeepsTheSharedLimit() = runTest {
        val slots = DownloadSlots(MutableStateFlow(2), MutableStateFlow(0))
        launch { slots.acquire("a1", "site-a") }
        launch { slots.acquire("a2", "site-a") }
        launch { slots.acquire("a3", "site-a") }
        advanceUntilIdle()
        assertEquals(setOf("a1", "a2"), slots.runningNow())
        assertEquals(listOf("a3"), slots.waitingNow())
        slots.release("a1")
        advanceUntilIdle()
        assertEquals(setOf("a2", "a3"), slots.runningNow())
    }
}
