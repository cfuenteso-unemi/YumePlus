/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.sources.js.JsBridge
import dev.asfakul.yumeiro.sources.js.JsPreferences
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.javascript.Context
import org.mozilla.javascript.ScriptableObject
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * r75 bundle parity (owner MEGA RULE 3): the WebCrypto `crypto` global every other host gives script plugins
 * (Nuvio's QuickJS polyfill, the browser-based Vega / Sora / SkyStream hosts). 42 real Nuvio providers call
 * crypto.subtle unguarded and failed only in Yumeiro. This runs the real provider_runtime.js (Rhino here; QuickJS
 * in R75BundleParityDeviceTest) against the real ScriptHost channels, with standard vectors.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R75WebCryptoTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    /** The JS host binding, as ScriptRuntime gives it to QuickJS. */
    internal class Binding(private val host: ScriptHost) { fun send(ch: String, args: String): String = host.handle(ch, args)?.toString().orEmpty() }

    private fun run(script: String, vararg preludes: String): String {
        val host = ScriptHost(JsBridge(context, OkHttpClient(), JsPreferences(context, "r75-wc")), ScriptHost.KvStore(context, "r75-wc"), "r75-wc")
        val cx = Context.enter()
        try {
            cx.languageVersion = Context.VERSION_ES6
            cx.setInterpretedMode(true)
            val scope = cx.initStandardObjects()
            ScriptableObject.putProperty(scope, "globalThis", scope)
            ScriptableObject.putProperty(scope, "__b", Context.javaToJS(Binding(host), scope))
            cx.evaluateString(scope, "function sendMessage(c, a) { return String(__b.send(c, a)); } var console = { log: function () {}, error: function () {}, warn: function () {} }; var out = {};", "prelude", 1, null)
            cx.evaluateString(scope, File(RUNTIME).readText(), "provider_runtime.js", 1, null)
            for (p in preludes) cx.evaluateString(scope, File(File(RUNTIME).parentFile, p).readText(), p, 1, null)
            cx.evaluateString(scope, HELPERS + script, "case", 1, null)
            cx.processMicrotasks()
            return Context.toString(cx.evaluateString(scope, "JSON.stringify(out)", "out", 1, null))
        } finally {
            Context.exit()
        }
    }

    @Test fun digestHmacAndRandomMatchTheStandard() {
        val r = run("""
            crypto.subtle.digest("SHA-256", te("abc")).then(function (d) { out.sha256 = hex(d); });
            crypto.subtle.digest({ name: "sha-1" }, te("abc")).then(function (d) { out.sha1 = hex(d); });
            crypto.subtle.importKey("raw", te("key"), { name: "HMAC", hash: "SHA-256" }, false, ["sign", "verify"]).then(function (k) {
              out.hmacAlg = k.algorithm.hash.name;
              return crypto.subtle.sign("HMAC", k, te("The quick brown fox jumps over the lazy dog")).then(function (s) {
                out.hmac = hex(s);
                return crypto.subtle.verify("HMAC", k, s, te("The quick brown fox jumps over the lazy dog"));
              }).then(function (v) { out.verify = v; return crypto.subtle.verify("HMAC", k, new Uint8Array(32), te("x")); })
                .then(function (v) { out.verifyBad = v; });
            });
            var u = new Uint32Array(8); crypto.getRandomValues(u);
            out.random = u.some ? Array.prototype.some.call(u, function (x) { return x !== 0; }) : true;
            out.uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}${'$'}/.test(crypto.randomUUID());
        """.trimIndent())
        same("""{"random":true,"uuid":true,"sha256":"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad","sha1":"a9993e364706816aba3e25717850c26c9cd0d89d","hmacAlg":"SHA-256","hmac":"f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8","verify":true,"verifyBad":false}""", r)
    }

    @Test fun aesModesMatchNistAndRoundTrip() {
        val r = run("""
            var z = new Uint8Array(16);
            crypto.subtle.importKey("raw", z, "AES-GCM", true, ["encrypt", "decrypt"]).then(function (k) {
              return crypto.subtle.encrypt({ name: "AES-GCM", iv: new Uint8Array(12) }, k, z).then(function (c) {
                out.gcm = hex(c); return crypto.subtle.decrypt({ name: "AES-GCM", iv: new Uint8Array(12) }, k, c);
              }).then(function (p) { out.gcmBack = hex(p); return crypto.subtle.exportKey("raw", k); }).then(function (e) { out.exported = hex(e); })
                .then(function () { return crypto.subtle.decrypt({ name: "AES-GCM", iv: new Uint8Array(12) }, k, new Uint8Array(20)); })
                .then(null, function (e) { out.badTag = e.name; });
            });
            crypto.subtle.importKey("raw", unhex("2b7e151628aed2a6abf7158809cf4f3c"), { name: "AES-CTR" }, false, ["encrypt"]).then(function (k) {
              return crypto.subtle.encrypt({ name: "AES-CTR", counter: unhex("f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff"), length: 64 }, k, unhex("6bc1bee22e409f96e93d7e117393172a"));
            }).then(function (c) { out.ctr = hex(c); });
            crypto.subtle.importKey("raw", unhex("2b7e151628aed2a6abf7158809cf4f3c"), "AES-CBC", false, ["decrypt"]).then(function (k) {
              return crypto.subtle.decrypt({ name: "AES-CBC", iv: unhex("000102030405060708090a0b0c0d0e0f") }, k, unhex("7649abac8119b246cee98e9b12e9197d8964e0b149c10b7b682e6e39aaeb731c"));
            }).then(function (p) { out.cbc = hex(p); });
        """.trimIndent())
        same("""{"ctr":"874d6191b620e3261bef6864990db6ce","cbc":"6bc1bee22e409f96e93d7e117393172a","gcm":"0388dace60b6a392f328c2b971b2fe78ab6e47d42cec13bdf53a67b21257bddf","gcmBack":"00000000000000000000000000000000","exported":"00000000000000000000000000000000","badTag":"OperationError"}""", r)
    }

    @Test fun kdfsMatchTheRfcsAndUnknownAlgorithmsAreRefused() {
        val r = run("""
            crypto.subtle.importKey("raw", te("password"), "PBKDF2", false, ["deriveBits", "deriveKey"]).then(function (k) {
              return crypto.subtle.deriveBits({ name: "PBKDF2", salt: te("salt"), iterations: 4096, hash: "SHA-1" }, k, 160).then(function (b) {
                out.pbkdf2 = hex(b);
                return crypto.subtle.deriveKey({ name: "PBKDF2", salt: te("salt"), iterations: 2, hash: "SHA-256" }, k, { name: "AES-GCM", length: 256 }, false, ["encrypt"]);
              }).then(function (dk) { out.derived = dk.algorithm.name + "/" + dk.algorithm.length; });
            });
            var ikm = new Uint8Array(22); for (var i = 0; i < 22; i++) ikm[i] = 11;
            crypto.subtle.importKey("raw", ikm, "HKDF", false, ["deriveBits"]).then(function (k) {
              return crypto.subtle.deriveBits({ name: "HKDF", hash: "SHA-256", salt: unhex("000102030405060708090a0b0c"), info: unhex("f0f1f2f3f4f5f6f7f8f9") }, k, 336);
            }).then(function (b) { out.hkdf = hex(b); });
            crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, false, ["sign"]).then(null, function (e) { out.ecdsa = e.name; });
            crypto.subtle.importKey("jwk", {}, "AES-GCM", false, ["encrypt"]).then(null, function (e) { out.jwk = e.name; });
        """.trimIndent())
        same("""{"ecdsa":"NotSupportedError","jwk":"NotSupportedError","hkdf":"3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865","pbkdf2":"4b007901b765489abead49d926f721d065a429c1","derived":"AES-GCM/256"}""", r)
    }

    /** Zangetsu's helper set (its own provider tests stub exactly these); animecube decrypts its sources with them. */
    @Test fun zangetsuCryptoHelpersAnswerLikeZangetsu() {
        val r = run("""
            sha256Hex("tok").then(function (h) { out.sha = h; return aesCtrDecrypt({ keyHex: h, counterHex: "000102030405060708090A0B00000002", dataB64: "+MxKMXP1+Vehmlw=" }); })
              .then(function (t) { out.plain = t; });
            out.b64 = bytesToB64([255, 0, 1]);
            out.extract = typeof extractVideo;
        """.trimIndent(), "zangetsu_runtime.js")
        same("""{"b64":"/wAB","extract":"function","sha":"1a7674eb4ee78df7e1ac439a93c3fa8e3c945784d4dec9fd8e3011738b2f1d62","plain":"{\"a\":\"é1\"}"}""", r)
    }

    private fun same(expected: String, actual: String) = assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(actual))

    private companion object {
        val RUNTIME = listOf("src/main/assets/js/provider_runtime.js", "app/src/main/assets/js/provider_runtime.js").first { File(it).exists() }
        const val HELPERS = """
            function te(s) { var u = new Uint8Array(s.length); for (var i = 0; i < s.length; i++) u[i] = s.charCodeAt(i); return u; }
            function hex(b) { var u = new Uint8Array(b), s = ""; for (var i = 0; i < u.length; i++) s += (u[i] < 16 ? "0" : "") + u[i].toString(16); return s; }
            function unhex(h) { var u = new Uint8Array(h.length / 2); for (var i = 0; i < u.length; i++) u[i] = parseInt(h.substr(i * 2, 2), 16); return u; }
        """
    }
}
