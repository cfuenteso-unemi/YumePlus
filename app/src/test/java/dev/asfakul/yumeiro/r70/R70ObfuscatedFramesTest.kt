package dev.asfakul.yumeiro.r70

import dev.asfakul.yumeiro.diagnostics.MainThreadWatchdog
import dev.asfakul.yumeiro.online.ExtensionGuard
import dev.asfakul.yumeiro.online.ExtensionWindowWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r70 item 8: in a release build R8 shortens class names ("bb.run"), so a frame from our own APK or a bundled
 * library must not count as extension code. Here `org.junit.Assert` / `org.hamcrest` stand in for such a class:
 * it is on the app's class path but outside every trusted prefix.
 */
class R70ObfuscatedFramesTest {
    @Test fun aClassInTheApkIsNotExtensionCode() {
        assertFalse(ExtensionGuard.frameIsExtension("org.junit.Assert"))
        assertFalse(ExtensionGuard.frameIsExtension("org.hamcrest.Matcher"))
        assertFalse(ExtensionWindowWatch.isExtensionClass("org.junit.Assert"))
    }

    @Test fun theSystemWebViewIsNotExtensionCode() {
        // v2.7.2 report: "extension code: J.N.VJZ < WV.te.onWindowVisibilityChanged < bb.run".
        assertFalse(ExtensionGuard.frameIsExtension("WV.te"))
        assertFalse(ExtensionGuard.frameIsExtension("J.N"))
    }

    @Test fun aClassOnlyInAnExtensionDexStillIs() {
        assertTrue(ExtensionGuard.frameIsExtension("com.example.hianime.HiAnimeProvider"))
        assertTrue(ExtensionGuard.frameIsExtension("bb"))
    }

    @Test fun anAppCrashWithAShortenedFrameIsNotSwallowed() {
        val e = RuntimeException("app bug").apply {
            stackTrace = arrayOf(StackTraceElement("org.junit.Assert", "run", "SourceFile", 1))
        }
        assertFalse(ExtensionGuard.isFromExtension(e))
    }

    @Test fun aFreezeInOurCodeIsNotBlamedOnAnExtension() {
        val trace = arrayOf(
            StackTraceElement("android.graphics.HardwareRenderer", "nSyncAndDrawFrame", null, -1),
            StackTraceElement("org.junit.Assert", "run", "SourceFile", 1),
        )
        assertEquals("", MainThreadWatchdog.extensionFrames(trace))
    }
}
