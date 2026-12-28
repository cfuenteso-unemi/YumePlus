/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sync

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * r73 item 57 (StreamLah #6 item 2): the phone keeps the TV's extensions the same as its own.
 *
 * No account and no server (free, works offline on the home network):
 *  - Settings › Sync on the TV shows a QR code: the TV's address on the home network, a port, a random 256-bit
 *    key and its name ([Code]). The phone reads it with its camera (or a picture, or the code pasted).
 *  - The phone then sends its extension list (repositories, extensions, on/off) and the extensions' own settings
 *    whenever they change ([State]). The message is sealed with AES-GCM under the shared key, so nobody else on
 *    the network can read it or send one; a number that only grows stops a recorded message being replayed.
 *  - The TV applies it ([plan]): adds the repositories, installs what it lacks, turns extensions on / off like
 *    the phone, removes the ones the phone removed (only ones the phone gave it: the TV's own stay) and copies
 *    the settings.
 */
object TvSync {
    const val PREFIX = "yumeiro-sync:1:"
    const val DEFAULT_PORT = 47391
    const val MAX_BODY = 4 * 1024 * 1024

    class Code(val host: String, val port: Int, val key: ByteArray, val name: String) {
        override fun equals(other: Any?) = other is Code && host == other.host && port == other.port && key.contentEquals(other.key) && name == other.name
        override fun hashCode() = host.hashCode() * 31 + port
    }

    fun newKey(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }
    fun b64(b: ByteArray): String = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    fun unb64(s: String): ByteArray? = runCatching { Base64.decode(s, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }.getOrNull()

    /** `yumeiro-sync:1:<host>:<port>:<key>:<name>` (IPv4 only, so the colons stay separators). */
    fun format(c: Code): String = PREFIX + c.host + ":" + c.port + ":" + b64(c.key) + ":" + URLEncoder.encode(c.name, "UTF-8")

    fun parse(text: String?): Code? {
        val t = text?.trim()?.takeIf { it.startsWith(PREFIX) } ?: return null
        val parts = t.removePrefix(PREFIX).split(':', limit = 4)
        if (parts.size < 3) return null
        val host = parts[0].takeIf { IPV4.matches(it) && it.split('.').all { n -> n.toInt() in 0..255 } } ?: return null
        val port = parts[1].toIntOrNull()?.takeIf { it in 1024..65535 } ?: return null
        val key = unb64(parts[2])?.takeIf { it.size == 32 } ?: return null
        val name = parts.getOrNull(3)?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }?.take(60)?.ifBlank { null } ?: "TV"
        return Code(host, port, key, name)
    }
    private val IPV4 = Regex("""\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}""")

    // region sealing

    fun seal(key: ByteArray, plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return iv + c.doFinal(plain)
    }

    /** Null when the key is wrong or the message was changed. */
    fun open(key: ByteArray, sealed: ByteArray): ByteArray? = runCatching {
        require(sealed.size > 12 + 16)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 0, 12))
        c.doFinal(sealed, 12, sealed.size - 12)
    }.getOrNull()

    // endregion

    // region what is sent

    data class Ext(val key: String, val repoUrl: String, val internalName: String, val name: String, val sourceUrl: String, val enabled: Boolean, val manual: Boolean)

    data class State(val seq: Long, val from: String, val repos: List<String>, val exts: List<Ext>, val settings: Map<String, String>)

    fun toJson(s: State): String = JSONObject()
        .put("v", 1).put("seq", s.seq).put("from", s.from)
        .put("repos", JSONArray(s.repos))
        .put("exts", JSONArray(s.exts.map { e ->
            JSONObject().put("key", e.key).put("repo", e.repoUrl).put("id", e.internalName).put("name", e.name)
                .put("src", e.sourceUrl).put("on", e.enabled).put("manual", e.manual)
        }))
        .put("settings", JSONObject(s.settings as Map<*, *>))
        .toString()

    fun fromJson(text: String): State? = runCatching {
        val o = JSONObject(text)
        require(o.optInt("v") == 1)
        val repos = o.optJSONArray("repos")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        val exts = o.optJSONArray("exts")?.let { a ->
            (0 until a.length()).map { i ->
                val e = a.getJSONObject(i)
                Ext(e.getString("key"), e.optString("repo"), e.optString("id"), e.optString("name"), e.optString("src"), e.optBoolean("on", true), e.optBoolean("manual"))
            }
        }.orEmpty()
        val settings = o.optJSONObject("settings")?.let { so -> so.keys().asSequence().associateWith { so.optString(it) } }.orEmpty()
        State(o.getLong("seq"), o.optString("from", "Phone"), repos, exts, settings)
    }.getOrNull()

    // endregion

    // region what the TV does with it (pure, unit tested)

    data class Plan(
        val addRepos: List<String>,
        val install: List<Ext>,
        val remove: List<String>,
        val setEnabled: Map<String, Boolean>,
        val settings: Map<String, String>,
    ) {
        val empty get() = addRepos.isEmpty() && install.isEmpty() && remove.isEmpty() && setEnabled.isEmpty() && settings.isEmpty()
    }

    /**
     * [installed]: the TV's extensions (key → on); [repos]: its repositories; [fromPhone]: the keys an earlier
     * sync installed (only those may be removed); [current]: the TV's extension settings now.
     */
    fun plan(s: State, installed: Map<String, Boolean>, repos: Collection<String>, fromPhone: Set<String>, current: Map<String, String>): Plan {
        val want = s.exts.associateBy { it.key }
        return Plan(
            addRepos = s.repos.filter { it.isNotBlank() && it !in repos }.distinct(),
            install = s.exts.filter { it.key !in installed },
            remove = fromPhone.filter { it in installed && it !in want }.sorted(),
            setEnabled = s.exts.filter { e -> installed[e.key]?.let { it != e.enabled } == true }.associate { it.key to it.enabled },
            settings = s.settings.filter { (k, v) -> current[k] != v },
        )
    }

    // endregion
}
