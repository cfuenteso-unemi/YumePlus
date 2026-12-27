/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

/**
 * Item 70 B: one typed view of every failure. A throwable from anywhere (network, files, database, an extension,
 * the player, a tracker) gets a [Kind] and a [Severity], so crash reports, the diagnostics log and later the error
 * messages (item 76) and failure metrics (item 75) speak the same words.
 *
 * Pure: names only (class names along the cause chain and well-known message parts), no Android calls, so the
 * rules are unit tested against real exception types (YuErrorTest).
 */
object YuError {
    enum class Kind(val label: String) {
        NETWORK("Network"), PARSE("Parse"), AUTH("Auth"), PLAYER("Player"), EXTENSION("Extension"), STORAGE("Storage"), UNKNOWN("Unknown"),
    }

    enum class Severity(val label: String) { INFO("info"), WARNING("warning"), ERROR("error"), FATAL("fatal") }

    data class Typed(val kind: Kind, val severity: Severity) {
        override fun toString() = "${kind.label} (${severity.label})"
    }

    private const val MAX_DEPTH = 8

    private val NETWORK_CLASSES = setOf(
        "java.net.UnknownHostException", "java.net.SocketTimeoutException", "java.net.ConnectException",
        "java.net.NoRouteToHostException", "java.net.SocketException", "java.net.ProtocolException",
        "java.net.PortUnreachableException", "java.io.InterruptedIOException", "java.io.EOFException",
        "okhttp3.internal.http2.StreamResetException", "okhttp3.internal.http2.ConnectionShutdownException",
    )
    private val PARSE_CLASSES = setOf(
        "org.json.JSONException", "java.lang.NumberFormatException", "kotlinx.serialization.SerializationException",
        "org.xmlpull.v1.XmlPullParserException", "java.util.zip.ZipException", "java.nio.charset.MalformedInputException",
        "java.text.ParseException", "java.time.format.DateTimeParseException",
    )
    private val STORAGE_CLASSES = setOf(
        "java.io.FileNotFoundException", "android.database.sqlite.SQLiteException", "android.database.SQLException",
        "android.database.sqlite.SQLiteFullException", "android.database.sqlite.SQLiteDiskIOException",
        "android.system.ErrnoException", "java.nio.file.NoSuchFileException", "java.nio.file.AccessDeniedException",
    )
    /** errno names Android puts in file I/O messages ("write failed: ENOSPC (No space left on device)"). */
    private val STORAGE_MESSAGES = listOf("ENOSPC", "EROFS", "EACCES", "EDQUOT", "No space left", "Read-only file system", "No such file or directory")
    private val AUTH_MESSAGES = Regex("""\b(HTTP |status[ =:]?)(401|403)\b|\bunauthori[sz]ed\b|\binvalid[ _](token|grant|credentials?)\b""", RegexOption.IGNORE_CASE)

    /** The kind of [error], judged along its cause chain (the first decisive link wins). */
    fun kind(error: Throwable, isExtension: (Throwable) -> Boolean = { false }): Kind {
        if (isExtension(error)) return Kind.EXTENSION
        val chain = generateSequence(error) { t -> t.cause?.takeIf { it !== t } }.take(MAX_DEPTH).toList()
        // A plain IOException that names nothing on disk is almost always the network (OkHttp, sockets).
        val fallback = if (chain.any { "java.io.IOException" in classNames(it) }) Kind.NETWORK else Kind.UNKNOWN
        return chain.firstNotNullOfOrNull { linkKind(it) } ?: fallback
    }

    private fun classNames(t: Throwable): List<String> =
        generateSequence<Class<*>>(t.javaClass) { it.superclass }.map { it.name }.toList()

    /** The kind one link of the chain decides on its own, or null to look at its cause. */
    private fun linkKind(t: Throwable): Kind? {
        val names = classNames(t)
        val msg = t.message.orEmpty()
        val storage = names.any { it in STORAGE_CLASSES } ||
            ("java.io.IOException" in names && STORAGE_MESSAGES.any { msg.contains(it) })
        val parse = names.any { it in PARSE_CLASSES || isJsonError(it) }
        return when {
            "androidx.media3.common.PlaybackException" in names -> Kind.PLAYER
            names.any { it.startsWith("javax.net.ssl.") } -> Kind.NETWORK
            AUTH_MESSAGES.containsMatchIn(msg) -> Kind.AUTH
            storage -> Kind.STORAGE
            names.any { it in NETWORK_CLASSES } -> Kind.NETWORK
            parse -> Kind.PARSE
            else -> null
        }
    }

    private fun isJsonError(name: String) =
        name.endsWith("JsonProcessingException") || name.endsWith("JsonParseException") || name.endsWith("JsonDataException")

    /**
     * How bad it is. [uncaught] = it reached a thread's uncaught handler (the app would die). Running out of memory is
     * always fatal; a cancelled coroutine is normal flow; a network or parse failure that was caught is a warning.
     */
    fun severity(error: Throwable, kind: Kind, uncaught: Boolean): Severity {
        val chain = generateSequence(error) { t -> t.cause?.takeIf { it !== t } }.take(MAX_DEPTH)
        return when {
            chain.any { it is OutOfMemoryError } -> Severity.FATAL
            uncaught -> Severity.FATAL
            error.javaClass.name == "kotlinx.coroutines.JobCancellationException" ||
                generateSequence<Class<*>>(error.javaClass) { it.superclass }.any { it.name == "java.util.concurrent.CancellationException" } -> Severity.INFO
            kind == Kind.NETWORK || kind == Kind.PARSE || kind == Kind.EXTENSION -> Severity.WARNING
            else -> Severity.ERROR
        }
    }

    fun of(error: Throwable, uncaught: Boolean, isExtension: (Throwable) -> Boolean = { false }): Typed {
        val k = kind(error, isExtension)
        return Typed(k, severity(error, k, uncaught))
    }
}
