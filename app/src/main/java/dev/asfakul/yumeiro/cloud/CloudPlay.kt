/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import android.content.Context
import dev.asfakul.yumeiro.online.telegram.td.TdClient
import dev.asfakul.yumeiro.online.telegram.td.TdFileSource
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.online.telegram.td.int
import dev.asfakul.yumeiro.online.telegram.td.long
import dev.asfakul.yumeiro.stream.local.ByteSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * r53 item 27 (8, 10): plays a YTG Cloud file without downloading it (its parts read through TDLib on demand,
 * decrypted chunk by chunk when sealed), saves it back to the phone, and renames, copies or deletes it. Streams
 * keep one file published at a time, like the Telegram tab.
 */
object CloudPlay {
    class WrongPassphrase : IOException("Wrong passphrase")
    /** The file sits in another of the person's Telegram accounts: make that one the default first. */
    class OtherAccount : IOException("Saved with another Telegram account")

    private class Live(val url: String, val parts: List<TdFileSource>)
    private var live: Live? = null

    suspend fun client(context: Context): TdClient = CloudUpload.client(context)

    private fun checkAccount(context: Context, e: CloudEntry) {
        val slots = dev.asfakul.yumeiro.online.telegram.td.TgAccountSlots
        if (e.account != slots.active(context) && e.account in slots.ids(context)) throw OtherAccount()
    }

    /** A local URL that plays [e] ([passphrase] for sealed files; null uses the one kept on the phone). */
    suspend fun streamUrl(context: Context, e: CloudEntry, passphrase: CharArray?, window: Long = TdFileSource.PLAY_WINDOW): String = withContext(Dispatchers.IO) {
        checkAccount(context, e)
        val client = client(context)
        val td = CloudTd(client)
        val parts = e.parts.map { p ->
            val f = td.fileOf(e.chatId, p.messageId) ?: throw IOException("A part of this file is gone from Telegram")
            client.remember(f)
            TdFileSource(client, f.int("id"), f.long("size"), e.mime, refresh = { td.fileOf(e.chatId, p.messageId) }, window = window)
        }
        val url = publish(e, parts, passphrase)
        if (window > 0) synchronized(this@CloudPlay) {
            live?.let { old -> TgAccounts.server.unpublish(old.url); old.parts.forEach { it.close() } }
            live = Live(url, parts)
        }
        url
    }

    /** [parts] (in order) as one local link: joined, and decrypted when [e] is sealed. */
    internal fun publish(e: CloudEntry, parts: List<ByteSource>, passphrase: CharArray?): String {
        val joined: ByteSource = if (parts.size == 1) parts[0] else CloudStream.Parts(parts, e.mime)
        val src = if (e.encrypted) decrypting(joined, e, passphrase ?: CloudSettings.savedPassphrase() ?: throw WrongPassphrase()) else joined
        return TgAccounts.server.publish(src) + "/" + java.net.URLEncoder.encode(e.name, "UTF-8").replace("+", "%20")
    }

    private fun decrypting(src: ByteSource, e: CloudEntry, pass: CharArray): ByteSource {
        val head = ByteArray(CloudCrypt.HEADER)
        var got = 0
        while (got < head.size) {
            val n = src.read(got.toLong(), head, got, head.size - got)
            if (n <= 0) break
            got += n
        }
        val h = CloudCrypt.readHeader(head) ?: throw IOException("Not a TDENC2 file")
        val dec = CloudStream.Decrypt(src, CloudCrypt.key(pass, h), h, e.mime)
        // The first chunk proves the passphrase (Poly1305 refuses a wrong key).
        // r54: only a refused tag is a wrong passphrase; a read that failed (offline, part gone) says so instead.
        runCatching { dec.read(0, ByteArray(1), 0, 1) }.onFailure { throw if (it is CloudStream.BadChunk || it is java.security.GeneralSecurityException) WrongPassphrase() else it }
        return dec
    }

    suspend fun rename(context: Context, e: CloudEntry, name: String) {
        val clean = CloudNaming.sanitize(CloudNaming.withoutExt(name, e.name.substringAfterLast('.', "")), e.name.substringAfterLast('.', ""))
        CloudIndex.rename(e.id, clean)
        // The captions follow, so the name is right in Telegram too (best effort; the index is what Yumeiro reads).
        runCatching {
            val td = CloudTd(client(context))
            e.parts.forEachIndexed { i, p -> runCatching { td.renameCaption(e.chatId, p.messageId, CloudSplit.partName(clean, i, e.parts.size)) } }
        }
    }

    /** Copies [e]'s parts (new messages) into [folder]; the copy is a new entry. */
    suspend fun copy(context: Context, e: CloudEntry, folder: String): CloudEntry {
        checkAccount(context, e)
        val td = CloudTd(client(context))
        val parts = e.parts.mapIndexed { i, p ->
            val id = CloudTd.withCooldown { td.copy(e.chatId, p.messageId, e.chatId, "TDMP1 ${setOf(e)} ${i + 1}/${e.parts.size} ") }
            p.copy(messageId = id)
        }
        val copy = e.copy(id = e.id + "-c" + System.currentTimeMillis().toString(36), folder = folder, parts = parts, addedAt = System.currentTimeMillis())
        CloudIndex.add(copy)
        return copy
    }

    /** Deletes [e] from Telegram, then from the index. */
    suspend fun delete(context: Context, e: CloudEntry) {
        checkAccount(context, e)
        CloudTd(client(context)).delete(e.chatId, e.parts.map { it.messageId })
        CloudIndex.remove(e.id)
        CloudThumbs.file(context, e.id).delete()
    }

    /** The TDMP1 set id written in [e]'s captions. */
    private fun setOf(e: CloudEntry): String = e.setId.ifBlank { e.id.filter { it.isLetterOrDigit() }.takeLast(16).padStart(6, '0') }
}
