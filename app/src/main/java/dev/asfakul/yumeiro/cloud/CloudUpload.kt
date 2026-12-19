/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import android.content.Context
import dev.asfakul.yumeiro.online.telegram.td.TdClient
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.online.telegram.td.TgAuthState
import dev.asfakul.yumeiro.online.telegram.td.long
import dev.asfakul.yumeiro.online.telegram.td.obj
import dev.asfakul.yumeiro.online.telegram.td.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * r53 item 27 (2, 3, 9, 11): puts one finished-or-streamed download into YTG Cloud, part by part.
 *
 * A part is made in the app's private cache (a slice of a saved file, or fetched straight from a direct link with
 * [CloudSettings.State.chunks] connections), sealed with TDENC2 when asked, uploaded through TDLib, then deleted at
 * once; the next part is made while one uploads (never more than one ahead, so the phone holds at most two parts).
 * Done parts are written to a job record, so a retry (network back, app restarted, signed in again) goes on from
 * the next part. Telegram's "wait N seconds" is waited out. Nothing partial stays on the phone.
 */
object CloudUpload {
    /** Parts made from a link: small, so the phone never holds much (D53-14). */
    const val STREAM_PART = 256L * 1024 * 1024
    /** r54: the part size of a streamed upload; device tests make it 1 MiB so a few-MB file has several parts. */
    @Volatile internal var streamPart = STREAM_PART

    class NotSignedIn : IOException("Sign in to Telegram in Settings → YTG Cloud, then tap retry")
    class NeedsPassphrase : IOException("This encrypted upload has no passphrase: delete it and save it to YTG Cloud again")

    /** What the uploaded file is. */
    data class Meta(
        val id: String,
        val name: String,
        val folder: String,
        val titleKey: String,
        val mime: String,
        val source: String,
        val encrypt: Boolean,
        /** r55: this download goes to Saved Messages even when a channel is the default. */
        val savedOnly: Boolean = false,
    )

    @Serializable
    data class Job(
        val id: String,
        val setId: String,
        val chatId: Long,
        val total: Long,
        val partSize: Long,
        val parts: List<CloudPart> = emptyList(),
        val header: String = "",
        /** The Telegram account slot the parts go to. */
        val account: String = "",
    )

    /** A half-done upload belongs to another of the person's accounts; it goes on once that one is the default. */
    class OtherAccount : IOException("This upload belongs to another Telegram account: make it the default in YTG Cloud settings, then tap retry")

    /** A direct link that serves byte ranges, and its size. */
    data class Link(val url: String, val headers: Map<String, String>, val total: Long)

    /** Where the parts' plain bytes come from: [total] bytes cut into [partSize] parts by [maker]. */
    private class Source(val total: Long, val partSize: Long, val maker: PartMaker, val probe: File?, val link: Link? = null)

    /** Uploads the saved [file]; returns the index entry. The file itself is not deleted here. */
    suspend fun uploadFile(context: Context, file: File, meta: Meta, onProgress: (Long, Long) -> Unit): CloudEntry {
        if (file.length() <= 0) throw IOException("The file is empty")
        val max = maxObject(context)
        val single = !meta.encrypt && file.length() <= max
        val maker = PartMaker { _, range, out -> if (single) file else CloudFetch.slice(file, range, out) }
        return pipeline(context, meta, Source(file.length(), max, maker, probe = file), onProgress)
    }

    /**
     * r62 new 11: uploads a file picked on the device ([uri], [total] bytes). Each part's bytes are read from the
     * provider into one cache part that goes as soon as Telegram has it; a file bigger than the account's limit
     * (2 GB, 4 GB with Premium) becomes a TDMP1 set. A phone with little free space sends smaller parts.
     */
    suspend fun uploadUri(context: Context, uri: android.net.Uri, total: Long, meta: Meta, onProgress: (Long, Long) -> Unit): CloudEntry {
        if (total <= 0) throw IOException("The file is empty")
        val free = context.cacheDir.usableSpace.let { if (meta.encrypt) it / 2 else it }
        val part = CloudDeviceFile.partSize(total, free, maxObject(context), STREAM_PART) ?: throw IOException("Not enough free space on this phone to upload")
        val maker = PartMaker { _, range, out -> CloudDeviceFile.slice(context, uri, range, out) }
        return pipeline(context, meta, Source(total, part, maker, probe = null), onProgress)
    }

