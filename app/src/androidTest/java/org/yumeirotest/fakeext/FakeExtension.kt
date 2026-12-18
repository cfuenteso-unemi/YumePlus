/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package org.yumeirotest.fakeext

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.PixelFormat
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView

/**
 * ADR-014 test extension. It lives outside the app's packages, so Yumeiro treats its code as
 * extension code, exactly like a class from a .cs3 dex. It opens the windows real extensions open:
 * a donation prompt (wording as in phisher98's DonationManager), a login form, a window added from
 * a worker thread and a window with a dead token.
 */
object FakeExtension {
    fun donation(activity: Activity): AlertDialog = AlertDialog.Builder(activity)
        .setTitle("Support the developer")
        .setMessage("If you enjoy these extensions, consider donating on Ko-fi.")
        .setPositiveButton("Donate", null).setNegativeButton("Later", null)
        .show()

    /**
     * r55 item 29: an extension's own Cloudflare check window, as XD Movies opens it (CfWebViewDialog): a title, a line
     * naming the site and a WebView whose page shows a Turnstile box. The page is local (no network); its address is
     * [siteUrl], so Yumeiro reads the site from it.
     */
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    fun securityCheck(activity: Activity, siteUrl: String): AlertDialog {
        val web = android.webkit.WebView(activity)
        web.settings.javaScriptEnabled = true
        web.loadDataWithBaseURL(
            siteUrl,
            "<html><head><title>Just a moment...</title></head><body><h2>Verify you are human</h2>" +
                "<div class=\"cf-turnstile\" style=\"width:300px;height:65px;border:1px solid #888\">Verify you are human</div></body></html>",
            "text/html", "utf-8", siteUrl,
        )
        val box = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(TextView(activity).apply { text = "FakeExt · protected by Cloudflare" })
            addView(web, android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, 600))
        }
        return AlertDialog.Builder(activity).setTitle("Quick security check").setView(box)
            .setNegativeButton("Cancel", null).show()
    }

    fun login(activity: Activity): AlertDialog = AlertDialog.Builder(activity)
        .setTitle("Log in to FakeExt")
        .setView(EditText(activity).apply { hint = "Username" })
        .setPositiveButton("Log in", null).setNegativeButton("Cancel", null)
        .show()

    /** Shows a dialog-type window with a token that belongs to no screen, from a main-thread post (as after the activity went away). */
    fun postDeadTokenWindow(activity: Activity) {
        val view = TextView(activity).apply { text = "Choose a server" }
        Handler(Looper.getMainLooper()).post {
            val wm = activity.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.addView(view, WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION, 0, PixelFormat.TRANSLUCENT,
            ).apply { token = Binder() })
        }
    }

    /** An extension callback that throws on the main thread. */
    fun postThrowingCallback() {
        Handler(Looper.getMainLooper()).post { throw IllegalStateException("FakeExtension callback failed") }
    }
}
