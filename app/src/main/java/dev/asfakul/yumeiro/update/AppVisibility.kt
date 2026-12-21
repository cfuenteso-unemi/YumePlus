/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.update

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Tiny started-activity counter (no extra dependency). Lets the updater install a silently
 * downloaded update only when the user has left the app, the way Messenger / Facebook do.
 */
object AppVisibility : Application.ActivityLifecycleCallbacks {
    @Volatile private var started = 0
    @Volatile private var installed = false

    val isForeground: Boolean get() = started > 0
    private var resumed = java.lang.ref.WeakReference<Activity>(null)
    private val onResumeActions = mutableMapOf<Int, (Activity) -> Unit>()

    fun whenResumed(id: Int, action: (Activity) -> Unit) {
        val activity = resumed.get()?.takeUnless { it.isFinishing || it.isDestroyed }
        if (activity != null) action(activity) else onResumeActions[id] = action
    }

    fun removeResumeAction(id: Int) { onResumeActions.remove(id) }

    private val catchUpThread = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "yu-catch-up").apply { isDaemon = true } }

    fun install(app: Application) {
        if (installed) return
        installed = true
        app.registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityStarted(activity: Activity) {
        started++
        if (started == 1) {
            UpdateManager.get(activity).onAppForegrounded()
            // Catch up on notifications that a battery manager may have held back.
            // R16 (ST-7): off the main thread. It decrypts a Keystore secret, asks the package
            // manager for the UnifiedPush distributor and may start WorkManager; on the stress
            // emulators that held MainActivity.onStart for 1.1-1.3 s (run 43680725238).
            val app = activity.applicationContext
            catchUpThread.execute { runCatching { dev.asfakul.yumeiro.notify.BackgroundWork.catchUp(app) } }
        }
    }

    override fun onActivityStopped(activity: Activity) {
        started = (started - 1).coerceAtLeast(0)
        // Configuration changes stop + restart the activity; the manager's grace delay covers it.
        if (started == 0 && !activity.isChangingConfigurations) UpdateManager.get(activity).onAppBackgrounded()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {
        resumed = java.lang.ref.WeakReference(activity)
        val actions = onResumeActions.values.toList()
        onResumeActions.clear()
        actions.forEach { it(activity) }
    }
    override fun onActivityPaused(activity: Activity) {
        if (resumed.get() === activity) resumed.clear()
    }
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
