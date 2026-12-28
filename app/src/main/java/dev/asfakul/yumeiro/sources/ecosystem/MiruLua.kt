/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import org.luaj.vm2.Globals
import org.luaj.vm2.LoadState
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaString
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.compiler.LuaC
import org.luaj.vm2.lib.Bit32Lib
import org.luaj.vm2.lib.CoroutineLib
import org.luaj.vm2.lib.DebugLib
import org.luaj.vm2.lib.PackageLib
import org.luaj.vm2.lib.StringLib
import org.luaj.vm2.lib.TableLib
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import org.luaj.vm2.lib.jse.JseBaseLib
import org.luaj.vm2.lib.jse.JseMathLib
import org.luaj.vm2.lib.jse.JseOsLib

/**
 * #109 item 6 (owner decision 2026-12-23 "do it"): the Lua sandbox MiruTime (NoveLA) plugins run in. LuaJ 3.0.1
 * (MIT, the engine MiruTime itself uses) with only the pure libraries: base (no dofile/loadfile/require), string,
 * table, math, bit32, coroutine and os.time/os.date/os.clock. No io, no luajava (no Java from a plugin), no
 * package. A count hook stops a call that runs past its deadline. The host functions (HTTP, HTML, JSON, crypto…)
 * are written from the public plugin guide (HnDK0/external-sources lua-plugin-guide-en.md); no MiruTime code is used.
 */
object MiruLua {
    /** Instructions between two deadline checks. */
    private const val HOOK_EVERY = 10_000

    /** A fresh sandbox; [deadline] (elapsedRealtime-like millis from [clock]) stops a runaway script. */
    fun sandbox(deadline: Long, clock: () -> Long = System::currentTimeMillis): Globals {
        val g = Globals()
        g.load(JseBaseLib())
        g.load(PackageLib()) // the libraries register in package.loaded; package itself is removed below
        g.load(Bit32Lib())
        g.load(TableLib())
        g.load(StringLib())
        g.load(CoroutineLib())
        g.load(JseMathLib())
        g.load(JseOsLib())
        g.load(DebugLib())
        LoadState.install(g)
        LuaC.install(g)
        val os = g.get("os")
        val safeOs = LuaTable().apply { listOf("time", "date", "clock", "difftime").forEach { set(it, os.get(it)) } }
        g.set("os", safeOs)
        listOf("dofile", "loadfile", "require", "package", "luajava", "io", "collectgarbage").forEach { g.set(it, LuaValue.NIL) }
        val sethook = g.get("debug").get("sethook")
        g.set("debug", LuaValue.NIL)
        val hook = object : ZeroArgFunction() {
            override fun call(): LuaValue {
                if (clock() > deadline) throw LuaError("The source took too long")
                return LuaValue.NIL
            }
        }
        sethook.invoke(LuaValue.varargsOf(arrayOf(hook, LuaValue.valueOf(""), LuaValue.valueOf(HOOK_EVERY))))
        return g
    }

    internal fun LuaTable.fn(name: String, body: (Varargs) -> Varargs) {
        set(name, object : VarArgFunction() { override fun invoke(args: Varargs): Varargs = body(args) })
    }

    /** Raw bytes of a Lua string (binary contract: keys, IVs, ciphertext). */
    fun bytes(v: LuaValue): ByteArray {
        val s = v.checkstring()
        return ByteArray(s.m_length).also { System.arraycopy(s.m_bytes, s.m_offset, it, 0, s.m_length) }
    }

    fun raw(b: ByteArray?): LuaValue = if (b == null) LuaValue.NIL else LuaString.valueUsing(b)

    fun str(s: String?): LuaValue = if (s == null) LuaValue.NIL else LuaValue.valueOf(s)

    fun optString(v: LuaValue): String? = if (v.isnil()) null else v.tojstring()

    // region JSON <-> Lua

    fun fromJson(e: JsonElement?): LuaValue = when (e) {
        null, JsonNull -> LuaValue.NIL
        is JsonPrimitive -> when {
            e.isString -> LuaValue.valueOf(e.content)
            e.booleanOrNull != null -> LuaValue.valueOf(e.booleanOrNull!!)
            e.longOrNull != null -> LuaValue.valueOf(e.longOrNull!!.toDouble())
            else -> e.doubleOrNull?.let { LuaValue.valueOf(it) } ?: LuaValue.valueOf(e.content)
        }
        is JsonArray -> LuaTable().also { t -> e.forEachIndexed { i, x -> t.set(i + 1, fromJson(x)) } }
        is JsonObject -> LuaTable().also { t -> e.forEach { (k, x) -> t.set(k, fromJson(x)) } }
    }

    /** Lua value → JSON; a table with keys 1..n is an array, otherwise an object with sorted keys ([strict] = json_encode). */
    fun toJson(v: LuaValue, strict: Boolean = false, depth: Int = 0): JsonElement {
        if (depth > 64) luaFail("json_encode: too deep (cycle?)")
        return when {
            v.isnil() -> if (strict && depth == 0) luaFail("json_encode: nil") else JsonNull
            v.isboolean() -> JsonPrimitive(v.toboolean())
            v.type() == LuaValue.TNUMBER -> number(v, strict)
            v.isstring() -> JsonPrimitive(v.tojstring())
            v.istable() -> table(v.checktable(), strict, depth)
            else -> if (strict) luaFail("json_encode: unsupported ${v.typename()}") else JsonNull
        }
    }

    private fun number(v: LuaValue, strict: Boolean): JsonElement {
        val d = v.todouble()
        if (d.isNaN() || d.isInfinite()) return if (strict) luaFail("json_encode: not a finite number") else JsonNull
        return if (d == Math.floor(d) && Math.abs(d) < 1e15) JsonPrimitive(d.toLong()) else JsonPrimitive(d)
    }

    private fun table(t: LuaTable, strict: Boolean, depth: Int): JsonElement {
        val keys = ArrayList<LuaValue>()
        var k = LuaValue.NIL
        while (true) {
            val n = t.next(k)
            k = n.arg1()
            if (k.isnil()) break
            keys += k
        }
        val n = keys.size
        val isArray = keys.all { it.type() == LuaValue.TNUMBER && it.todouble() == Math.floor(it.todouble()) } &&
            keys.map { it.toint() }.toSet() == (1..n).toSet()
        if (isArray) return JsonArray((1..n).map { toJson(t.get(it), strict, depth + 1) })
        return JsonObject(keys.map { it.tojstring() }.sorted().associateWith { toJson(t.get(it), strict, depth + 1) })
    }

    // endregion
}

/** A plugin-visible error (Lua `error`), the Lua counterpart of Kotlin's `error()`. */
internal fun luaFail(message: String): Nothing = throw LuaError(message)
