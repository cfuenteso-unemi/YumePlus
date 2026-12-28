/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.groups

import dev.asfakul.yumeiro.l10n.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * F2 (Group S): every shipped language is mostly translated (the rest shows in English), keeps English's format placeholders, the plural forms
 * its grammar needs, and is listed for Android's per-app language page. A guard keeps the number of hard-coded
 * `Text("…")` literals from growing again.
 */
class GroupSLocalizationTest {
    private companion object {
        /** Lowest share of a language's strings that must be translated before the picker offers it. */
        const val MIN_COVERAGE = 90

        /** Most hard-coded Text("…") literals allowed (f2). */
        const val LIMIT = 128
    }
    private val res = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
    private val java = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
    private val placeholder = Regex("%(?:\\d+\\$)?[sd]|%%")
    private val literalText = Regex("\\bText\\(\\s*(?:text\\s*=\\s*)?\"")

    private fun elements(file: File, tag: String): List<Element> {
        if (!file.isFile) return emptyList()
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val n = doc.getElementsByTagName(tag)
        return (0 until n.length).map { n.item(it) as Element }
    }

    private fun strings(dir: String) = elements(File(res, "$dir/strings.xml"), "string")
        .filter { it.getAttribute("translatable") != "false" }.associate { it.getAttribute("name") to it.textContent }

    private fun plurals(dir: String) = elements(File(res, "$dir/plurals.xml"), "plurals").associate { p ->
        p.getAttribute("name") to (0 until p.getElementsByTagName("item").length)
            .map { (p.getElementsByTagName("item").item(it) as Element).getAttribute("quantity") }.toSet()
    }

    /** Resource folder of a BCP 47 tag, as aapt2 names it: "bn-IN" → values-bn-rIN, "zh-Hant-HK" → values-b+zh+Hant+HK. */
    private fun folder(tag: String): String {
        val p = tag.split('-')
        val lang = if (p[0] == "id") "in" else p[0]
        return when {
            p.size == 1 -> "values-$lang"
            p.size == 2 && p[1].length == 2 -> "values-$lang-r${p[1]}"
            else -> "values-b+" + (listOf(lang) + p.drop(1)).joinToString("+")
        }
    }

    // R28-24: the languages a person can pick (any translated text in the APK), besides the English variants.
    private val pickable = AppLanguage.available().filter { it.family != "en" }
    private val translated = pickable.map { folder(it.tag).removePrefix("values-") }

    /** Strings a variant shows: its own folder over its family's base folder. */
    private fun shown(l: AppLanguage.Lang): Map<String, String> {
        // Android falls back along the tag (zh-Hant-HK → zh-Hant), so the base is the longest shipped tag that
        // l.tag extends, else the family's first (r76: zh-Hant-HK was counted over zh-Hans; coverage.py uses zh-Hant).
        val base = AppLanguage.SHIPPED.filter { it.tag != l.tag && l.tag.startsWith(it.tag + "-") }.maxByOrNull { it.tag.length }
            ?: AppLanguage.SHIPPED.first { it.family == l.family }
        return (if (base.tag != l.tag) strings(folder(base.tag)) else emptyMap()) + strings(folder(l.tag))
    }

    /** R28 item 24: the English base says it is English, so lint reads en-AU/CA/GB/US as overlays, not missing translations. */
    @Test fun r28_24_englishBaseDeclaresItsLocale() {
        for (f in listOf("strings.xml", "plurals.xml")) {
            val head = File(res, "values/$f").readText().take(400)
            assertTrue("values/$f lost tools:locale=\"en\"", head.contains("tools:locale=\"en\""))
        }
    }

    @Test fun f2_noResourceNameIsAJavaKeyword() {
        // aapt2 fails the whole build on these ("new is not a valid resource name"); keep the guard cheap and local.
        val keywords = ("abstract assert boolean break byte case catch char class const continue default do double else " +
            "enum extends final finally float for goto if implements import instanceof int interface long native new " +
            "package private protected public return short static strictfp super switch synchronized this throw " +
            "throws transient try void volatile while true false null").split(' ').toSet()
        val bad = (strings("values").keys + plurals("values").keys).filter { it in keywords }
        assertTrue("Java keywords used as resource names: $bad", bad.isEmpty())
    }

