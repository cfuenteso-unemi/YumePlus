/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

/**
 * r61 (crash log `native crash-1797657737584`): Android hands a native crash over as a tombstone in protobuf form
 * (ApplicationExitInfo.getTraceInputStream, AOSP system/core/debuggerd/proto/tombstone.proto). 2.7.1 read those bytes
 * as text, so every number (crashing thread id, signal sender, addresses) turned into replacement characters and the
 * crashing thread could not be told apart from the other 54. This turns the bytes into a readable report: signal,
 * who sent it, abort message, causes, then the crashing thread first and every other thread after it.
 *
 * Pure and bounded (a malformed or cut-off record just ends the text early). Field numbers follow tombstone.proto.
 */
object TombstoneText {
    private const val MAX_FRAMES = 40
    private const val MAX_THREADS = 80
    private const val MAX_TEXT = 120_000

    /** One message's fields: a varint as Long, a length-delimited field as a [Slice]; repeated fields keep their order. */
    private class Slice(val b: ByteArray, val start: Int, val end: Int) {
        fun text() = String(b, start, end - start, Charsets.UTF_8)
        fun fields(): Map<Int, List<Any>> = Wire(b, start, end).readAll()
    }

    private class Frame(val function: String, val offset: Long, val file: String, val relPc: Long)
    private class Thread(val id: Int, val name: String, val frames: List<Frame>)

    /** True when [bytes] start like a tombstone message (field 1 varint or field 2 string) rather than plain text. */
    fun looksLikeTombstone(bytes: ByteArray): Boolean =
        bytes.size > 8 && (bytes[0].toInt() == 0x08 || bytes[0].toInt() == 0x12) && !bytes.take(64).all { it in 0x09..0x7e }

    /** A readable report, or null when [bytes] is not a tombstone this can read. */
    fun decode(bytes: ByteArray): String? = runCatching { render(Slice(bytes, 0, bytes.size).fields()) }.getOrNull()

    /** What a crash report shows for an exit record's trace: a decoded tombstone, or the text as it is (ANR traces). */
    fun traceText(bytes: ByteArray): String =
        ((if (looksLikeTombstone(bytes)) decode(bytes) else null) ?: String(bytes, Charsets.UTF_8)).take(MAX_TEXT)

    private fun Map<Int, List<Any>>.num(f: Int): Long = (this[f]?.lastOrNull() as? Long) ?: 0L
    private fun Map<Int, List<Any>>.str(f: Int): String = (this[f]?.lastOrNull() as? Slice)?.text().orEmpty()
    private fun Map<Int, List<Any>>.all(f: Int): List<Slice> = this[f].orEmpty().filterIsInstance<Slice>()

    private fun render(t: Map<Int, List<Any>>): String? {
        val threads = t.all(16).take(MAX_THREADS).mapNotNull { e -> e.fields().all(2).firstOrNull()?.let { thread(it.fields()) } }
        val signal = t.all(10).firstOrNull()?.let { signal(it.fields()) }
        if (threads.isEmpty() && signal == null) return null
        val tid = t.num(6).toInt()
        val crashing = threads.firstOrNull { it.id == tid }
        return buildString {
            append("Signal: ").append(signal ?: "?").append('\n')
            append("Process ").append(t.num(5)).append(", crashing thread ").append(tid)
            crashing?.let { append(" (").append(it.name).append(')') }
            t.num(20).takeIf { it > 0 }?.let { append(", up ").append(it).append(" s") }
            append('\n')
            t.str(14).takeIf { it.isNotBlank() }?.let { append("Abort message: ").append(it.take(2_000)).append('\n') }
            t.all(15).forEach { c -> append("Cause: ").append(c.fields().str(1).take(500)).append('\n') }
            t.str(2).takeIf { it.isNotBlank() }?.let { append("Build: ").append(it).append('\n') }
            append('\n')
            if (crashing != null) appendThread(this, crashing, "Crashing thread")
            else append("(The crashing thread is not in the record: the signal came while every thread was waiting.)\n\n")
            threads.filter { it !== crashing }.forEach { appendThread(this, it, "Thread") }
        }
    }

    private fun appendThread(sb: StringBuilder, t: Thread, label: String) {
        sb.append("--- ").append(label).append(' ').append(t.id).append(" \"").append(t.name).append("\" ---\n")
        t.frames.forEachIndexed { i, f ->
            sb.append("  #").append(i.toString().padStart(2, '0')).append(" pc ").append(java.lang.Long.toHexString(f.relPc)).append("  ")
            sb.append(f.file.substringAfterLast('/').ifBlank { "?" })
            if (f.function.isNotBlank()) sb.append(" (").append(f.function.take(160)).append('+').append(f.offset).append(')')
            sb.append('\n')
        }
        sb.append('\n')
    }

    /** Signal: number 1, name 2, code 3, code_name 4, has_sender 5, sender_uid 6, sender_pid 7, has_fault 8, fault 9. */
    private fun signal(s: Map<Int, List<Any>>): String = buildString {
        val number = s.num(1).toInt()
        append(s.str(2).ifBlank { "signal $number" }).append(" (").append(number).append("), code ").append(s.num(3).toInt()).append(' ').append(s.str(4))
        if (s.num(5) != 0L) append(", sent by pid ").append(s.num(7).toInt()).append(" uid ").append(s.num(6).toInt())
        else append(", sent from inside the app")
        if (s.num(8) != 0L) append(", fault address 0x").append(java.lang.Long.toHexString(s.num(9)))
    }

    /** Thread: id 1, name 2, current_backtrace 4 (BacktraceFrame: rel_pc 1, function_name 4, function_offset 5, file_name 6). */
    private fun thread(t: Map<Int, List<Any>>): Thread = Thread(
        t.num(1).toInt(),
        t.str(2),
        t.all(4).take(MAX_FRAMES).map { it.fields() }.map { f -> Frame(f.str(4), f.num(5), f.str(6), f.num(1)) },
    )

    /** Protobuf wire format over [b] from [start] to [end]; throws on malformed input (caught in [decode]). */
    private class Wire(private val b: ByteArray, start: Int, private val end: Int) {
        private var p = start

        fun readAll(): Map<Int, List<Any>> {
            val out = HashMap<Int, MutableList<Any>>()
            while (p < end) {
                val key = varint()
                val field = (key ushr 3).toInt()
                require(field > 0)
                val v: Any? = when ((key and 7).toInt()) {
                    0 -> varint()
                    1 -> { skip(8); null }
                    2 -> { val n = varint().toInt(); require(n >= 0 && p + n <= end); Slice(b, p, p + n).also { p += n } }
                    5 -> { skip(4); null }
                    else -> error("wire type")
                }
                if (v != null) out.getOrPut(field) { ArrayList() }.add(v)
            }
            return out
        }

        private fun skip(n: Int) { require(p + n <= end); p += n }

        private fun varint(): Long {
            var shift = 0
            var out = 0L
            while (shift < 64) {
                require(p < end)
                val x = b[p++].toInt() and 0xff
                out = out or ((x and 0x7f).toLong() shl shift)
                if (x < 0x80) return out
                shift += 7
            }
            error("varint too long")
        }
    }
}
