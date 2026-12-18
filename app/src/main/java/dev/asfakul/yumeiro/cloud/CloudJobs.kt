/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import android.content.Context
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.SecretBox
import kotlinx.serialization.json.Json
import java.io.File

/** r53 item 27 (3, 11): the record of a half-done upload, so a retry goes on from the next part. */
internal object CloudJobs {
    private val json = Json { ignoreUnknownKeys = true }

    fun file(context: Context, id: String) = File(Profiles.file(context, "ytg_cloud_jobs").apply { mkdirs() }, id.filter { it.isLetterOrDigit() || it == '@' } + ".json")
    fun load(context: Context, id: String): CloudUpload.Job? = runCatching { json.decodeFromString(CloudUpload.Job.serializer(), file(context, id).readText()) }.getOrNull()
    fun save(context: Context, job: CloudUpload.Job) { file(context, job.id).writeText(json.encodeToString(CloudUpload.Job.serializer(), job)) }

    /** ASK: the passphrase given for one upload, sealed only until that upload is done or deleted. */
    fun putPassphrase(id: String, passphrase: String): Boolean {
        val sealed = SecretBox.seal(passphrase) ?: return false
        CloudSettings.secretPrefs?.edit()?.putString("job_pass_$id", sealed)?.apply()
        return true
    }
    fun passphrase(id: String): CharArray? = CloudSettings.secretPrefs?.getString("job_pass_$id", null)?.let(SecretBox::open)?.toCharArray()
    fun dropPassphrase(id: String) { CloudSettings.secretPrefs?.edit()?.remove("job_pass_$id")?.apply() }

    /** The TDENC2 header and key of an encrypted upload. */
    fun seal(job: CloudUpload.Job, pass: CharArray): CloudStream.Seal {
        val header = CloudCrypt.readHeader(android.util.Base64.decode(job.header, android.util.Base64.NO_WRAP)) ?: throw java.io.IOException("The upload record is damaged: delete it and save it again")
        return CloudStream.Seal(header, CloudCrypt.key(pass, header), job.total)
    }
}