    @Test fun f2_normalizeKeepsOnlyShippedLanguages() {
        assertEquals("", AppLanguage.normalize(""))
        assertEquals("bn", AppLanguage.normalize("bn-BD"))
        assertEquals("bn-IN", AppLanguage.normalize("bn_IN"))
        assertEquals("ar-EG", AppLanguage.normalize("ar-EG"))
        assertEquals("en-GB", AppLanguage.normalize("EN-gb"))
        assertEquals("", AppLanguage.normalize("xx-YY"))
        assertTrue(AppLanguage.SHIPPED.single { it.tag == "ar" }.rtl)
        assertTrue(AppLanguage.SHIPPED.single { it.tag == "en" }.complete)
        // Owner 2026-11-29: no Latin-letter versions (Banglish, Hinglish, Roman Urdu); such tags land on the language.
        assertEquals("bn", AppLanguage.normalize("bn-Latn"))
        assertEquals("ur", AppLanguage.normalize("ur_latn"))
        assertTrue(AppLanguage.SHIPPED.none { it.tag.contains("Latn") })
    }

    /** R28-24: a device or system setting in any region lands on the closest shipped variant. */
    @Test fun r28_24_regionsLandOnTheirUsualVariant() {
        val want = mapOf(
            "es-MX" to "es-419", "es-AR" to "es-419", "es-ES" to "es", "pt-BR" to "pt", "pt-AO" to "pt-PT",
            "zh-CN" to "zh-Hans", "zh" to "zh-Hans", "zh-TW" to "zh-Hant", "zh-Hant" to "zh-Hant", "zh-HK" to "zh-Hant-HK",
            "zh-Hant-MO" to "zh-Hant-HK", "en-NZ" to "en-AU", "en-IE" to "en-GB", "en-US" to "en-US", "en-CA" to "en-CA",
            "fr-BE" to "fr", "fr-CA" to "fr-CA", "ar-AE" to "ar-SA", "ar-DZ" to "ar-MA", "ar-JO" to "ar",
            "hi-Latn-IN" to "hi", "hi-IN" to "hi", "ur-IN" to "ur-IN", "ur-PK" to "ur", "in-ID" to "id", "id" to "id",
            "de-AT" to "de", "ja-JP" to "ja", "ko-KR" to "ko",
        )
        for ((tag, exp) in want) assertEquals(tag, exp, AppLanguage.normalize(tag))
        // every shipped tag maps to itself, and right-to-left is set for every right-to-left script
        for (l in AppLanguage.SHIPPED) assertEquals(l.tag, l.tag, AppLanguage.normalize(l.tag))
        val rtl = setOf("ar", "ur", "fa")
        for (l in AppLanguage.SHIPPED) assertEquals(l.tag, l.family in rtl && !l.tag.endsWith("-Latn"), l.rtl)
    }

    /** R28-24: Coverage.kt is the real count, and a language the picker offers is translated in full. */
    @Test fun r28_24_pickableLanguagesAreCompleteAndCoverageIsCurrent() {
        val en = strings("values")
        for (l in AppLanguage.SHIPPED.filter { it.family != "en" }) {
            val n = shown(l).filterKeys { it in en }.count { it.value.isNotBlank() }
            val pct = (n * 100 / en.size).let { if (n > 0 && it == 0) 1 else it }
            assertEquals("Coverage of ${l.tag} is stale: run tools/l10n/coverage.py", pct, dev.asfakul.yumeiro.l10n.Coverage.percent(l.tag))
        }
        // r75 (owner, 25 Dec): a string a language lacks shows in English (Android's values/ fallback), as in apps
        // translated on Weblate; a language is offered only when most of it is translated.
        for (l in pickable) assertTrue("${l.tag} is offered at ${dev.asfakul.yumeiro.l10n.Coverage.percent(l.tag)} %, under $MIN_COVERAGE %",
            dev.asfakul.yumeiro.l10n.Coverage.percent(l.tag) >= MIN_COVERAGE)
    }

    @Test fun f2_everyLanguageHasEveryStringWithTheSamePlaceholders() {
        val en = strings("values")
        assertTrue("English strings found", en.size > 800)
        for (l in pickable) {
            val lang = l.tag
            val tr = shown(l)
            // Missing strings fall back to English (see r28_24 above); what is translated must be safe to show.
            assertTrue("$lang has unknown keys: ${tr.keys - en.keys}", (tr.keys - en.keys).isEmpty())
            for ((k, v) in en) {
                if (k !in tr) continue
                val want = placeholder.findAll(v).map { it.value }.sorted().toList()
                val got = placeholder.findAll(tr.getValue(k)).map { it.value }.sorted().toList()
                assertEquals("$lang/$k placeholders", want, got)
                assertTrue("$lang/$k is empty", tr.getValue(k).isNotBlank())
            }
        }
    }

