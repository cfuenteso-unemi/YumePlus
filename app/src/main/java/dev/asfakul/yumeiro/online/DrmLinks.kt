/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import com.lagradost.cloudstream3.utils.DrmExtractorLink
import dev.asfakul.yumeiro.stream.DrmScheme

/**
 * Q1 (r52): CloudStream extensions hand DRM streams over as [DrmExtractorLink]. Yumeiro used to drop every one
 * ("protected source skipped") although Android opens two kinds with standard Media3 DRM, the same way CloudStream
 * and Yumeiro's own Live TV (M3U `#KODIPROP` license lines) do:
 *  - Widevine through the license server the link names (the server decides; Yumeiro only forwards the request),
 *  - ClearKey with the key the source itself publishes with the link.
 * Anything else (PlayReady, which Android phones don't ship, or a link with neither a license server nor a key)
 * stays skipped, now with its scheme named. Pure → unit-testable.
 */
@OptIn(kotlin.uuid.ExperimentalUuidApi::class)
object DrmLinks {
    private val HEX32 = Regex("^[0-9a-fA-F]{32}$")

    fun of(link: DrmExtractorLink): OnlineDrm? = of(
        uuid = runCatching { link.uuid.toString() }.getOrNull(),
        keys = Keys(link.kid, link.key, runCatching { link.kty }.getOrNull()),
        licenseUrl = link.licenseUrl,
        params = runCatching { link.keyRequestParameters.toMap() }.getOrDefault(emptyMap()),
    )

    /** The ClearKey fields of a link as the extension filled them (r53 item 7: [kty] is part of CloudStream's template). */
    internal data class Keys(val kid: String?, val key: String?, val kty: String? = null)

    internal fun of(uuid: String?, kid: String?, key: String?, licenseUrl: String?, params: Map<String, String>): OnlineDrm? =
        of(uuid, Keys(kid, key), licenseUrl, params)

    internal fun of(uuid: String?, keys: Keys, licenseUrl: String?, params: Map<String, String>): OnlineDrm? {
        val license = licenseUrl?.trim()?.takeIf { UrlFix.isHttp(it) }
        return when (uuid?.lowercase()) {
            CLEARKEY -> {
                val k = toHex(keys.kid); val v = toHex(keys.key)
                val pairs = if (k != null && v != null) "$k:$v" else packedPairs(keys.kty, keys.kid, keys.key)
                when {
                    pairs != null -> OnlineDrm(DrmScheme.CLEARKEY, clearKeys = pairs, keyRequestParameters = params)
                    license != null -> OnlineDrm(DrmScheme.CLEARKEY, licenseUrl = license, keyRequestParameters = params)
                    else -> null
                }
            }
            WIDEVINE -> license?.let { OnlineDrm(DrmScheme.WIDEVINE, licenseUrl = it, keyRequestParameters = params) }
            else -> null
        }
    }

    /**
     * r53 item 7 (Star Sports via JioTV Plus): CloudStream builds its ClearKey JSON by putting `kty`, `key` and `kid`
     * into `{"keys":[{"kty":"…","k":"…","kid":"…"}],"type":"temporary"}` as plain text. Extensions whose streams use
     * several keys (video and audio keyed separately) rely on that and pack extra entries into the fields, e.g.
     * key = `k1","kid":"id1"},{"kty":"oct","k":"k2`. Yumeiro read each field as one 16-byte value and skipped the
     * link. Here the same text is assembled and read as JSON; every valid pair is kept ("kid:key,kid:key" hex).
     * Null when the text isn't a key set or holds no valid pair.
     */
    internal fun packedPairs(kty: String?, kid: String?, key: String?): String? {
        val text = "{\"keys\":[{\"kty\":\"${kty ?: "oct"}\",\"k\":\"$key\",\"kid\":\"$kid\"}],\"type\":\"temporary\"}"
        val keys = if (kid.isNullOrBlank() || key.isNullOrBlank()) null
            else runCatching { org.json.JSONObject(text).optJSONArray("keys") }.getOrNull()
        val pairs = (0 until (keys?.length() ?: 0)).mapNotNull { i ->
            val o = keys?.optJSONObject(i) ?: return@mapNotNull null
            val k = toHex(o.optString("kid")); val v = toHex(o.optString("k"))
            if (k != null && v != null) "$k:$v" else null
        }.distinct()
        return pairs.takeIf { it.isNotEmpty() }?.joinToString(",")
    }

    fun schemeName(link: DrmExtractorLink): String = schemeName(runCatching { link.uuid.toString() }.getOrNull())

    internal fun schemeName(uuid: String?): String = when (uuid?.lowercase()) {
        CLEARKEY -> "ClearKey without a key"
        WIDEVINE -> "Widevine without a license server"
        PLAYREADY -> "PlayReady"
        else -> "unknown DRM"
    }

    /**
     * A 16-byte key id / key as 32 hex digits. CloudStream passes them as base64url (the JSON Web Key form); some
     * extensions pass hex. Null when it is neither.
     */
    internal fun toHex(v: String?): String? {
        val s = v?.trim().orEmpty()
        return when {
            s.isEmpty() -> null
            HEX32.matches(s) -> s.lowercase()
            // kotlin.io.encoding (not java.util.Base64, which needs API 26; the TV minSdk is 24).
            else -> runCatching {
                kotlin.io.encoding.Base64.UrlSafe.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT_OPTIONAL)
                    .decode(s.replace('+', '-').replace('/', '_').trimEnd('='))
            }.getOrNull()?.takeIf { it.size == 16 }?.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
    }

    // The standard DRM system ids (the same values as Media3's C.CLEARKEY_UUID / C.WIDEVINE_UUID / C.PLAYREADY_UUID).
    // CloudStream's own *_DRM_UUID constants are marked prerelease-only and must not be used against the stable API.
    private const val CLEARKEY = "e2719d58-a985-b3c9-781a-b030af78d30e"
    private const val WIDEVINE = "edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"
    private const val PLAYREADY = "9a04f079-9840-4286-ab92-e65be0885f95"
}
