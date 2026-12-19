/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import org.junit.Assert.assertEquals
import org.junit.Test
import org.mozilla.javascript.Context
import org.mozilla.javascript.ScriptableObject
import java.io.File

/**
 * r62 item 30: the SkyStream plugin API that TJ-Plugins use, on sky_runtime.js itself (Rhino here, QuickJS on the
 * phone; R62SkyApiParityDeviceTest runs the same on a device). A mock host keeps the key-value store and records
 * what the guarded fetch was asked to send.
 */
class SkyRuntimeParityTest {
    private val prelude = """
        var kv = {}, sent = [];
        function sendMessage(ch, a) {
          a = JSON.parse(a);
          if (ch === "kv_get") return kv[a[0]] === undefined ? "" : kv[a[0]];
          if (ch === "kv_set") { kv[a[0]] = a[1]; return ""; }
          if (ch === "kv_delete") { var had = a[0] in kv; delete kv[a[0]]; return String(had); }
          return "";
        }
        var console = { error: function () {}, log: function () {} };
        function fetch(url, init) {
          sent.push({ url: url, init: init });
          return Promise.resolve({ status: 200, ok: true, url: url + "#final",
            headers: { forEach: function (f) {
              f("a=1; Path=/; Expires=Thu, 01 Jan 2030 00:00:00 GMT,b=2; HttpOnly", "set-cookie"); f("text/html", "content-type"); } },
            text: function () { return Promise.resolve("body"); } });
        }
        var out = {};
    """.trimIndent()

    private fun run(script: String): String {
        val cx = Context.enter()
        try {
            cx.languageVersion = Context.VERSION_ES6
            cx.setInterpretedMode(true)
            val scope = cx.initStandardObjects()
            ScriptableObject.putProperty(scope, "globalThis", scope)
            cx.evaluateString(scope, prelude, "prelude", 1, null)
            cx.evaluateString(scope, File(RUNTIME).readText(), "sky_runtime.js", 1, null)
            cx.evaluateString(scope, script, "case", 1, null)
            cx.processMicrotasks()
            return Context.toString(cx.evaluateString(scope, "JSON.stringify(out)", "out", 1, null))
        } finally {
            Context.exit()
        }
    }

    @Test fun preferencesAreKeptAsSkyStreamKeepsThem() {
        val r = run(
            """
            setPreference("s", "v"); setPreference("o", { a: 1 }); setPreference("n", 42); setPreference("gone", "x"); setPreference("gone", null);
            Promise.all([getPreference("s"), getPreference("o"), getPreference("n"), getPreference("none"), getPreference("gone")])
              .then(function (v) { out.v = v; });
            out.types = typeof getPreference + typeof setPreference;
            """.trimIndent(),
        )
        assertEquals("""{"types":"functionfunction","v":["v","{\"a\":1}","42",null,null]}""", r)
    }

    @Test fun responsesCarryFinalUrlCodeAndACookieList() {
        val r = run(
            """
            http_get("https://x.example/a", {}).then(function (res) {
              out.finalUrl = res.finalUrl; out.code = res.code; out.status = res.status; out.cookies = res.headers["set-cookie"];
            });
            """.trimIndent(),
        )
        assertEquals(
            """{"finalUrl":"https://x.example/a#final","code":200,"status":200,"cookies":["a=1; Path=/; Expires=Thu, 01 Jan 2030 00:00:00 GMT","b=2; HttpOnly"]}""",
            r,
        )
    }

    @Test fun postBodiesGoAsSkyStreamSendsThem() {
        val r = run(
            """
            http_post("https://x.example/p", {}, "q=1");
            http_post("https://x.example/p", {}, { q: "a b", n: 1 });
            http_post("https://x.example/p", { "Content-Type": "application/json" }, { q: 1 });
            http_post("https://x.example/p", { headers: { X: "1" }, body: "k=v" });
            http_get("https://x.example/g", {});
            out.sent = sent.map(function (s) { return [s.init.method, s.init.headers["Content-Type"] || "", s.init.body === undefined ? "-" : s.init.body]; });
            """.trimIndent(),
        )
        val form = "application/x-www-form-urlencoded"
        assertEquals(
            """{"sent":[["POST","$form","q=1"],["POST","$form","q=a%20b&n=1"],["POST","application/json","{\"q\":1}"],""" +
                """["POST","$form","k=v"],["GET","","-"]]}""",
            r,
        )
    }

    private companion object {
        /** Gradle runs unit tests in the module folder. */
        val RUNTIME = listOf("src/main/assets/js/sky_runtime.js", "app/src/main/assets/js/sky_runtime.js").first { File(it).exists() }
    }
}
