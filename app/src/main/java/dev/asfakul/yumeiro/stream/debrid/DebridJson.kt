/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream.debrid

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.RequestBody

// 22-Dec item 4: small, lenient readers for the four Debrid services' JSON (numbers sometimes come as strings).

internal fun JsonObject.s(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
internal fun JsonObject.l(k: String): Long = (this[k] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toDoubleOrNull()?.toLong() } ?: 0L
internal fun JsonObject.b(k: String): Boolean = (this[k] as? JsonPrimitive)?.contentOrNull.let { it == "true" || it == "1" }
internal fun JsonObject.o(k: String): JsonObject = (this[k] as? JsonObject) ?: JsonObject(emptyMap())
internal fun JsonObject.a(k: String): List<JsonElement> = (this[k] as? JsonArray).orEmpty()

/** The service's own error words, wherever its envelope puts them. */
internal fun errorText(o: JsonObject): String =
    (o["error"] as? JsonObject)?.s("message")?.ifBlank { null } ?: o.s("error").ifBlank { null } ?: o.s("message").ifBlank { null } ?: o.s("detail")

internal fun percent(done: Long, size: Long): Int = if (size <= 0) 0 else (done * 100 / size).toInt().coerceIn(0, 100)

internal fun isoSeconds(s: String): Long = runCatching { java.time.OffsetDateTime.parse(s).toEpochSecond() }
    .recoverCatching { java.time.Instant.parse(s).epochSecond }.getOrDefault(0L)

internal fun enc(v: String): String = java.net.URLEncoder.encode(v, "UTF-8")
internal fun form(vararg kv: Pair<String, String>): RequestBody = FormBody.Builder().apply { kv.forEach { (k, v) -> add(k, v) } }.build()
