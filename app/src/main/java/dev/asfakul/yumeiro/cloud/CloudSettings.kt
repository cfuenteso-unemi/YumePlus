/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import android.content.Context
import android.content.SharedPreferences
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.SecretBox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r53 item 27 (12): YTG Cloud settings of the open profile. Encryption: [Encrypt.OFF] (Telegram's own storage only),
 * [Encrypt.STANDARD] (TDENC2 with a passphrase kept on this phone, sealed by the Android Keystore, so nothing asks)
 * and [Encrypt.ASK] (TDENC2, the passphrase is asked each time and never stored). See D53-16.
 */
object CloudSettings {
    enum class Encrypt { OFF, STANDARD, ASK }

    const val SAVED = 0L
    val CHUNK_CHOICES = listOf(1, 2, 4, 6, 8)

    data class State(
        /** [SAVED] = Saved Messages, else a channel's chat id. */
        val destination: Long = SAVED,
        val destinationName: String = "",
        /** The account slot the channel belongs to (a channel of one account means nothing to another). */
        val destinationAccount: String = "",
        val template: String = CloudNaming.DEFAULT,
        val chunks: Int = 4,
        val encrypt: Encrypt = Encrypt.OFF,
        val hasPassphrase: Boolean = false,
        /** r55: the folder the download popup starts on ("" = Main). */
        val folder: String = "",
        /** r55: what {Custom} in the template becomes. */
        val custom: String = "",
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    @Volatile private var prefs: SharedPreferences? = null

    @Volatile private var prefsName: String? = null
    /** r55: passphrases live in their own file, which the in-app Backup leaves out (Backup.excludedPrefPrefixes). */
    @Volatile private var secret: SharedPreferences? = null
    const val SECRET_PREFS = "ytg_cloud_secret"

    @Synchronized
    fun init(context: Context) {
        val name = Profiles.prefsName(context, "ytg_cloud")
        if (prefs != null && prefsName == name) return
        val p = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
        val sec = context.applicationContext.getSharedPreferences(Profiles.prefsName(context, SECRET_PREFS), Context.MODE_PRIVATE)
        moveSecrets(p, sec)
        prefs = p; prefsName = name; secret = sec
        _state.value = State(
            destination = p.getLong("destination", SAVED),
            destinationName = p.getString("destination_name", "").orEmpty(),
            destinationAccount = p.getString("destination_account", "").orEmpty(),
            template = p.getString("template", null)?.takeIf { it.isNotBlank() } ?: CloudNaming.DEFAULT,
            chunks = p.getInt("chunks", 4).takeIf { it in CHUNK_CHOICES } ?: 4,
            encrypt = runCatching { Encrypt.valueOf(p.getString("encrypt", "OFF").orEmpty()) }.getOrDefault(Encrypt.OFF),
            hasPassphrase = sec.contains("pass"),
            folder = p.getString("folder", "").orEmpty(),
            custom = p.getString("custom", "").orEmpty(),
        )
    }

    /** r54 kept the sealed passphrases next to the settings (so in a Backup zip); they move once. */
    private fun moveSecrets(from: SharedPreferences, to: SharedPreferences) {
        val keys = from.all.keys.filter { it == "pass" || it.startsWith("job_pass_") }
        if (keys.isEmpty()) return
        val w = to.edit()
        keys.forEach { k -> from.getString(k, null)?.let { w.putString(k, it) } }
        w.commit()
        from.edit().apply { keys.forEach { remove(it) } }.commit()
    }

    private fun edit(change: State.() -> State, write: SharedPreferences.Editor.() -> Unit) {
        _state.value = _state.value.change()
        prefs?.edit()?.apply(write)?.apply()
    }

    /** [slot] is the Telegram account slot id that owns the channel (TgAccountSlots), not a credential. */
    fun setDestination(chatId: Long, name: String, slot: String = "") =
        edit({ copy(destination = chatId, destinationName = name, destinationAccount = slot) }) { putLong("destination", chatId); putString("destination_name", name); putString("destination_account", slot) }

    /** Where new uploads go for the default account [active]: the chosen channel when it is that account's, else Saved Messages. Pure. */
    fun destinationFor(s: State, active: String): Long = if (s.destination != SAVED && s.destinationAccount == active) s.destination else SAVED
    /** The file name [template], the text for {Custom} and the popup's default [folder] ("" = Main); null = unchanged. */
    fun setNaming(template: String? = null, custom: String? = null, folder: String? = null) = edit({
        copy(template = template?.ifBlank { CloudNaming.DEFAULT } ?: this.template, custom = custom ?: this.custom, folder = folder ?: this.folder)
    }) { template?.let { putString("template", it) }; custom?.let { putString("custom", it) }; folder?.let { putString("folder", it) } }
    fun setChunks(n: Int) { if (n in CHUNK_CHOICES) edit({ copy(chunks = n) }) { putInt("chunks", n) } }
    fun setEncrypt(e: Encrypt) {
        edit({ copy(encrypt = e, hasPassphrase = hasPassphrase && e == Encrypt.STANDARD) }) { putString("encrypt", e.name) }
        if (e != Encrypt.STANDARD) secret?.edit()?.remove("pass")?.apply()
    }

    /** STANDARD: keeps [passphrase] sealed by the Keystore. False when this phone can't seal it. */
    fun rememberPassphrase(passphrase: String): Boolean {
        val sealed = SecretBox.seal(passphrase) ?: return false
        secret?.edit()?.putString("pass", sealed)?.apply()
        edit({ copy(hasPassphrase = true) }) {}
        return true
    }

    /** For [CloudJobs]' per-upload passphrases (the secret file, never in a backup). */
    internal val secretPrefs: SharedPreferences? get() = secret

    fun savedPassphrase(): CharArray? = secret?.getString("pass", null)?.let(SecretBox::open)?.toCharArray()
}
