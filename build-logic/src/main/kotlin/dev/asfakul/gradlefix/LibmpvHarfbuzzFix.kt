package dev.asfakul.gradlefix

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * r70 (TV api24 run 51363597926): libmpv crashed (SIGSEGV in /system/lib/libharfbuzz_ng.so hb_shape) the moment it
 * drew the first subtitle on Android 7.
 *
 * libmpv's FreeType (mpv-android-lib 0.2.2) is built with FT_CONFIG_OPTION_USE_HARFBUZZ_DYNAMIC: its autofitter
 * looks HarfBuzz up at run time, first with `dlsym(RTLD_DEFAULT, "hb_version_atleast")`, then with
 * `dlopen("libharfbuzz.so.0")`. On Android 7 the RTLD_DEFAULT lookup finds the platform's private 2016
 * libharfbuzz_ng (it is in app_process's global group), and FreeType hands it its own FT_Face: a different ABI,
 * so it crashes. On Android 8+ neither lookup finds anything (the platform library is not visible to apps and
 * there is no libharfbuzz.so.0), and the autofitter simply runs without HarfBuzz.
 *
 * The fix renames the one lookup string FreeType uses (`.rodata`, same length) so the RTLD_DEFAULT lookup misses on
 * every Android version, exactly as it already does on 8+. libmpv's own exported `hb_version_atleast` (`.dynstr`) and
 * libass's statically linked HarfBuzz shaping are untouched. Same-length byte change in a GPL binary; documented in
 * the session AUDIT and NOTICE. Applied to the merged native libraries, so no binary is stored in git.
 */
object LibmpvHarfbuzzFix {
  const val LIB = "libmpv.so"
  private val FROM = "hb_version_atleast".toByteArray()
  private val TO = "yu_hb_disabled_r70".toByteArray()

  enum class Result { PATCHED, ALREADY }

  /** Pure: [elf] with the FreeType lookup string renamed. Throws when the library does not look as expected. */
  fun patch(elf: ByteArray): Pair<ByteArray, Result> {
    check(FROM.size == TO.size)
    val rodata = section(elf, ".rodata") ?: error("$LIB: no .rodata section")
    val from = occurrences(elf, FROM, rodata)
    val to = occurrences(elf, TO, rodata)
    if (from.isEmpty() && to.size == 1) return elf to Result.ALREADY
    // Exactly one: anything else means the library changed upstream, so stop and review instead of guessing.
    check(from.size == 1 && to.isEmpty()) { "$LIB: expected one FreeType HarfBuzz lookup string, found ${from.size} (patched ${to.size})" }
    val out = elf.copyOf()
    TO.copyInto(out, from.single())
    return out to Result.PATCHED
  }

  /** Patches every libmpv.so under [dir] in place; returns how many were changed or already done. */
  fun patchTree(dir: File): Int {
    var n = 0
    dir.walkTopDown().filter { it.isFile && it.name == LIB }.forEach { f ->
      val (bytes, r) = patch(f.readBytes())
      if (r == Result.PATCHED) f.writeBytes(bytes)
      n++
    }
    return n
  }

  /** Offsets of NUL-delimited [needle] inside [range]. */
  private fun occurrences(data: ByteArray, needle: ByteArray, range: IntRange): List<Int> {
    val hits = mutableListOf<Int>()
    var i = range.first
    while (i + needle.size < range.last) {
      if (delimited(data, i, needle.size) && matches(data, needle, i)) hits += i
      i++
    }
    return hits
  }

  private fun delimited(data: ByteArray, at: Int, len: Int): Boolean =
    (at == 0 || data[at - 1] == 0.toByte()) && data[at + len] == 0.toByte()

  private fun matches(data: ByteArray, needle: ByteArray, at: Int): Boolean {
    for (k in needle.indices) if (data[at + k] != needle[k]) return false
    return true
  }

  private fun cString(data: ByteArray, from: Int): String {
    var p = from
    while (data[p] != 0.toByte()) p++
    return String(data, from, p - from, Charsets.US_ASCII)
  }

  /** File range of the section called [name] (little-endian ELF32 / ELF64, as every Android ABI is). */
  private fun section(elf: ByteArray, name: String): IntRange? {
    check(elf.size > 64 && elf[0] == 0x7f.toByte() && elf[1] == 'E'.code.toByte()) { "$LIB: not an ELF file" }
    val b = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN)
    val is64 = elf[4] == 2.toByte()
    val shoff = if (is64) b.getLong(0x28).toInt() else b.getInt(0x20)
    val shentsize = b.getShort(if (is64) 0x3A else 0x2E).toInt() and 0xffff
    val shnum = b.getShort(if (is64) 0x3C else 0x30).toInt() and 0xffff
    val shstrndx = b.getShort(if (is64) 0x3E else 0x32).toInt() and 0xffff
    fun off(i: Int) = shoff + i * shentsize
    fun offset(i: Int) = if (is64) b.getLong(off(i) + 0x18).toInt() else b.getInt(off(i) + 0x10)
    fun size(i: Int) = if (is64) b.getLong(off(i) + 0x20).toInt() else b.getInt(off(i) + 0x14)
    val names = offset(shstrndx)
    for (i in 0 until shnum) {
      if (cString(elf, names + b.getInt(off(i))) == name) return offset(i) until offset(i) + size(i)
    }
    return null
  }
}
