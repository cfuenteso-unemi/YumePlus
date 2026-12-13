/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LEAK-FVG-1 (r51 LeakDetectionDeviceTest on api36: a destroyed MainActivity, 1.4 MB, stayed reachable through
 * InputMethodManager -> ViewRootImpl -> mTreeObserver -> ForeignViewGuard's listener). The guard's two window
 * listeners must be gone from the window's ViewTreeObserver once the activity is destroyed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ForeignViewGuardLeakTest {
    private fun count(o: ViewTreeObserver, field: String): Int {
        val f = ViewTreeObserver::class.java.getDeclaredField(field).apply { isAccessible = true }
        val list = f.get(o) ?: return 0
        return list.javaClass.getDeclaredMethod("size").apply { isAccessible = true }.invoke(list) as Int
    }

    @Test fun windowListenersAreRemovedWhenTheActivityIsDestroyed() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val decor = controller.get().window.decorView
        val tree = decor.viewTreeObserver
        val layoutBefore = count(tree, "mOnGlobalLayoutListeners")
        val focusBefore = count(tree, "mOnGlobalFocusListeners")

        ForeignViewGuard.attach(controller.get())
        assertEquals("layout listener added", layoutBefore + 1, count(decor.viewTreeObserver, "mOnGlobalLayoutListeners"))
        assertEquals("focus listener added", focusBefore + 1, count(decor.viewTreeObserver, "mOnGlobalFocusListeners"))

        val attached = decor.viewTreeObserver
        controller.pause().stop().destroy()
        assertEquals("layout listener kept after destroy (leaks the activity)", layoutBefore, count(attached, "mOnGlobalLayoutListeners"))
        assertEquals("focus listener kept after destroy (leaks the activity)", focusBefore, count(attached, "mOnGlobalFocusListeners"))
    }
}
