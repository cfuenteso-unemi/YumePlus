/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.benchmark

import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

/** r63 item 28a: the bundled test clip, opened the way a file manager opens a video (profile journey, player benchmark). */
internal object LocalVideo {
    /** Copies the bundled 2 s test clip to shared Movies and returns its path (null when there is no external dir). */
    fun put(device: UiDevice): String? {
        val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context
        val own = java.io.File(ctx.getExternalFilesDir(null) ?: return null, "yu_profile.mp4")
        ctx.assets.open("yu_profile.mp4").use { i -> own.outputStream().use { i.copyTo(it) } }
        val path = "/sdcard/Movies/yu_profile.mp4"
        device.executeShellCommand("cp ${own.absolutePath} $path")
        return path
    }

    /** Opens [path] in the app the way a file manager does (VIEW, video/mp4) and waits for its window. */
    fun open(device: UiDevice, path: String) {
        device.executeShellCommand("am start -W -a android.intent.action.VIEW -d file://$path -t video/mp4 -p $TARGET")
        device.wait(Until.hasObject(By.pkg(TARGET).depth(0)), 10_000)
    }
}
