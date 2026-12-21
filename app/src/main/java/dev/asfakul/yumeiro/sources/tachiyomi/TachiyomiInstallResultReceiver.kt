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
import dev.asfakul.yumeiro.storage.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TachiyomiInstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TachiyomiExtensions.ACTION_PACKAGE_OPERATION) return
        val requestId = intent.getIntExtra(TachiyomiExtensions.EXTRA_PACKAGE_OPERATION_ID, -1)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val reason = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        if (!TachiyomiExtensions.hasPackageOperation(requestId)) return
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirmation == null) {
                    TachiyomiExtensions.completePackageOperation(requestId, Result.failure(IllegalStateException("Android did not provide an installation confirmation screen.")))
                } else {
                    dev.asfakul.yumeiro.update.AppVisibility.whenResumed(requestId) { activity ->
                        if (TachiyomiExtensions.hasPackageOperation(requestId) && TachiyomiExtensions.packageDialogOpened(requestId)) {
                            runCatching { activity.startActivity(confirmation) }
                                .onSuccess {
                                    AppLog.extension(context, "confirmación abierta", "request=$requestId")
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
                val reasonText = if (status == PackageInstaller.STATUS_FAILURE_ABORTED) "Cancelado" else "Android"
                TachiyomiExtensions.completePackageOperation(requestId,
                    Result.failure(TachiyomiExtensions.PackageFailure(status, "$reasonText ($status): $message")))
            }
        }
        AppLog.extension(context, "receiver", "request=$requestId session=$session status=$status $reason")
    }
}

class TachiyomiPackageChangedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.data?.schemeSpecificPart ?: return
        val action = intent.action
        if (action == Intent.ACTION_PACKAGE_REMOVED && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        if ((action == Intent.ACTION_PACKAGE_ADDED || action == Intent.ACTION_PACKAGE_REPLACED) &&
            TachiyomiExtensions.packageInstalled(context, pkg)) return
        val known = TachiyomiExtensions.state.value.installed.any { it.pkg == pkg }
        if (!known && !TachiyomiExtensions.isExtensionPackage(context, pkg)) return
        AppLog.extension(context, "cambio de paquete", "$pkg ${intent.action}")
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                TachiyomiExtensions.reload(context.applicationContext)
            } catch (e: Exception) {
                AppLog.extension(context, "error de recarga", "$pkg $e")
            } finally {
                pending.finish()
            }
        }
    }
}
