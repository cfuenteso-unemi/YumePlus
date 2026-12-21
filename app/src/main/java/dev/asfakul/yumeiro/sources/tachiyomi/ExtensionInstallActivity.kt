package dev.asfakul.yumeiro.sources.tachiyomi

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock

internal class ExtensionInstallCancelled : IllegalStateException("Android canceló o rechazó la instalación.")

/** Launches the Android installer in the foreground and reports its activity result. */
class ExtensionInstallActivity : Activity() {
    private var ignoreCancellationUntil = 0L
    private var earlyCancellation = false
    private val finishEarlyCancellation = Runnable {
        if (earlyCancellation && hasWindowFocus()) finishWithResult(RESULT_CANCELED)
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val apk = intent.data
        if (requestId < 0 || apk == null || !TachiyomiExtensions.hasPackageOperation(requestId)) {
            finish()
            return
        }
        if (savedInstanceState != null) return

        val install = Intent(Intent.ACTION_INSTALL_PACKAGE)
            .setDataAndType(apk, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
        if (runCatching { packageManager.getPackageInfo("com.miui.packageinstaller", 0) }.isSuccess) {
            ignoreCancellationUntil = SystemClock.elapsedRealtime() + 1000
        }
        try {
            startActivityForResult(install, INSTALL_REQUEST)
        } catch (error: Exception) {
            complete(Result.failure(error))
        }
    }

    @Deprecated("Receives the platform package installer's result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != INSTALL_REQUEST) return
        if (resultCode == RESULT_CANCELED && SystemClock.elapsedRealtime() < ignoreCancellationUntil) {
            earlyCancellation = true
            window.decorView.postDelayed(finishEarlyCancellation, 1000)
            return
        }
        finishWithResult(resultCode)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && earlyCancellation && SystemClock.elapsedRealtime() >= ignoreCancellationUntil) {
            finishWithResult(RESULT_CANCELED)
        }
    }

    override fun onDestroy() {
        window.decorView.removeCallbacks(finishEarlyCancellation)
        super.onDestroy()
    }

    private fun finishWithResult(resultCode: Int) {
        val result = when (resultCode) {
            RESULT_OK -> Result.success(Unit)
            RESULT_CANCELED -> Result.failure(ExtensionInstallCancelled())
            else -> Result.failure(IllegalStateException("El instalador de Android devolvió el código $resultCode."))
        }
        complete(result)
    }

    private val requestId: Int
        get() = intent.getIntExtra(TachiyomiExtensions.EXTRA_PACKAGE_OPERATION_ID, -1)

    private fun complete(result: Result<Unit>) {
        earlyCancellation = false
        TachiyomiExtensions.completePackageOperation(requestId, result)
        finish()
    }

    companion object {
        internal const val APK_MIME = "application/vnd.android.package-archive"
        private const val INSTALL_REQUEST = 500
    }
}
