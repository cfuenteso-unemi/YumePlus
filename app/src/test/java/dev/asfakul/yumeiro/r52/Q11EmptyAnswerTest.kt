package dev.asfakul.yumeiro.r52

import com.fasterxml.jackson.databind.ObjectMapper
import dev.asfakul.yumeiro.online.OnlineErrors
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Q11 (r52): DoFlix's home rows failed with Jackson's "No content to map due to end-of-input", shown to people as is.
 * That is an empty answer from the site; [OnlineErrors.isEmptyAnswer] spots it so the message says so.
 */
class Q11EmptyAnswerTest {
    private fun thrown(block: () -> Unit): Throwable = runCatching(block).exceptionOrNull() ?: error("did not throw")

    @Test fun jacksonOnAnEmptyBodyIsAnEmptyAnswer() {
        val e = thrown { ObjectMapper().readValue("", Map::class.java) }
        assertTrue(e.toString(), OnlineErrors.isEmptyAnswer(listOf(e)))
        // Wrapped by the extension or the app, as in the device log.
        assertTrue(OnlineErrors.isEmptyAnswer(listOf(RuntimeException("home failed", e), e)))
    }

    @Test fun otherJsonErrorsAreNot() {
        val e = thrown { ObjectMapper().readValue("{\"a\":", Map::class.java) }
        assertFalse(e.toString(), OnlineErrors.isEmptyAnswer(listOf(e)))
        assertFalse(OnlineErrors.isEmptyAnswer(listOf(IllegalStateException("No content"))))
    }
}
