package dev.asfakul.yumeiro.online.web

/**
 * r73 item 50 (StreamLah #34): any source with a website can open that site in Yumeiro's own browser, from the source's
 * menu and from its "didn't load" notice, not only when Yumeiro has already diagnosed a browser check. Passing a
 * Cloudflare page (or anything else the site wants) there is recorded by [BrowserCheck.openSite]; the source then
 * reloads with that pass. Pure → unit tested.
 */
object OpenSite {
    /** The page to open for a source's [mainUrl] (a bare host gets https), or null when there is no real web address. */
    fun urlOf(mainUrl: String?): String? {
        val raw = mainUrl?.trim().orEmpty()
        if (raw.isEmpty() || raw.any { it.isWhitespace() }) return null
        val withScheme = when {
            raw.startsWith("https://", true) || raw.startsWith("http://", true) -> raw
            raw.contains("://") -> return null
            else -> "https://$raw"
        }
        val host = runCatching { java.net.URI(withScheme).host }.getOrNull()
        if (host.isNullOrBlank() || (!host.contains('.') && host != "localhost")) return null
        return withScheme.trimEnd('/') + "/"
    }
}