    /** Streams a direct [link] (known length, byte ranges) into YTG Cloud without saving the whole file. */
    suspend fun uploadUrl(context: Context, http: OkHttpClient, link: Link, meta: Meta, onProgress: (Long, Long) -> Unit): CloudEntry {
        val conns = CloudSettings.state.value.chunks
        val maker = PartMaker { _, range, out -> CloudFetch.fetch(http, link, range, out, conns); out }
        return pipeline(context, meta, Source(link.total, streamPart, maker, probe = null, link = link), onProgress)
    }

    /** Makes the plain bytes of one part as a file ([out] or, for a whole saved file, the file itself). */
    fun interface PartMaker { suspend fun make(index: Int, range: LongRange, out: File): File }

    private suspend fun pipeline(context: Context, meta: Meta, src: Source, onProgress: (Long, Long) -> Unit): CloudEntry {
        val td = CloudTd(client(context))
        CloudSettings.init(context); CloudIndex.init(context)
        // Asked before anything changes, so a missing passphrase never drops a half-done upload.
        val pass = if (meta.encrypt) CloudJobs.passphrase(meta.id) ?: CloudSettings.savedPassphrase() ?: throw NeedsPassphrase() else null
        val resumed = CloudJobs.load(context, meta.id) != null
        var job = openJob(context, td, meta, src)
        // r56: the record exists before the first part goes, so a part cut off mid-send is found again on retry.
        CloudJobs.save(context, job)
        val seal = pass?.let { CloudJobs.seal(job, it) }
        val plan = CloudSplit.plan(src.total.coerceAtLeast(1), job.partSize)
        val tmp = File(context.cacheDir, "ytg_cloud_up/${meta.id}").apply { mkdirs() }
        val look = Look(context, meta, src, fresh = job.parts.isEmpty())
        // r56 GAP-C: a slice of a saved file is quick to make, so only a link (network) is fetched one part ahead;
        // a > 2 GB file no longer needs room for two ~1.9 GB slices next to itself.
        val ahead = src.link != null
        try {
            coroutineScope {
                val first = job.parts.size
                var next = plan.indices.firstOrNull { it >= first }?.let { i -> async(Dispatchers.IO) { look.prepare(i, plan[i], tmp, seal) } }
                for (i in first until plan.size) {
                    val part = next!!.await()
                    // One part ahead: the next is made while this one uploads.
                    next = if (ahead && i + 1 < plan.size) async(Dispatchers.IO) { look.prepare(i + 1, plan[i + 1], tmp, seal) } else null
                    val at = PartAt(i, plan.size, src.total, meta.name, look.thumbFor(i), resumed = resumed && i == first)
                    job = sendPart(td, job, part, at, onProgress)
                    if (part.parentFile == tmp) part.delete()
                    if (!ahead && i + 1 < plan.size) next = async(Dispatchers.IO) { look.prepare(i + 1, plan[i + 1], tmp, seal) }
                    CloudJobs.save(context, job)
                }
            }
        } finally {
            tmp.deleteRecursively()
        }
        return finish(context, meta, job, look)
    }

    /**
     * r55 item 27 (8, 14): what is learned from the plain bytes on the way up: the video's facts and picture (from the
     * saved file, else from part 1, else from the link) and the SHA-256 for duplicates (only when every part went
     * through this run). Parts are made one after another, so [seen] sees them in order.
     */
    private class Look(val context: Context, val meta: Meta, val src: Source, fresh: Boolean) {
        private val digest = if (fresh) java.security.MessageDigest.getInstance("SHA-256") else null
        var facts: CloudThumbs.Facts? = src.probe?.let { CloudThumbs.facts(context, it, meta.id) }

