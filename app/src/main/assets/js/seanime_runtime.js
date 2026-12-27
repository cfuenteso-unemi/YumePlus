/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 *
 * r72 item 44: the globals a Seanime content-provider extension expects, on top of provider_runtime.js. Written for
 * Yumeiro from Seanime's public extension contract (seanime.gitbook.io/seanime-extensions: Core APIs, the content
 * provider pages and the published core.d.ts type names); no Seanime code is used. An extension is one script that
 * declares `class Provider`; Yumeiro makes one Provider per call and calls a method on it (__invokeSea).
 *
 * Differences from the browser on purpose, because Seanime extensions are written for them:
 * - fetch() answers with text() and json() that return the value itself (await still works on a plain value).
 * - LoadDoc() selections hand each/map/filter callbacks a selection, not a node, and length() is callable.
 * - CryptoJS.enc.*.parse gives bytes (Uint8Array); a string AES key is its UTF-8 bytes; encrypting without an IV puts
 *   a random IV in front of the cipher text, and decrypting without one reads it from there.
 * Network still goes through the host guard with the same sandbox limits as every other script source.
 */
(function (G) {
  "use strict";
  var str = function (v) { return v === undefined || v === null ? "" : String(v); };
  var host = function (ch, args) { return sendMessage(ch, JSON.stringify(args || [])); };
  var baseFetch = G.fetch;

  // ---- bytes ------------------------------------------------------------------------------------------------------
  function utf8Bytes(s) {
    s = str(s);
    var out = [];
    for (var i = 0; i < s.length; i++) {
      var c = s.charCodeAt(i);
      if (c >= 0xd800 && c < 0xdc00 && i + 1 < s.length) {
        var d = s.charCodeAt(i + 1);
        if (d >= 0xdc00 && d < 0xe000) { c = 0x10000 + ((c - 0xd800) << 10) + (d - 0xdc00); i++; }
      }
      if (c < 0x80) out.push(c);
      else if (c < 0x800) out.push(0xc0 | (c >> 6), 0x80 | (c & 63));
      else if (c < 0x10000) out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63));
      else out.push(0xf0 | (c >> 18), 0x80 | ((c >> 12) & 63), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63));
    }
    return new Uint8Array(out);
  }
  function utf8Text(b) {
    var s = "", i = 0;
    while (i < b.length) {
      var c = b[i++];
      if (c < 0x80) { s += String.fromCharCode(c); continue; }
      var n = c >= 0xf0 ? 3 : c >= 0xe0 ? 2 : c >= 0xc0 ? 1 : 0;
      var cp = n === 3 ? c & 7 : n === 2 ? c & 15 : c & 31;
      if (n === 0) { s += "\ufffd"; continue; }
      for (var k = 0; k < n && i < b.length; k++) cp = (cp << 6) | (b[i++] & 63);
      if (cp >= 0x10000) { cp -= 0x10000; s += String.fromCharCode(0xd800 + (cp >> 10), 0xdc00 + (cp & 1023)); }
      else s += String.fromCharCode(cp);
    }
    return s;
  }
  function latin1Bytes(s) { s = str(s); var b = new Uint8Array(s.length); for (var i = 0; i < s.length; i++) b[i] = s.charCodeAt(i) & 255; return b; }
  function latin1Text(b) { var s = ""; for (var i = 0; i < b.length; i++) s += String.fromCharCode(b[i]); return s; }
  function hexText(b) { var s = ""; for (var i = 0; i < b.length; i++) s += (b[i] < 16 ? "0" : "") + b[i].toString(16); return s; }
  function hexBytes(h) {
    h = str(h).replace(/[^0-9a-fA-F]/g, "");
    if (h.length % 2) h = "0" + h;
    var b = new Uint8Array(h.length / 2);
    for (var i = 0; i < b.length; i++) b[i] = parseInt(h.substr(i * 2, 2), 16);
    return b;
  }
  function b64Text(b) { return G.btoa(latin1Text(b)); }
  function b64Bytes(s) {
    s = str(s).replace(/\s+/g, "").replace(/-/g, "+").replace(/_/g, "/");
    while (s.length % 4) s += "=";
    return latin1Bytes(G.atob(s));
  }
  /** Any byte-ish value (Uint8Array, ArrayBuffer, number array, WordArray-like) as a Uint8Array; strings as UTF-8. */
  function asBytes(v) {
    if (v instanceof Uint8Array) return v;
    if (v instanceof ArrayBuffer) return new Uint8Array(v);
    if (v && v.__bytes instanceof Uint8Array) return v.__bytes;
    if (Array.isArray(v)) return new Uint8Array(v);
    if (v && typeof v === "object" && typeof v.length === "number") return new Uint8Array(Array.prototype.slice.call(v));
    return utf8Bytes(str(v));
  }
  function concat(a, b) { var o = new Uint8Array(a.length + b.length); o.set(a, 0); o.set(b, a.length); return o; }

  G.$toBytes = function (v) { return asBytes(v); };
  G.$toString = function (v) { return typeof v === "string" ? v : utf8Text(asBytes(v)); };

  // Buffer.from(x, "base64" | "hex" | "utf8" | "latin1" | "binary") and buf.toString(encoding), as extensions use them.
  function encodeAs(b, enc) {
    switch (str(enc || "utf8").toLowerCase()) {
      case "base64": return b64Text(b);
      case "base64url": return b64Text(b).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
      case "hex": return hexText(b);
      case "latin1": case "binary": case "ascii": return latin1Text(b);
      default: return utf8Text(b);
    }
  }
  function decodeAs(s, enc) {
    switch (str(enc || "utf8").toLowerCase()) {
      case "base64": case "base64url": return b64Bytes(s);
      case "hex": return hexBytes(s);
      case "latin1": case "binary": case "ascii": return latin1Bytes(s);
      default: return utf8Bytes(s);
    }
  }
  function toBuffer(bytes) {
    var b = new Uint8Array(bytes);
    b.toString = function (enc) { return encodeAs(this, enc); };
    b.equals = function (o) { var x = asBytes(o); if (x.length !== this.length) return false; for (var i = 0; i < x.length; i++) if (x[i] !== this[i]) return false; return true; };
    b.toJSON = function () { return { type: "Buffer", data: Array.prototype.slice.call(this) }; };
    return b;
  }
  G.Buffer = {
    from: function (v, enc) { return toBuffer(typeof v === "string" ? decodeAs(v, enc) : asBytes(v)); },
    alloc: function (n) { return toBuffer(new Uint8Array(n | 0)); },
    concat: function (list) { var o = new Uint8Array(0); (list || []).forEach(function (x) { o = concat(o, asBytes(x)); }); return toBuffer(o); },
    isBuffer: function (v) { return v instanceof Uint8Array; },
    byteLength: function (s, enc) { return decodeAs(str(s), enc).length; },
  };

  // ---- small helpers ------------------------------------------------------------------------------------------------
  G.$clone = function (v) { return v === undefined ? undefined : JSON.parse(JSON.stringify(v)); };
  G.$replace = function (target, value) {
    if (target && typeof target === "object" && value && typeof value === "object") {
      Object.keys(target).forEach(function (k) { delete target[k]; });
      Object.assign(target, value);
    }
  };
  G.$arrayOf = function () { return []; };
  G.$unmarshalJSON = function (data, dst) { var v = typeof data === "string" ? JSON.parse(data) : data; if (dst && typeof dst === "object") Object.assign(dst, v); };
  G.$await = function () {};
  // Seanime's $sleep blocks; QuickJS has no blocking sleep, so a short wait is spent here (capped, it still counts
  // against the call's time budget).
  G.$sleep = function (ms) { var end = Date.now() + Math.min(Math.max(0, Number(ms) || 0), 2000); while (Date.now() < end) { /* wait */ } };
  G.__isOffline__ = false;

  // The user's values for the manifest's userConfig fields; set as a global after this file runs.
  G.$getUserPreference = function (key) { var v = (G.__SEA_PREFS || {})[str(key)]; return v === undefined || v === null ? undefined : String(v); };

  // $store: Seanime keeps it in memory for the extension; Yumeiro keeps it in the extension's own small store, so it
  // also lasts between calls (each call runs in a fresh engine).
  function kvGet(k) { var v = host("kv_get", ["sea:" + str(k)]); if (v === "") return undefined; try { return JSON.parse(v); } catch (e) { return undefined; } }
  G.$store = {
    get: function (k) { return kvGet(k); },
    getUnsafe: function (k) { return kvGet(k); },
    set: function (k, v) { host("kv_set", ["sea:" + str(k), JSON.stringify(v === undefined ? null : v)]); },
    has: function (k) { return kvGet(k) !== undefined; },
    remove: function (k) { host("kv_delete", ["sea:" + str(k)]); },
    getOrSet: function (k, f) { var v = kvGet(k); if (v !== undefined) return v; v = typeof f === "function" ? f() : f; G.$store.set(k, v); return v; },
    keys: function () { return JSON.parse(host("kv_keys", []) || "[]").filter(function (k) { return k.indexOf("sea:") === 0; }).map(function (k) { return k.slice(4); }); },
    values: function () { return G.$store.keys().map(kvGet); },
    watch: function () { return function () {}; },
  };

  G.ChromeDP = {
    newBrowser: function () { return Promise.reject(new Error("This extension needs a desktop Chrome browser (ChromeDP), which Yumeiro doesn't run for extensions")); },
  };

  // ---- fetch ---------------------------------------------------------------------------------------------------------
  function plainHeaders(h) {
    var o = {};
    if (h && typeof h.forEach === "function") h.forEach(function (v, k) { o[k] = v; });
    return o;
  }
  function cookiesOf(headers) {
    var out = {}, raw = headers["set-cookie"];
    if (!raw) return out;
    str(raw).split(/,(?=\s*[^;,=\s]+=)/).forEach(function (c) {
      var kv = c.split(";")[0], i = kv.indexOf("=");
      if (i > 0) out[kv.slice(0, i).trim()] = kv.slice(i + 1).trim();
    });
    return out;
  }
  // FormData: text fields sent as multipart/form-data, as browsers and Seanime's fetch do. Byte values are sent as
  // their UTF-8 text, since request bodies travel to the host as text.
  function FormData() { this._l = []; }
  FormData.prototype = {
    append: function (k, v, name) { this._l.push([str(k), v, name]); },
    set: function (k, v, name) { this.delete(k); this.append(k, v, name); },
    get: function (k) { for (var i = 0; i < this._l.length; i++) if (this._l[i][0] === str(k)) return this._l[i][1]; return null; },
    getAll: function (k) { return this._l.filter(function (e) { return e[0] === str(k); }).map(function (e) { return e[1]; }); },
    has: function (k) { return this.get(k) !== null; },
    delete: function (k) { this._l = this._l.filter(function (e) { return e[0] !== str(k); }); },
    forEach: function (fn) { var self = this; this._l.forEach(function (e) { fn(e[1], e[0], self); }); },
    entries: function () { return this._l.map(function (e) { return [e[0], e[1]]; })[Symbol.iterator](); },
  };
  FormData.prototype[Symbol.iterator] = FormData.prototype.entries;
  G.FormData = FormData;
  function multipart(fd, headers) {
    var boundary = "----YumeiroForm" + Math.random().toString(36).slice(2) + Date.now().toString(36);
    var out = "";
    fd._l.forEach(function (e) {
      var v = e[1], file = e[2];
      var isBytes = v instanceof Uint8Array || v instanceof ArrayBuffer;
      out += "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + e[0].replace(/"/g, "%22") + "\"";
      if (isBytes || file) out += "; filename=\"" + str(file || "blob").replace(/"/g, "%22") + "\"\r\nContent-Type: application/octet-stream";
      out += "\r\n\r\n" + (isBytes ? G.$toString(asBytes(v)) : str(v)) + "\r\n";
    });
    out += "--" + boundary + "--\r\n";
    Object.keys(headers).forEach(function (k) { if (k.toLowerCase() === "content-type") delete headers[k]; });
    headers["Content-Type"] = "multipart/form-data; boundary=" + boundary;
    return out;
  }
  function bodyOf(body, headers) {
    if (body === undefined || body === null) return undefined;
    if (typeof body === "string") return body;
    if (body instanceof FormData) return multipart(body, headers);
    if (G.URLSearchParams && body instanceof G.URLSearchParams) {
      if (!Object.keys(headers).some(function (k) { return k.toLowerCase() === "content-type"; })) headers["Content-Type"] = "application/x-www-form-urlencoded";
      return body.toString();
    }
    if (body instanceof Uint8Array || body instanceof ArrayBuffer) return latin1Text(asBytes(body));
    if (!Object.keys(headers).some(function (k) { return k.toLowerCase() === "content-type"; })) headers["Content-Type"] = "application/json";
    return JSON.stringify(body);
  }
  G.fetch = function (url, opts) {
    opts = opts || {};
    var method = str(opts.method || "GET").toUpperCase();
    var headers = {};
    var h = opts.headers || {};
    if (h && typeof h.forEach === "function" && !(h instanceof Array)) h.forEach(function (v, k) { headers[k] = str(v); });
    else for (var k in h) if (Object.prototype.hasOwnProperty.call(h, k)) headers[k] = str(h[k]);
    var init = { method: method, headers: headers, signal: opts.signal };
    var b = bodyOf(opts.body, headers);
    if (b !== undefined && method !== "GET" && method !== "HEAD") init.body = b;
    return baseFetch(str(url), init).then(function (r) {
      return r.text().then(function (text) {
        var hs = plainHeaders(r.headers);
        var raw = {};
        Object.keys(hs).forEach(function (k) { raw[k] = [hs[k]]; });
        return {
          ok: r.ok, status: r.status, statusText: r.statusText, method: method, url: r.url, redirected: !!r.redirected,
          headers: hs, rawHeaders: raw, cookies: cookiesOf(hs),
          contentType: hs["content-type"] || "", contentLength: Number(hs["content-length"] || text.length),
          text: function () { return text; },
          json: function () { return JSON.parse(text); },
          bytes: function () { return latin1Bytes(text); },
        };
      });
    });
  };

  // ---- LoadDoc -------------------------------------------------------------------------------------------------------
  function count(n) {
    var f = function () { return n; };
    f.valueOf = function () { return n; };
    f.toString = function () { return String(n); };
    f.toJSON = function () { return n; };
    return f;
  }
  function Doc(sel) {
    this._s = sel;
    this.length = count(sel.length);
  }
  function wrapD(sel) { return new Doc(sel); }
  function each(d, fn, keepGoing) {
    for (var i = 0; i < d._s.length; i++) {
      var one = wrapD(d._s.eq(i));
      var r = fn.call(one, i, one);
      if (keepGoing && r === false) break;
    }
  }
  function byTest(d, f, keep) {
    var idx = [];
    for (var i = 0; i < d._s.length; i++) { var one = wrapD(d._s.eq(i)); if (!!f.call(one, i, one) === keep) idx.push(d._s._h[i]); }
    return idx;
  }
  function subset(d, handles) {
    var s = d._s.slice(0, 0);
    return wrapD(s.add({ _h: handles }));
  }
  var nav = ["children", "closest", "find", "next", "nextAll", "parent", "parents", "prev", "prevAll", "siblings", "has"];
  Doc.prototype = {
    attr: function (n) { return this._s.attr(n); },
    attrs: function () { return this._s._h.length ? JSON.parse(host("dom_attrs", [this._s._h[0]]) || "{}") : {}; },
    data: function (n) { return n === undefined ? undefined : this._s.attr("data-" + n); },
    text: function () { return this._s.text(); },
    html: function () { return this._s.html(); },
    outerHtml: function () { return this._s.toString(); },
    contents: function () { return wrapD(this._s.contents()); },
    contentsFiltered: function (css) { return wrapD(this._s.contents().filter(css)); },
    end: function () { return this; },
    eq: function (i) { return wrapD(this._s.eq(i)); },
    first: function () { return wrapD(this._s.first()); },
    last: function () { return wrapD(this._s.last()); },
    slice: function (a, b) { return wrapD(this._s.slice(a, b)); },
    each: function (fn) { each(this, fn, true); return this; },
    map: function (fn) {
      var out = [];
      each(this, function (i, e) { var v = fn.call(e, i, e); if (v !== null && v !== undefined) out.push(v); });
      out.get = function (i) { return i === undefined ? out.slice() : out[i < 0 ? out.length + i : i]; };
      out.toArray = function () { return out.slice(); };
      return out;
    },
    filter: function (f) { return typeof f === "function" ? subset(this, byTest(this, f, true)) : wrapD(this._s.filter(f)); },
    not: function (f) { return typeof f === "function" ? subset(this, byTest(this, f, false)) : wrapD(this._s.not(f)); },
    is: function (f) { return typeof f === "function" ? byTest(this, f, true).length > 0 : this._s.is(f); },
    hasClass: function (c) { return this._s.hasClass(c); },
    nextUntil: function (css, until) { return untilWalk(this, "next", css, until); },
    prevUntil: function (css, until) { return untilWalk(this, "prev", css, until); },
    parentsUntil: function (css, until) { return untilWalk(this, "parent", css, until); },
    toArray: function () { var a = []; each(this, function (i, e) { a.push(e); }); return a; },
    get: function (i) { var a = this.toArray(); return i === undefined ? a : a[i < 0 ? a.length + i : i]; },
    val: function () { return this._s.attr("value"); },
    toString: function () { return this._s.toString(); },
  };
  nav.forEach(function (name) { Doc.prototype[name] = function (css) { return wrapD(this._s[name](css)); }; });
  Doc.prototype[Symbol.iterator] = function () { return this.toArray()[Symbol.iterator](); };
  function untilWalk(d, step, stop, filter) {
    var handles = [];
    for (var i = 0; i < d._s.length; i++) {
      var cur = d._s.eq(i)[step]();
      var guard = 0;
      while (cur.length && guard++ < 500) {
        if (stop && cur.is(stop)) break;
        if (!filter || cur.is(filter)) handles.push(cur._h[0]);
        cur = cur[step]();
      }
    }
    return subset(d, handles);
  }
  G.LoadDoc = function (html) {
    var $ = G.cheerio.load(str(html));
    var fn = function (sel) {
      if (sel instanceof Doc) return sel;
      return wrapD($(sel));
    };
    fn.root = function () { return wrapD($.root()); };
    fn.html = function () { return $.html(); };
    fn.text = function () { return $.text(); };
    return fn;
  };

  // ---- CryptoJS (Seanime's flavour) ----------------------------------------------------------------------------------
  function encoder(parse, stringify) { return { parse: parse, stringify: function (v) { return stringify(asBytes(v)); } }; }
  var enc = {
    Utf8: encoder(utf8Bytes, utf8Text),
    Base64: encoder(b64Bytes, b64Text),
    Hex: encoder(hexBytes, hexText),
    Latin1: encoder(latin1Bytes, latin1Text),
  };
  function words(bytes, defaultEnc) {
    return {
      __bytes: bytes,
      iv: null,
      toString: function (e) { return (e || defaultEnc).stringify(bytes); },
    };
  }
  function keyBytes(k) { return typeof k === "string" ? utf8Bytes(k) : asBytes(k); }
  function randomIv() { var b = new Uint8Array(16); for (var i = 0; i < 16; i++) b[i] = Math.floor(Math.random() * 256); return b; }
  function aes(encrypt, data, key, iv) {
    var out = host("crypto_cipher", [encrypt ? "enc" : "dec", "AES", "CBC", "Pkcs7", hexText(keyBytes(key)), hexText(iv), hexText(data)]);
    return hexBytes(out);
  }
  G.CryptoJS = {
    enc: enc,
    AES: {
      encrypt: function (message, key, cfg) {
        var given = cfg && cfg.iv ? asBytes(cfg.iv) : null;
        var iv = given || randomIv();
        var ct = aes(true, typeof message === "string" ? utf8Bytes(message) : asBytes(message), key, iv);
        var w = words(given ? ct : concat(iv, ct), enc.Base64);
        w.iv = iv;
        return w;
      },
      decrypt: function (message, key, cfg) {
        var data = typeof message === "string" ? b64Bytes(message) : asBytes(message);
        var iv = cfg && cfg.iv ? asBytes(cfg.iv) : null;
        if (!iv) { iv = data.slice(0, 16); data = data.slice(16); }
        try { return words(aes(false, data, key, iv), enc.Utf8); } catch (e) { return words(new Uint8Array(0), enc.Utf8); }
      },
    },
  };

  // ---- $habari: release-name parser (Yumeiro's own, for the fields extensions read) ---------------------------------
  var RES = /\b(2160p|1440p|1080p|720p|576p|540p|480p|360p|4k)\b/i;
  G.$habari = {
    parse: function (name) {
      var s = str(name), m = {};
      var noExt = s.replace(/\.(mkv|mp4|avi|webm|ts|m4v)$/i, function (x) { m.file_extension = x.slice(1); return ""; });
      var g = noExt.match(/^\s*\[([^\]]+)\]/);
      if (g) m.release_group = g[1].trim();
      var r = noExt.match(RES);
      if (r) m.video_resolution = r[1].toLowerCase() === "4k" ? "2160p" : r[1].toLowerCase();
      var y = noExt.match(/[\[(]?((?:19|20)\d{2})[\])]?/);
      if (y) m.year = y[1];
      var se = noExt.match(/\bS(\d{1,2})(?:\s*-\s*S?(\d{1,2}))?(?:E(\d{1,4}))?\b/i);
      if (se) { m.season_number = se[2] ? [se[1], se[2]] : [String(parseInt(se[1], 10))]; if (se[3]) m.episode_number = [String(parseInt(se[3], 10))]; }
      var sw = noExt.match(/\bseason\s*(\d{1,2})\b/i);
      if (!m.season_number && sw) m.season_number = [sw[1]];
      if (!m.episode_number) {
        var ep = noExt.match(/(?:\s-\s|\bE(?:p(?:isode)?)?\.?\s*|#)(\d{1,4})(?:v\d)?(?:\s*-\s*(\d{1,4}))?\b/i);
        if (ep) m.episode_number = ep[2] ? [ep[1], ep[2]] : [ep[1]];
      }
      var part = noExt.match(/\b(?:part|cour)\s*(\d{1,2})\b/i);
      if (part) m.part_number = [part[1]];
      var audio = noExt.match(/\b(dual[\s-]?audio|multi[\s-]?audio|aac|opus|flac|ac3|eac3|dts)\b/gi);
      if (audio) m.audio_term = audio;
      var vt = noExt.match(/\b(hevc|x265|x264|h\.?264|h\.?265|av1|10bit|8bit|hdr)\b/gi);
      if (vt) m.video_term = vt;
      var src = noExt.match(/\b(bd|bluray|blu-ray|bdrip|web-?dl|webrip|web|dvd|tv)\b/gi);
      if (src) m.source = src;
      var batch = noExt.match(/\b(batch|complete)\b/i);
      if (batch) m.release_information = [batch[1]];
      var title = noExt.replace(/^\s*\[[^\]]*\]\s*/, "").replace(/\[[^\]]*\]|\([^)]*\)/g, " ");
      title = title.split(/\s-\s\d|\bS\d{1,2}E?\d*\b|\bseason\s*\d|\b(?:19|20)\d{2}\b|\b\d{3,4}p\b/i)[0];
      title = title.replace(/[._]/g, " ").replace(/\s+/g, " ").trim().replace(/[-\s]+$/, "");
      if (title) m.title = title;
      m.formatted_title = m.year && title ? title + " (" + m.year + ")" : title;
      m.file_name = s;
      return m;
    },
  };

  // ---- $scannerUtils: title matching helpers (Yumeiro's own) --------------------------------------------------------
  var ROMAN = { i: 1, ii: 2, iii: 3, iv: 4, v: 5, vi: 6, vii: 7, viii: 8, ix: 9, x: 10 };
  var ORD = /\b(\d+)(?:st|nd|rd|th)\s+(season|part|cour)\b/i;
  function fold(s) {
    return str(s).normalize ? str(s).normalize("NFKD").replace(/[\u0300-\u036f]/g, "") : str(s);
  }
  function seasonOf(t) {
    var s = fold(t);
    var m = s.match(/\bseason\s*(\d+)\b/i) || s.match(/\bS(\d{1,2})\b/) || (ORD.test(s) && /season/i.test(s.match(ORD)[2]) ? [0, s.match(ORD)[1]] : null);
    if (m) return parseInt(m[1], 10);
    var r = s.match(/\bseason\s+(i{1,3}|iv|v|vi{0,3}|ix|x)\b/i);
    return r ? ROMAN[r[1].toLowerCase()] : -1;
  }
  function partOf(t) {
    var s = fold(t);
    var m = s.match(/\b(?:part|cour)\s*(\d+)\b/i);
    if (m) return parseInt(m[1], 10);
    var o = s.match(ORD);
    if (o && /part|cour/i.test(o[2])) return parseInt(o[1], 10);
    var r = s.match(/\b(?:part|cour)\s+(i{1,3}|iv|v|vi{0,3}|ix|x)\b/i);
    return r ? ROMAN[r[1].toLowerCase()] : -1;
  }
  function yearOf(t) { var m = str(t).match(/\b(19[5-9]\d|20\d{2})\b/); return m ? parseInt(m[1], 10) : -1; }
  var NOISE = /\b(the|a|an|season|part|cour|tv|ova|ona|movie|special|specials|\d+(?:st|nd|rd|th))\b/gi;
  function norm(t) {
    return fold(t).toLowerCase().replace(/[’']s\b/g, "s").replace(/[^a-z0-9\u3040-\u30ff\u4e00-\u9fff]+/g, " ").replace(/\s+/g, " ").trim();
  }
  function tokens(t) { return norm(t).replace(NOISE, " ").split(" ").filter(function (x) { return x && x.length > 0; }); }
  function similarity(a, b) {
    a = norm(a); b = norm(b);
    if (!a || !b) return 0;
    if (a === b) return 1;
    var ta = tokens(a), tb = tokens(b);
    if (!ta.length || !tb.length) return 0;
    var hit = ta.filter(function (x) { return tb.indexOf(x) >= 0; }).length;
    var dice = (2 * hit) / (ta.length + tb.length);
    var sa = seasonOf(a), sb = seasonOf(b);
    if (sa > 0 && sb > 0 && sa !== sb) dice *= 0.5;
    return Math.max(0, Math.min(1, dice));
  }
  G.$scannerUtils = {
    normalizeTitle: function (t) {
      var n = norm(t), tk = tokens(t);
      return { original: str(t), normalized: n, cleanBaseTitle: tk.join(" "), denoisedTitle: tk.join(" "), tokens: tk, season: seasonOf(t), part: partOf(t), year: yearOf(t), isMain: seasonOf(t) <= 1 && partOf(t) <= 1 };
    },
    extractPartNumber: partOf,
    extractSeasonNumber: seasonOf,
    extractYear: yearOf,
    compareTitles: similarity,
    findBestMatch: function (target, list) {
      var best = "", score = -1;
      (list || []).forEach(function (c) { var s = similarity(target, c); if (s > score) { score = s; best = c; } });
      return best;
    },
    getSignificantTokens: tokens,
    buildSearchQuery: function (t) { return tokens(t).join(" "); },
    buildAdvancedQuery: function (ts) { return (ts || []).map(function (t) { return tokens(t).join(" "); }).filter(Boolean).join(" | "); },
    sanitizeQuery: function (q) { return str(q).replace(/[^\p{L}\p{N}\s]/gu, " ").replace(/\s+/g, " ").trim(); },
    buildSeasonQuery: function (t, s) { return tokens(t).join(" ") + (s > 1 ? " season " + s : ""); },
    buildPartQuery: function (t, p) { return tokens(t).join(" ") + (p > 1 ? " part " + p : ""); },
    buildSmartSearchTitles: function (ts) {
      var seen = {}, out = [], season = -1, part = -1;
      (ts || []).forEach(function (t) {
        if (season < 0) season = seasonOf(t);
        if (part < 0) part = partOf(t);
        var q = tokens(t).join(" ");
        if (q && !seen[q]) { seen[q] = 1; out.push(q); }
      });
      return { titles: out, season: season, part: part };
    },
  };

  // ---- $torrentUtils: .torrent bytes (base64) to a magnet link ------------------------------------------------------
  function infoSpan(b) {
    var i = 0;
    function skip() {
      var c = b[i];
      if (c === 0x69) { while (b[i] !== 0x65) i++; i++; return; }
      if (c === 0x6c || c === 0x64) { i++; while (b[i] !== 0x65) { if (c === 0x64) skip(); skip(); } i++; return; }
      var n = 0;
      while (b[i] !== 0x3a) { n = n * 10 + (b[i] - 48); i++; }
      i += 1 + n;
    }
    if (b[0] !== 0x64) throw new Error("Not a torrent file");
    i = 1;
    while (i < b.length && b[i] !== 0x65) {
      var start = i, n = 0;
      while (b[i] !== 0x3a) { n = n * 10 + (b[i] - 48); i++; }
      var key = latin1Text(b.slice(i + 1, i + 1 + n));
      i += 1 + n;
      var vs = i;
      skip();
      if (key === "info") return [vs, i];
      if (i <= start) break;
    }
    throw new Error("Torrent file has no info");
  }
  G.$torrentUtils = {
    getMagnetLinkFromTorrentData: function (data) {
      var b = typeof data === "string" ? (/^d\d+:/.test(data) ? latin1Bytes(data) : b64Bytes(data)) : asBytes(data);
      var span = infoSpan(b);
      var hash = host("crypto_hash", ["SHA1", hexText(b.slice(span[0], span[1]))]);
      return "magnet:?xt=urn:btih:" + hash;
    },
  };

  // ---- the call ------------------------------------------------------------------------------------------------------
  G.__invokeSea = function (fnName, argsJson) {
    var done = false;
    function ok(v) { if (done) return; done = true; __result(JSON.stringify(v === undefined ? null : v)); }
    function fail(e) { if (done) return; done = true; __error(G.__errText(e)); }
    Promise.resolve().then(function () {
      // Install step: TypeScript types removed by seanime_ts.js (Sucrase, MIT); no extension code is run.
      if (fnName === "__strip") {
        if (typeof G.__seaStripTypes !== "function") throw new Error("The TypeScript reader isn't loaded");
        return G.__seaStripTypes(str(JSON.parse(argsJson || "[]")[0]));
      }
      // eslint-disable-next-line no-undef
      var P = typeof Provider === "function" ? Provider : G.Provider;
      if (typeof P !== "function") throw new Error("This extension has no Provider class");
      var p = new P();
      if (typeof p[fnName] !== "function") throw new Error(fnName + " is not defined by this extension");
      var args = JSON.parse(argsJson || "[]");
      return p[fnName].apply(p, Array.isArray(args) ? args : [args]);
    }).then(ok, fail);
  };
})(globalThis);
