/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val LOGO_PREFS = "provider_logos"
private const val KEY_SHOW = "show"
private const val OVERRIDE_PREFIX = "o:"

/** Pure: a logo address the user may type (http or https with a host), trimmed; null when it isn't one. */
fun cleanLogoUrl(raw: String?): String? {
    val u = raw?.trim().orEmpty()
    if (!(u.startsWith("http://") || u.startsWith("https://"))) return null
    return u.takeIf { LogoUrls.hostOf(it) != null }
}

/**
 * 22-Dec item 68 D: Settings > Look & feel > Provider logos. "Show provider logos" (on by default; off shows the
 * plain glyph everywhere a provider is named), a manual logo address per provider (first in the fallback chain), and
 * Clear logo cache. Kept per profile (`provider_logos` is in Profiles.SCOPED_PREFS, so it is also in backups).
 */
object ProviderLogoSettings {
    private val _show = MutableStateFlow(true)
    val show: StateFlow<Boolean> = _show.asStateFlow()
    private val _overrides = MutableStateFlow<Map<String, String>>(emptyMap())
    val overrides: StateFlow<Map<String, String>> = _overrides.asStateFlow()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(
        dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, LOGO_PREFS), Context.MODE_PRIVATE,
    )

    fun load(c: Context) {
        val p = runCatching { prefs(c) }.getOrNull() ?: return
        _show.value = p.getBoolean(KEY_SHOW, true)
        _overrides.value = p.all.mapNotNull { (k, v) ->
            if (k.startsWith(OVERRIDE_PREFIX) && v is String) k.removePrefix(OVERRIDE_PREFIX) to v else null
        }.toMap()
    }

    fun setShow(c: Context, on: Boolean) {
        _show.value = on
        prefs(c).edit().putBoolean(KEY_SHOW, on).apply()
    }

    /** The user's own logo for [provider], or null. */
    fun overrideFor(provider: String): String? = _overrides.value[provider]

    /** Sets (a valid address) or clears (null / blank / invalid) the logo for [provider]. Returns whether it was set. */
    fun setOverride(c: Context, provider: String, url: String?): Boolean {
        if (provider.isBlank()) return false
        val clean = cleanLogoUrl(url)
        val e = prefs(c).edit()
        if (clean == null) e.remove(OVERRIDE_PREFIX + provider) else e.putString(OVERRIDE_PREFIX + provider, clean)
        e.apply()
        _overrides.value = if (clean == null) _overrides.value - provider else _overrides.value + (provider to clean)
        return clean != null
    }

    /** Forgets every downloaded provider logo (memory and disk); the next screen fetches them again. */
    fun clearCache(c: Context): Int {
        val urls = dev.asfakul.yumeiro.ui.screens.online.ExtensionLogos.knownUrls() + _overrides.value.values
        dev.asfakul.yumeiro.ui.screens.online.ExtensionLogos.forget()
        val loader = coil.Coil.imageLoader(c.applicationContext)
        urls.forEach { u ->
            runCatching { loader.memoryCache?.keys?.filter { it.key == u }?.forEach { k -> loader.memoryCache?.remove(k) } }
            runCatching { loader.diskCache?.remove(u) }
        }
        return urls.size
    }
}
