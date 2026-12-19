/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView

/** r62: the process's window roots (activity, dialogs, pop-ups, extension windows) and the WebViews in them. */
object WindowRoots {
    /** The activity's own window is the first root of the application window type; dialogs come later. */
    fun activityRoot(roots: List<View>): View? = roots.firstOrNull { r ->
        (r.layoutParams as? android.view.WindowManager.LayoutParams)?.type == android.view.WindowManager.LayoutParams.TYPE_BASE_APPLICATION
    } ?: roots.firstOrNull()

    fun concealed(root: View): Boolean = ((root.layoutParams as? android.view.WindowManager.LayoutParams)?.alpha ?: 1f) <= 0.01f

    fun forEachWebView(v: View, block: (WebView) -> Unit) {
        if (v is WebView) { block(v); return }
        if (v is ViewGroup) for (i in 0 until v.childCount) v.getChildAt(i)?.let { forEachWebView(it, block) }
    }

    /** Every root window of this process (activities, dialogs, pop-ups, extension windows). */
    @Suppress("UNCHECKED_CAST")
    fun all(): List<View> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) android.view.inspector.WindowInspector.getGlobalWindowViews()
        else {
            val cls = Class.forName("android.view.WindowManagerGlobal")
            val g = cls.getMethod("getInstance").invoke(null)
            val lock = cls.getDeclaredField("mLock").apply { isAccessible = true }.get(g)!!
            synchronized(lock) { ArrayList(cls.getDeclaredField("mViews").apply { isAccessible = true }.get(g) as List<View>) }
        }
    }.getOrElse { emptyList() }
}
