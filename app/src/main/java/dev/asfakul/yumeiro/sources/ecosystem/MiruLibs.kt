/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.content.Context
import kotlinx.serialization.json.JsonObject
import okhttp3.Request
import java.io.File

/** #109 item 6: the shared libraries a MiruTime plugin loads with `require_lib` (≤1 MB each, hash-checked). */
internal object MiruLibs {
    private const val MAX_LIB_BYTES = 1L * 1024 * 1024

    /** A language index added on its own: the libraries live in the root index one folder up. */
    fun rootLibs(context: Context, repoUrl: String, code: String): JsonObject? {
        if (MiruIndexParser.requiredLibs(code).isEmpty() || repoUrl.substringBefore('?').endsWith(".lua")) return null
        val root = MiruText.resolve(repoUrl, "../index.yaml")
        return runCatching { MiniYaml.parse(download(context, root, null, "index"))?.let { MiruIndexParser.libraries(it, root) } }.getOrNull()
    }

    fun fetch(context: Context, code: String, libs: JsonObject?, out: File) {
        val queue = ArrayDeque(MiruIndexParser.requiredLibs(code))
        val done = HashSet<String>()
        while (queue.isNotEmpty() && done.size < MiruIndexParser.MAX_LIBS) {
            val id = queue.removeFirst()
            // A library the index doesn't list is left out: the plugin checks for it and says what is missing.
            val info = (libs?.get(id) as? JsonObject)?.takeIf { done.add(id) }
            val url = info?.let { with(RepoFormats) { it.s("url") } } ?: continue
            val text = download(context, url, with(RepoFormats) { info.s("sha256") }, id)
            out.mkdirs()
            File(out, "$id.lua").writeText(text)
            queue.addAll(MiruIndexParser.requiredLibs(text))
        }
    }

    private fun download(context: Context, url: String, sha: String?, id: String): String {
        require(url.startsWith("https://") || url.startsWith("http://")) { "Library $id is not a web link" }
        val bytes = MiruPlugin.client(context).newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) error("Couldn't download library $id (HTTP ${r.code})")
            val src = r.body.source()
            src.request(MAX_LIB_BYTES + 1)
            require(src.buffer.size <= MAX_LIB_BYTES) { "Library $id is too big" }
            src.buffer.readByteArray()
        }
        if (sha != null) require(EcosystemRegistry.sha256(bytes).equals(sha, true)) { "Library $id doesn't match the hash its repository lists" }
        return String(bytes, Charsets.UTF_8)
    }
}