        /** Part [i] ([range] of the file): its plain bytes seen here, then sealed when there is a [seal]. */
        suspend fun prepare(i: Int, range: LongRange, tmp: File, seal: CloudStream.Seal?): File {
            val plain = src.maker.make(i, range, File(tmp, "p$i"))
            seen(i, plain)
            if (seal == null) return plain
            val sealed = File(tmp, "e$i")
            CloudStream.sealPart(plain, sealed, range.first, seal)
            if (plain.parentFile == tmp) plain.delete()
            return sealed
        }

        private fun seen(index: Int, plain: File) {
            if (index == 0 && facts == null && meta.mime.startsWith("video/")) facts = CloudThumbs.facts(context, plain, meta.id).takeIf { it.durationSec > 0 || it.width > 0 }
            digest?.let { hashInto(it, plain) }
        }

        private fun hashInto(d: java.security.MessageDigest, f: File) = f.inputStream().use { inp ->
            val b = ByteArray(1 shl 16)
            var n = inp.read(b)
            while (n >= 0) { d.update(b, 0, n); n = inp.read(b) }
        }

        /** The picture sent with part 1 (unencrypted only: a sealed file shows nothing of itself in Telegram). */
        fun thumbFor(index: Int): CloudTd.Thumb? {
            if (index != 0 || meta.encrypt || facts == null) return null
            return CloudThumbs.telegramThumb(CloudThumbs.file(context, meta.id))
        }

        fun finalFacts(): CloudThumbs.Facts = facts
            ?: src.link?.takeIf { meta.mime.startsWith("video/") }?.let { CloudThumbs.factsUrl(context, it.url, it.headers, meta.id) }
            ?: CloudThumbs.Facts()

        fun sha256(): String = digest?.digest()?.joinToString("") { "%02x".format(it) }.orEmpty()
    }

    /**
     * Part [index] of [count] in a [total]-byte file called [name]. [resumed]: the run before may have been cut off
     * while this part was being sent (see [CloudTd.alreadySent]).
     */
    private class PartAt(val index: Int, val count: Int, val total: Long, val name: String, val thumb: CloudTd.Thumb?, val resumed: Boolean = false)

    private suspend fun sendPart(td: CloudTd, job: Job, part: File, at: PartAt, onProgress: (Long, Long) -> Unit): Job {
        val done = job.parts.sumOf { it.size }
        val tag = CloudSplit.caption(job.setId, at.index, at.count, at.total)
        val sent = (if (at.resumed) alreadySent(td, job.chatId, tag, part.length()) else null)
            ?: CloudTd.withCooldown { td.sendFile(job.chatId, CloudTd.Doc(part.absolutePath, at.name + "\n" + tag, tag, at.thumb)) { up -> onProgress(done + up, at.total) } }
        return job.copy(parts = job.parts + CloudPart(sent.messageId, sent.remoteFileId, part.length()))
    }

    /** The job to go on with: a retry of the same file goes on; a different file under the same id starts clean. */
    private suspend fun openJob(context: Context, td: CloudTd, meta: Meta, src: Source): Job {
        val account = dev.asfakul.yumeiro.online.telegram.td.TgAccountSlots.active(context)
        val old = CloudJobs.load(context, meta.id)
        if (old != null && old.account != account && old.parts.isNotEmpty()) throw OtherAccount()
        return old?.takeIf { it.total == src.total && it.account == account }
            ?: run { discard(context, meta.id, keepPass = true); newJob(td, meta, src, account) }
    }

