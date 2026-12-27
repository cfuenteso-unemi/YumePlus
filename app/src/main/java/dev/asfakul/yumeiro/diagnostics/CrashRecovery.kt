/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Process
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.asfakul.yumeiro.R

/**
 * Item 70 A/B: a crash while Yumeiro is on screen ends on a calm screen of its own ("Yumeiro had a problem",
 * Try again / Close) instead of Android's "keeps stopping" dialog. The report is already written (CrashLog).
 *
 * The screen lives in the small `:restart` process, where Application.onCreate does no set-up at all, so whatever
 * broke the app cannot break this screen too. It is plain Android views (no Compose, no app state), works with a
 * TV remote (Try again has focus first) and on API 24.
 *
 * A crash while the app is in the background keeps Android's own handling: a screen must never pop up from nowhere.
 * Try again is always the user's choice, so a crash at every start can never loop on its own (Safe Mode, item 72,
 * builds on the crash history).
 */
object CrashRecovery {
    const val EXTRA_PID = "pid"
    const val EXTRA_KIND = "kind"

    /**
     * Device tests only: called instead of ending the process, so a test (which lives in the app's process) can open
     * the screen without dying with it.
     */
    @androidx.annotation.VisibleForTesting @Volatile var endProcessForTests: (() -> Unit)? = null

    /** Pure: the recovery screen is shown only for a crash the user saw (app on screen). */
    fun shouldShow(onScreen: Boolean, recoveryProcess: Boolean): Boolean = onScreen && !recoveryProcess

    /**
     * Pure: on screen = an activity is started, or one was created in the last [JUST_OPENED_MS] (a crash while the
     * first screen is being built comes before onStart; that is the most common crash a user sees).
     */
    fun onScreen(started: Int, alive: Int, lastCreatedAgoMs: Long): Boolean =
        started > 0 || (alive > 0 && lastCreatedAgoMs in 0..JUST_OPENED_MS)

    const val JUST_OPENED_MS = 10_000L

    @Volatile private var started = 0
    @Volatile private var alive = 0
    @Volatile private var lastCreated = -1L

    /** Application.onCreate (from CrashLog.install): counts activities for [onScreenNow]. Main thread only. */
    fun watch(app: android.app.Application) {
        app.registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, b: Bundle?) { alive++; lastCreated = android.os.SystemClock.uptimeMillis() }
            override fun onActivityStarted(a: Activity) { started++ }
            override fun onActivityResumed(a: Activity) = Unit
            override fun onActivityPaused(a: Activity) = Unit
            override fun onActivityStopped(a: Activity) { started = (started - 1).coerceAtLeast(0) }
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) { alive = (alive - 1).coerceAtLeast(0) }
        })
    }

    fun onScreenNow(): Boolean =
        onScreen(started, alive, if (lastCreated < 0) -1 else android.os.SystemClock.uptimeMillis() - lastCreated)

    /** From the uncaught handler, after the report is written: opens the screen, then ends this process. */
    fun showAndEnd(context: Context, kind: String) {
        val app = context.applicationContext
        val i = Intent(app, CrashRecoveryActivity::class.java)
            // A device test lives in this process: the screen must not end it.
            .putExtra(EXTRA_PID, if (endProcessForTests != null) -1 else Process.myPid())
            .putExtra(EXTRA_KIND, kind)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        app.startActivity(i)
        endProcessForTests?.let { it(); return }
        Process.killProcess(Process.myPid())
        Runtime.getRuntime().exit(10)
    }
}

class CrashRecoveryActivity : Activity() {
    private companion object {
        val INK = Color.parseColor("#0E0E11")
        val ACCENT = Color.parseColor("#1DB954")
    }

    // The language picked in Yumeiro (not only the phone's); a broken settings file falls back to the phone's language.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(runCatching { dev.asfakul.yumeiro.l10n.AppLanguage.wrap(newBase) }.getOrDefault(newBase))
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The crashed process is ended by its own handler; this makes sure it is gone before Try again starts a new one.
        val pid = intent.getIntExtra(CrashRecovery.EXTRA_PID, -1)
        if (pid > 0 && pid != Process.myPid()) runCatching { Process.killProcess(pid) }

        window.decorView.setBackgroundColor(INK)
        runCatching { window.statusBarColor = INK; window.navigationBarColor = INK }

        val tryAgain = button(R.string.try_again, Color.BLACK, pill(ACCENT, 0), "crash_recovery_try_again") { tryAgain() }
        tryAgain.contentDescription = tryAgain.text
        // Remote / keyboard: the first key lands on Try again (touch mode keeps buttons unfocused, as everywhere).
        if (android.os.Build.VERSION.SDK_INT >= 26) tryAgain.isFocusedByDefault = true
        val close = button(R.string.close, Color.WHITE, pill(Color.TRANSPARENT, Color.parseColor("#4DFFFFFF")), "crash_recovery_close") {
            finishAndRemoveTask(); Runtime.getRuntime().exit(0)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(28), dp(48), dp(28), dp(48))
            addView(text(R.string.crash_recovery_title, Color.WHITE, 24f, bold = true).apply { tag = "crash_recovery_title" })
            addView(text(R.string.crash_recovery_body, Color.parseColor("#B3FFFFFF"), 16f, bold = false).apply {
                setLineSpacing(0f, 1.2f); setPadding(0, dp(12), 0, dp(28))
            })
            addView(tryAgain, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(View(this@CrashRecoveryActivity), LinearLayout.LayoutParams(1, dp(12)))
            addView(close, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(LinearLayout(this@CrashRecoveryActivity).apply {
                gravity = Gravity.CENTER
                addView(column, LinearLayout.LayoutParams(minOf(dp(520), resources.displayMetrics.widthPixels), LinearLayout.LayoutParams.WRAP_CONTENT))
            })
        })
        tryAgain.requestFocus()
    }

    private fun text(res: Int, color: Int, sp: Float, bold: Boolean) = TextView(this).apply {
        text = getString(res)
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    private fun pill(fill: Int, stroke: Int) = GradientDrawable().apply {
        cornerRadius = dp(28).toFloat(); setColor(fill); if (stroke != 0) setStroke(dp(1), stroke)
    }

    // A focused button must look focused with a remote (TV): it grows a little and is fully opaque.
    private fun button(res: Int, textColor: Int, bg: GradientDrawable, testTag: String, onClick: () -> Unit) = Button(this).apply {
        text = getString(res)
        isAllCaps = false
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        background = bg
        minHeight = dp(52)
        tag = testTag
        setOnClickListener { onClick() }
        setOnFocusChangeListener { v, has -> v.scaleX = if (has) 1.04f else 1f; v.scaleY = v.scaleX; v.alpha = if (has) 1f else 0.92f }
    }

    private fun tryAgain() {
        dev.asfakul.yumeiro.backup.Restart.launchIntent(this)?.let { l ->
            runCatching { startActivity(l.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
        }
        // CLEAR_TASK already finished this screen when the launch went into the same task.
        if (!isFinishing) finish()
        // This helper process is not needed once the app is open again.
        window.decorView.postDelayed({ Runtime.getRuntime().exit(0) }, 300)
    }
}
