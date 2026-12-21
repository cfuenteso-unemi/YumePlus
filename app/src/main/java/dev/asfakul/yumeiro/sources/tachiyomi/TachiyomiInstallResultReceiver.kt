/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.tachiyomi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TachiyomiInstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TachiyomiExtensions.ACTION_PACKAGE_OPERATION) return
        val requestId = intent.getIntExtra(TachiyomiExtensions.EXTRA_PACKAGE_OPERATION_ID, -1)
        if (requestId < 0 || !TachiyomiExtensions.hasPackageOperation(requestId)) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        android.util.Log.d("YuExtensionInstall", "result request=$requestId session=${intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)} status=$status")
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirmation == null) {
                    TachiyomiExtensions.completePackageOperation(requestId, Result.failure(IllegalStateException("Android did not provide an installation confirmation screen.")))
                } else {
                    dev.asfakul.yumeiro.update.AppVisibility.whenResumed(requestId) { activity ->
                        if (TachiyomiExtensions.hasPackageOperation(requestId)) {
                            runCatching { activity.startActivity(confirmation) }
                                .onSuccess {
                                    android.util.Log.d("YuExtensionInstall", "confirmation_opened request=$requestId")
                                    TachiyomiExtensions.packageDialogOpened(requestId)
                                }
                                .onFailure {
                                    android.util.Log.w("YuExtensionInstall", "confirmation_failed request=$requestId", it)
                                    TachiyomiExtensions.completePackageOperation(requestId, Result.failure(it))
                                }
                        }
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS ->
                TachiyomiExtensions.completePackageOperation(requestId, Result.success(Unit))
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?.takeIf { it.isNotBlank() } ?: "Android package operation failed."
                TachiyomiExtensions.completePackageOperation(requestId, Result.failure(IllegalStateException("Android ($status): $message")))
            }
        }
    }
}

class TachiyomiPackageChangedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.data?.schemeSpecificPart ?: return
        if ((intent.action == Intent.ACTION_PACKAGE_REMOVED) && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        val known = pkg in TachiyomiExtensions.state.value.installed.map(TachiyomiExtensions.Installed::pkg)
        if (!known && !TachiyomiExtensions.isExtensionPackage(context, pkg)) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { TachiyomiExtensions.reload(context.applicationContext) }
                .onFailure { android.util.Log.e("TachiyomiExt", "refresh after package change: $pkg", it) }
        }
    }
}
