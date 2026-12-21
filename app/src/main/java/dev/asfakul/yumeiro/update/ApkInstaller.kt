/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Verifies and installs a downloaded update APK through the platform [PackageInstaller].
 *
 * Security checks performed before handing the file to the system:
 *  - SHA-256 matches the digest GitHub / SHA256SUMS.txt publishes for the asset (required)
 *  - package name is exactly this app's package name
 *  - version code is strictly higher than the installed one
 *  - signing certificate matches the installed app (same constant release keystore)
 */
internal object ApkInstaller {

    const val ACTION_INSTALL_STATUS = "dev.asfakul.yumeiro.update.action.INSTALL_STATUS"

    class VerificationException(message: String) : Exception(message)

    fun canInstallPackages(context: Context): Boolean = dev.asfakul.yumeiro.OsCompat.canInstallPackages(context)

    /** Intent that opens "Install unknown apps" for this app (Android 8+). */
    fun unknownSourcesSettingsIntent(context: Context): Intent = dev.asfakul.yumeiro.OsCompat.unknownSourcesIntent(context)

    suspend fun verify(context: Context, apk: File, expectedSha256: String?) = withContext(Dispatchers.IO) {
        if (!apk.exists() || apk.length() == 0L) throw VerificationException("The downloaded file is missing.")

        // Fail closed: never install an update whose SHA-256 was not published with the release.
        if (expectedSha256.isNullOrBlank()) {
            throw VerificationException("No checksum was published for this update, so it can't be verified.")
        }
        val actual = sha256(apk)
        if (!actual.equals(expectedSha256, ignoreCase = true)) {
            throw VerificationException("Checksum mismatch. The download may be corrupted.")
        }

        val pm = context.packageManager
        val flags = dev.asfakul.yumeiro.OsCompat.SIGNING_FLAGS
        val archive: PackageInfo = pm.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw VerificationException("The downloaded file is not a valid APK.")

        if (archive.packageName != context.packageName) {
            throw VerificationException("This update is for a different app (${archive.packageName}).")
        }

        val installed = pm.getPackageInfo(context.packageName, flags)
        if (dev.asfakul.yumeiro.OsCompat.versionCode(archive) <= dev.asfakul.yumeiro.OsCompat.versionCode(installed)) {
            throw VerificationException("The downloaded version is not newer than the installed one.")
        }

        val newCerts = signerDigests(archive)
        val currentCerts = signerDigests(installed)
        // If the platform couldn't read archive signatures we let the system installer enforce it.
        if (newCerts.isNotEmpty() && currentCerts.isNotEmpty() && newCerts.intersect(currentCerts).isEmpty()) {
            throw VerificationException("Signature mismatch: this APK was not signed with the official key.")
        }
    }

    /** Streams the APK into a PackageInstaller session; the result arrives at [InstallResultReceiver]. */
    suspend fun install(context: Context, apk: File) {
        commitPackage(context, apk, context.packageName, releaseUpdate = true) {
            Intent(context, InstallResultReceiver::class.java)
                .setAction(ACTION_INSTALL_STATUS)
                .setPackage(context.packageName)
        }
    }

    /**
     * forkbycarl INSTALL-FIX: Chimahon's "legacy" installer (ExtensionInstallActivity): the system installer opened on a
     * content:// copy of the APK. Used when the session installer gives no answer (some OEM installers hang on it).
     */
    @Suppress("DEPRECATION")
    internal fun legacyInstallIntent(context: Context, apk: File): Intent {
        val dir = File(context.cacheDir, "extension-apks/legacy").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L }?.forEach { it.delete() }
        val copy = File(dir, apk.nameWithoutExtension.take(40) + "-" + System.currentTimeMillis() + ".apk")
        apk.copyTo(copy, overwrite = true)
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", copy)
        return Intent(Intent.ACTION_INSTALL_PACKAGE)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
    }

    internal fun openConfirmation(context: Context, confirmation: Intent) {
        context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** The caller validates the APK before committing. Both install flows use the same session transport. */
    internal suspend fun commitPackage(
        context: Context,
        apk: File,
        packageName: String,
        releaseUpdate: Boolean = false,
        statusIntent: (sessionId: Int) -> Intent,
    ): Int = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(apk.length())
            if (releaseUpdate) {
                setAppPackageName(packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setInstallReason(android.content.pm.PackageManager.INSTALL_REASON_USER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                // PACKAGE_SOURCE_OTHER (not DOWNLOADED_FILE): a self-update from the official signed
                // release is not a "file downloaded from the web", so Android doesn't apply the
                // restricted-settings treatment to it.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setPackageSource(PackageInstaller.PACKAGE_SOURCE_OTHER)
            } else {
                // forkbycarl INSTALL-FIX: extensions use exactly Chimahon's / Mihon's session (PackageInstallerInstaller):
                // only "no user action if possible". PACKAGE_SOURCE_DOWNLOADED_FILE + app package name + install reason
                // made the Honor / MagicOS installer sit on "Preparing the installer" forever, while the app's own
                // update (no DOWNLOADED_FILE) opened fine on the same phone.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        android.util.Log.d("YuExtensionInstall", "session_created package=$packageName session=$sessionId bytes=${apk.length()}")
        try {
            installer.openSession(sessionId).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apk.length()).use { out ->
                        input.copyTo(out, bufferSize = 1 shl 16)
                        session.fsync(out)
                    }
                }
                // FLAG_MUTABLE is required: the system fills in the status extras.
                val pending = PendingIntent.getBroadcast(
                    context, sessionId, statusIntent(sessionId),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pending.intentSender)
                android.util.Log.d("YuExtensionInstall", "session_committed package=$packageName session=$sessionId")
            }
        } catch (error: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw error
        }
        sessionId
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun signerDigests(info: PackageInfo): Set<String> = dev.asfakul.yumeiro.OsCompat.signerDigests(info).toSet()
}