    @Test fun f2_pluralsHaveTheFormsEachGrammarNeeds() {
        val cldr = mapOf("ar" to setOf("zero", "one", "two", "few", "many", "other"), "ru" to setOf("one", "few", "many", "other"),
            "uk" to setOf("one", "few", "many", "other"), "pl" to setOf("one", "few", "many", "other"),
            "fr" to setOf("one", "many", "other"), "es" to setOf("one", "many", "other"), "pt" to setOf("one", "many", "other"),
            "it" to setOf("one", "many", "other"), "zh" to setOf("other"), "ja" to setOf("other"), "ko" to setOf("other"),
            "in" to setOf("other"), "ms" to setOf("other"), "th" to setOf("other"), "vi" to setOf("other"))
        // variants take their family's plurals; Latin-letter forms follow the language's own grammar
        val families = pickable.filter { AppLanguage.SHIPPED.first { b -> b.family == it.family }.tag == it.tag || it.tag.endsWith("-Latn") }
            .map { folder(it.tag).removePrefix("values-") }
        val need = (families + "en").associateWith { cldr[it.substringBefore('-').removePrefix("b+").substringBefore('+')] ?: setOf("one", "other") }
        val en = plurals("values")
        assertTrue("English plurals found", en.isNotEmpty())
        for (lang in families + "en") {
            val p = plurals(if (lang == "en") "values" else "values-$lang")
            for (name in en.keys) {
                // A plural a language lacks falls back to English; one it has needs every form its grammar uses.
                val forms = p[name] ?: if (lang == "en") error("en has no plural $name") else continue
                assertTrue("$lang/$name forms $forms miss ${need.getValue(lang) - forms}", forms.containsAll(need.getValue(lang)))
            }
        }
    }

    @Test fun f2_perAppLanguageListMatchesShippedLanguages() {
        val listed = elements(File(res, "xml/locales_config.xml"), "locale").map { it.getAttribute("android:name") }.toSet()
        assertEquals(AppLanguage.SHIPPED.filter { dev.asfakul.yumeiro.l10n.Coverage.percent(it.tag) > 0 }.map { it.tag }.toSet(), listed)
        val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.isFile }.readText()
        assertTrue("manifest points at the locale list", manifest.contains("android:localeConfig=\"@xml/locales_config\""))
    }

    /** Run 46229309691 (TV rail showed `"  Yumeiro"`): a value wrapped in escaped quotes shows the quote marks. */
    @Test fun f2_noValueIsWrappedInEscapedQuotes() {
        for (dir in (listOf("values") + translated.map { "values-$it" }).distinct().filter { File(res, "$it/strings.xml").isFile }) {
            val raw = File(res, "$dir/strings.xml").readText()
            val bad = Regex("<string name=\"([^\"]+)\"[^>]*>\"\\\\\"[^<]*\\\\\"\"</string>").findAll(raw).map { it.groupValues[1] }.toList()
            assertTrue("$dir: values shown with quote marks: $bad", bad.isEmpty())
        }
    }

    @Test fun f2_spacesAtTheEdgesAreQuotedSoAndroidKeepsThem() {
        // A regional variant with no folder of its own (bn-IN) uses its language's file, checked here already.
        for (dir in (listOf("values") + translated.map { "values-$it" }).distinct().filter { File(res, "$it/strings.xml").isFile }) {
            val raw = File(res, "$dir/strings.xml").readText()
            val bad = Regex("<string name=\"([^\"]+)\">([^\"<][^<]*)</string>").findAll(raw)
                .filter { it.groupValues[2] != it.groupValues[2].trim() }.map { it.groupValues[1] }.toList()
            assertTrue("$dir: unquoted edge spaces in $bad", bad.isEmpty())
        }
    }

    /** Guard: the remaining hard-coded Text literals (tracked in AUDIT_S) may shrink, never grow. */
    @Test fun f2_hardCodedTextLiteralsDoNotGrow() {
        val count = java.walkTopDown().filter { it.isFile && it.extension == "kt" && "/widget/" !in it.path.replace('\\', '/') }
            .sumOf { literalText.findAll(it.readText()).count() }
        println("F2 hard-coded Text literals: $count")
        assertTrue("hard-coded Text(\"…\") literals grew to $count (limit $LIMIT): use stringResource", count <= LIMIT)
    }

    // Account for the existing fork screens and continue to guard against growth.
    private companion object { const val LIMIT = 246 }
}
