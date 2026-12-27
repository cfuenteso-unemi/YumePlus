/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import dev.asfakul.yumeiro.sources.ecosystem.MiruLua.fn
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

private val BLANKS = Regex("\n{3,}")

/** #109 item 6: MiruTime's HTML functions (behaviour from the public plugin guide). */
object MiruHtml {
    private fun parse(html: String, base: String) = Jsoup.parse(html, base)

    /** The element table of the guide: text, html, href, src, title, class, id + attr/select/get_text/get_html/remove. */
    fun element(e: Element, base: String): LuaTable {
        val t = LuaTable()
        t.set("text", e.text())
        t.set("html", e.html())
        t.set("outer_html", e.outerHtml())
        t.set("href", e.absUrl("href").ifEmpty { e.attr("href") })
        t.set("src", e.absUrl("src").ifEmpty { e.attr("src") })
        t.set("title", e.attr("title"))
        t.set("class", e.className())
        t.set("id", e.id())
        t.set("tag", e.tagName())
        t.fn("attr") { a -> LuaValue.valueOf(a.checkjstring(2).let { n -> if (n.startsWith("abs:")) e.absUrl(n.removePrefix("abs:")) else e.attr(n) }) }
        t.fn("select") { a -> list(e.select(a.checkjstring(2)), base) }
        t.fn("get_text") { LuaValue.valueOf(e.text()) }
        t.fn("get_html") { LuaValue.valueOf(e.html()) }
        t.fn("remove") { e.remove(); LuaValue.NIL }
        return t
    }

    private fun list(es: List<Element>, base: String) = LuaTable().also { out -> es.forEachIndexed { i, e -> out.set(i + 1, element(e, base)) } }

    private fun select(html: String, sel: String, base: String): List<Element> =
        runCatching { parse(html, base).select(sel) }.getOrElse { throw LuaError("Bad selector '$sel': ${it.message}") }

    fun install(t: LuaTable, base: String) {
        t.fn("html_parse") { a ->
            val d = parse(a.checkjstring(1), base)
            LuaTable().also { it.set("text", d.text()); it.set("html", d.html()); it.set("title", d.title()); it.set("body", d.body().html()) }
        }
        t.fn("html_select") { a -> list(select(a.optjstring(1, ""), a.checkjstring(2), base), base) }
        t.fn("html_select_first") { a -> select(a.optjstring(1, ""), a.checkjstring(2), base).firstOrNull()?.let { element(it, base) } ?: LuaValue.NIL }
        t.fn("html_attr") { a ->
            val e = select(a.optjstring(1, ""), a.checkjstring(2), base).firstOrNull()
            val n = a.checkjstring(3)
            LuaValue.valueOf(e?.let { if (n.startsWith("abs:")) it.absUrl(n.removePrefix("abs:")) else it.attr(n) }.orEmpty())
        }
        t.fn("html_text") { a -> LuaValue.valueOf(text(parse(a.optjstring(1, ""), base).body())) }
        t.fn("html_remove") { a ->
            val d = parse(a.optjstring(1, ""), base)
            for (i in 2..a.narg()) runCatching { d.select(a.checkjstring(i)).remove() }
            LuaValue.valueOf(d.body().html())
        }
        t.fn("detect_pagination") { a ->
            val d = parse(a.optjstring(1, ""), base)
            val next = d.selectFirst("a[rel=next], link[rel=next], .pagination .next a, a.next, li.next a")
            LuaTable().also { it.set("hasNext", LuaValue.valueOf(next != null)); it.set("next_url", next?.absUrl("href").orEmpty()) }
        }
    }

    private val blocks = setOf("p", "div", "br", "h1", "h2", "h3", "h4", "h5", "h6", "li", "tr", "blockquote", "section", "article", "hr")

    /** Text with paragraphs kept: a line break after each block element and `<br>`, at most one blank line. */
    fun text(root: Element): String {
        val sb = StringBuilder()
        fun walk(n: Node) {
            when (n) {
                is TextNode -> sb.append(n.text())
                is Element -> {
                    val block = n.tagName().lowercase() in blocks
                    if (block && sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                    n.childNodes().forEach(::walk)
                    if (block && sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                }
            }
        }
        root.childNodes().forEach(::walk)
        return sb.toString().lines().joinToString("\n") { it.trim() }.replace(BLANKS, "\n\n").trim()
    }
}
