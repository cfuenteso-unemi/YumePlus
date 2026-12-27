/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 *
 * R28 item 19: the globals a Zangetsu provider script expects, on top of provider_runtime.js.
 * Written for Yumeiro from the public contract of the zangetsu-providers repository (function
 * names and the shapes they return); no Zangetsu code is used. A provider is a plain script whose
 * top-level functions (getHome, search, getDetail, getVideoSources, ...) become globals; each
 * returns a value or a promise. Network still goes through the host guard (SRC-2), with the same
 * sandbox limits as every other script source.
 */
(function (G) {
  "use strict";
  var host = function (ch, args) { return sendMessage(ch, JSON.stringify(args || [])); };
  var str = function (v) { return v === undefined || v === null ? "" : String(v); };
  var baseFetch = G.fetch;

  function plainHeaders(h) {
    var o = {};
    if (h && typeof h.forEach === "function") h.forEach(function (v, k) { o[k] = v; });
    return o;
  }

  // fetch(url, {method, headers, body, timeoutMs}) → {ok, status, headers, url, body, text(), json()}.
  // A browser-rendered fetch (opts.browser) isn't available here: it is answered as a plain request.
  G.fetch = function (url, opts) {
    opts = opts || {};
    var init = { method: str(opts.method || "GET").toUpperCase(), headers: opts.headers || {} };
    if (opts.body !== undefined && opts.body !== null && init.method !== "GET") {
      init.body = typeof opts.body === "string" ? opts.body : JSON.stringify(opts.body);
    }
    return baseFetch(str(url), init).then(function (r) {
      return r.text().then(function (text) {
        return {
          ok: r.ok, status: r.status, url: r.url, headers: plainHeaders(r.headers), body: text,
          text: function () { return Promise.resolve(text); },
          json: function () { return Promise.resolve().then(function () { return JSON.parse(text); }); },
        };
      });
    });
  };

  var ENTITIES = { amp: "&", lt: "<", gt: ">", quot: "\"", apos: "'", nbsp: " ", "#39": "'" };
  // Text of an HTML fragment: tags dropped, entities decoded, runs of space folded.
  G.htmlText = function (html) {
    // Tags are dropped until none is left: one pass left "<scr<b>ipt>" as "<script>" (CodeQL #146).
    var s = str(html).replace(/<br\s*\/?>/gi, "\n"), prev;
    do { prev = s; s = s.replace(/<[^>]*>/g, ""); } while (s !== prev);
    return s
      .replace(/&(#x[0-9a-f]+|#\d+|[a-z0-9]+);/gi, function (m, e) {
        var k = e.toLowerCase();
        if (k.charAt(0) === "#") {
          var n = k.charAt(1) === "x" ? parseInt(k.slice(2), 16) : parseInt(k.slice(1), 10);
          return isNaN(n) ? m : String.fromCharCode(n);
        }
        return ENTITIES[k] !== undefined ? ENTITIES[k] : m;
      })
      .replace(/[ \t\r\f\v]+/g, " ");
  };

  // [href] made absolute against [base].
  G.absUrl = function (href, base) {
    var h = str(href).trim(), b = str(base);
    if (!h) return "";
    if (/^[a-z][a-z0-9+.-]*:/i.test(h)) return h;
    var scheme = (b.match(/^([a-z][a-z0-9+.-]*):/i) || [, "https"])[1];
    if (h.indexOf("//") === 0) return scheme + ":" + h;
    var origin = (b.match(/^[a-z][a-z0-9+.-]*:\/\/[^\/?#]+/i) || [""])[0];
    if (h.charAt(0) === "/") return origin + h;
    var dir = b.replace(/[?#].*$/, "");
    dir = dir.length > origin.length ? dir.replace(/\/[^\/]*$/, "/") : origin + "/";
    return dir + h.replace(/^\.\//, "");
  };

  var B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
  G.base64ToBytes = function (s) {
    var t = str(s).replace(/[\s=]/g, "").replace(/-/g, "+").replace(/_/g, "/");
    var out = [], buf = 0, bits = 0;
    for (var i = 0; i < t.length; i++) {
      var v = B64.indexOf(t.charAt(i));
      if (v < 0) continue;
      buf = (buf << 6) | v; bits += 6;
      if (bits >= 8) { bits -= 8; out.push((buf >> bits) & 255); }
    }
    return new Uint8Array(out);
  };
  G.bytesToHex = function (b) {
    var o = "";
    for (var i = 0; i < (b ? b.length : 0); i++) o += (b[i] < 16 ? "0" : "") + (b[i] & 255).toString(16);
    return o;
  };
  if (typeof G.atob !== "function") {
    G.atob = function (s) {
      var b = G.base64ToBytes(s), o = "";
      for (var i = 0; i < b.length; i++) o += String.fromCharCode(b[i]);
      return o;
    };
  }

  // r75 bundle parity: the rest of Zangetsu's documented helper set (its tests stub exactly these). Promise-shaped,
  // as in Zangetsu; the bytes go to the host (ScriptCrypto), hex in / hex out. Before this, animecube failed here only.
  function hostHex(ch, args) {
    var r = host(ch, args);
    if (r === "") throw new Error("Crypto operation failed");
    return r;
  }
  function hexOfText(t) {
    var u = unescape(encodeURIComponent(str(t))), o = "";
    for (var i = 0; i < u.length; i++) o += (u.charCodeAt(i) < 16 ? "0" : "") + u.charCodeAt(i).toString(16);
    return o;
  }
  G.bytesToB64 = function (b) {
    var s = "";
    for (var i = 0; i < (b ? b.length : 0); i++) s += String.fromCharCode(b[i] & 255);
    return G.btoa(s);
  };
  // sha256Hex(text) → Promise of the lowercase hex SHA-256 of the text's UTF-8 bytes.
  G.sha256Hex = function (message) {
    return Promise.resolve().then(function () { return hostHex("crypto_hash", ["SHA256", hexOfText(message)]); });
  };
  // aesCtrDecrypt({keyHex, counterHex, dataB64}) → Promise of the plaintext as UTF-8 text.
  G.aesCtrDecrypt = function (o) {
    return Promise.resolve().then(function () {
      o = o || {};
      var data = G.bytesToHex(G.base64ToBytes(str(o.dataB64)));
      if (!data) return "";
      var out = hostHex("crypto_aes", ["dec", "CTR", str(o.keyHex).toLowerCase(), str(o.counterHex).toLowerCase(), data, "", "128"]);
      var b = new Uint8Array(out.length >> 1);
      for (var i = 0; i < b.length; i++) b[i] = parseInt(out.substr(i * 2, 2), 16);
      return new G.TextDecoder().decode(b);
    });
  };
  // extractVideo(embedUrl, {referer}) → Promise of [{url, quality, headers, subtitles}], from Yumeiro's own host
  // extractors (Zangetsu routes to its extractor scripts; the answer has the shape getVideoSources returns).
  G.extractVideo = function (embedUrl, opts) {
    return Promise.resolve().then(function () {
      opts = opts || {};
      var ref = opts.referer || (opts.headers && (opts.headers.Referer || opts.headers.referer)) || "";
      var r = host("sky_extract", [str(embedUrl), str(ref)]);
      var list = r ? JSON.parse(r) : [];
      if (!list.length) throw new Error("No extractor for " + str(embedUrl).replace(/^https?:\/\/([^\/]+).*$/i, "$1"));
      return list;
    });
  };

  // Dean Edwards style packed scripts, through the host's unpacker.
  G.unpackJs = function (js) { return str(host("sky_unpack", [str(js)])); };

  if (G.__settings === undefined || G.__settings === null) G.__settings = {};

  // Calls a global provider function and answers its value (or the value of the promise it returns).
  G.__invokeZan = function (fnName, argsJson) {
    var done = false;
    function answer(v) { if (done) return; done = true; __result(JSON.stringify(v === undefined ? null : v)); }
    function fail(e) { if (done) return; done = true; __error(G.__errText(e)); }
    Promise.resolve().then(function () {
      var target = G[fnName];
      if (typeof target !== "function") throw new Error(fnName + " is not defined by this source");
      var args = JSON.parse(argsJson || "[]");
      return target.apply(null, Array.isArray(args) ? args : [args]);
    }).then(answer, fail);
  };
})(globalThis);
