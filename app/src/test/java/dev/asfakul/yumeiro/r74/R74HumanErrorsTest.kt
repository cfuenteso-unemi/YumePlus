/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import dev.asfakul.yumeiro.online.OnlineErrors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** 22-Dec item 76 A: no stack traces or exception names on screen; a plain message instead. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R74HumanErrorsTest {
    @Test fun technicalTextIsRecognised() {
        listOf(
            "kotlinx.serialization.MissingFieldException: Field 'id' is required",
            "IllegalStateException: closed",
            "lateinit property api has not been initialized",
            "Parameter specified as non-null is null: method x, parameter must not be null",
            "Index 3 out of bounds for length 2",
            "boom\n\tat dev.asfakul.yumeiro.X.run(X.kt:1)",
        ).forEach { assertTrue(it, OnlineErrors.looksTechnical(it)) }
        listOf("Wrong password", "Server Error (500)", "This font can't be used", "No internet connection")
            .forEach { assertFalse(it, OnlineErrors.looksTechnical(it)) }
    }

    @Test fun friendlyNeverPassesTechnicalTextThrough() {
        assertEquals("Plain", OnlineErrors.friendly(IllegalStateException("kotlin.UninitializedPropertyAccessException: lateinit property x"), "Plain"))
        assertEquals("The site is busy", OnlineErrors.friendly(RuntimeException("The site is busy"), "Plain"))
    }

    /** Source guard: no screen puts an exception's class name into a message. */
    @Test fun noExceptionNamesInScreenMessages() {
        val root = File("src/main/java/dev/asfakul/yumeiro/ui")
        assertTrue(root.isDirectory)
        val bad = root.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l ->
                val shown = "tr(R.string." in l || "AppMessages." in l || "Text(" in l
                if (shown && "javaClass.simpleName" in l && "Log." !in l) "${f.name}:${i + 1}" else null
            }
        }.toList()
        assertTrue("exception names on screen: $bad", bad.isEmpty())
    }
}