    private fun finish(context: Context, meta: Meta, job: Job, look: Look): CloudEntry {
        val facts = look.finalFacts()
        val entry = CloudEntry(
            id = meta.id, name = meta.name, folder = meta.folder, chatId = job.chatId, parts = job.parts, size = look.src.total, sha256 = look.sha256(),
            encrypted = meta.encrypt, mime = meta.mime, durationSec = facts.durationSec, width = facts.width, height = facts.height,
            titleKey = meta.titleKey, source = meta.source, addedAt = System.currentTimeMillis(), setId = job.setId, account = job.account,
        )
        CloudIndex.add(entry)
        CloudJobs.file(context, meta.id).delete()
        CloudJobs.dropPassphrase(meta.id)
        return entry
    }

    private suspend fun newJob(td: CloudTd, meta: Meta, src: Source, account: String): Job {
        val dest = if (meta.savedOnly) CloudSettings.SAVED else CloudSettings.destinationFor(CloudSettings.state.value, account)
        val chat = if (dest == CloudSettings.SAVED) td.savedMessages() else dest
        val header = if (meta.encrypt) android.util.Base64.encodeToString(CloudCrypt.newHeader().bytes(), android.util.Base64.NO_WRAP) else ""
        return Job(meta.id, UUID.randomUUID().toString().replace("-", "").take(16), chat, src.total, src.partSize, header = header, account = account)
    }

    internal suspend fun client(context: Context): TdClient {
        val s = TgAccounts.session(context) ?: throw NotSignedIn()
        val ready = withTimeoutOrNull(20_000) { s.state.first { it == TgAuthState.Ready || it == TgAuthState.WaitPhone } }
        if (ready != TgAuthState.Ready) throw NotSignedIn()
        return s.client
    }

    /**
     * A cancelled upload: the parts already in Telegram are deleted (no orphans) and the record and temp parts go.
     */
    suspend fun discard(context: Context, id: String, keepPass: Boolean = false) {
        val job = CloudJobs.load(context, id)
        if (!keepPass) CloudJobs.dropPassphrase(id)
        File(context.cacheDir, "ytg_cloud_up/$id").deleteRecursively()
        CloudJobs.file(context, id).delete()
        if (job == null || job.parts.isEmpty()) return
        // Parts in another account can't be reached from this one's client (they stay; nothing is deleted by mistake).
        if (job.account != dev.asfakul.yumeiro.online.telegram.td.TgAccountSlots.active(context)) return
        runCatching { CloudTd(client(context)).delete(job.chatId, job.parts.map { it.messageId }) }
    }
}

/**
 * r62: the most one Telegram message may hold for the signed-in account: 2 GB, or 4 GB with Telegram Premium
 * (less the TDENC2 margin). A failed check counts as no Premium (the safe limit).
 */
private suspend fun maxObject(context: Context): Long {
    val premium = runCatching { CloudUpload.client(context).call("getMe").str("is_premium") == "true" }.getOrDefault(false)
    return CloudSplit.maxObject(premium)
}

/**
 * r56: before part [tag] is sent again: the copy Telegram already has from an earlier run that was cut off after
 * the send ([size] bytes), else null. Unsent or wrong-size leftovers of that part are deleted first (TDLib sends a
 * pending message again by itself after a restart, which made a second copy of the part).
 */
private suspend fun alreadySent(td: CloudTd, chatId: Long, tag: String, size: Long): CloudTd.Sent? {
    val mine = td.recent(chatId).filter { it.obj("content")?.obj("caption")?.str("text")?.contains(tag) == true }
    val keep = mine.firstOrNull { it.obj("sending_state") == null && CloudTd.document(it)?.long("size") == size }
    val drop = mine.filter { it !== keep }.map { it.long("id") }
    if (drop.isNotEmpty()) runCatching { td.delete(chatId, drop) }
    val d = keep?.let(CloudTd::document) ?: return null
    return CloudTd.Sent(keep.long("id"), d.obj("remote")?.str("id").orEmpty(), d.long("size"))
}
