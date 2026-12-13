/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.update

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import dev.asfakul.yumeiro.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R28 item 36: Stable and Beta are one app (dev.asfakul.yumeiro). The "Beta updates" switch (off by default) decides
 * whether Beta pre-releases are offered; the old separate Beta app's files and the bridge files are never picked by
 * the one app; one versionCode line keeps Betas of a version below its Stable. Replaces Group I's BetaChannelTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateChannelTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @After fun reset() { UpdateConfig.betaUpdates = false }

    private fun asset(name: String, id: Int) = JSONObject().put("name", name).put("id", id).put("size", 100)
        .put("url", "https://api.github.com/repos/siamform/yumeiro/releases/assets/$id")
        .put("browser_download_url", "https://github.com/siamform/yumeiro/releases/download/t/$name")
        .put("digest", "sha256:" + "a".repeat(64))

    /** [style]: "unified" (Yumeiro-v…), "legacy" (old separate Beta: Yumeiro-Beta-v…), "both" (unified + bridge). */
    private fun release(tag: String, code: Long?, pre: Boolean = tag.startsWith("beta-"), draft: Boolean = false, style: String = "unified"): JSONObject {
        val v = tag.removePrefix("beta-").removePrefix("v")
        val a = JSONArray()
        if (style == "legacy") { a.put(asset("Yumeiro-Beta-v$v.apk", 1)); a.put(asset("Yumeiro-Beta-TV-v$v.tv.apk", 2)) }
        else {
            a.put(asset(if (pre) "Yumeiro-v$v.apk" else "release-Yumeiro-v$v.apk", 3)); a.put(asset("Yumeiro-TV-v$v.tv.apk", 4))
            if (style == "both") { a.put(asset("release-Yumeiro-Beta-bridge-v$v.apk", 5)); a.put(asset("release-Yumeiro-Beta-TV-bridge-v$v.tv.apk", 6)) }
        }
        return JSONObject().put("tag_name", tag).put("draft", draft).put("prerelease", pre).put("name", "Yumeiro $tag")
            .put("body", "notes" + (code?.let { "\n<!-- versionCode: $it -->" } ?: "")).put("assets", a)
    }

    private fun pick(list: JSONArray, beta: Boolean, tv: Boolean = false, bridge: Boolean = false) =
        JSONObject(GitHubReleaseClient.pickRelease(list.toString(), includeBeta = beta, tv = tv, bridge = bridge)).getString("tag_name")

    @Test fun `one app id for both channels and Beta updates start off`() {
        assertEquals("dev.asfakul.yumeiro.forkbycarl.debug", BuildConfig.APPLICATION_ID)
        assertFalse(BuildConfig.LEGACY_BETA_BRIDGE)
        assertEquals("dev.asfakul.yumeiro.beta.debug", BuildConfig.LEGACY_BETA_PACKAGE)
        ctx.getSharedPreferences("mt_updater", Context.MODE_PRIVATE).edit().clear().commit()
        assertFalse(UpdatePreferences(ctx).betaUpdates)
        assertFalse(UpdateConfig.isBeta)
        assertTrue(UpdateConfig.latestReleaseApi, UpdateConfig.latestReleaseApi.endsWith("/repos/${UpdateConfig.owner}/${UpdateConfig.repo}/releases/latest"))
        UpdateConfig.betaUpdates = true
        assertTrue(UpdateConfig.latestReleaseApi, UpdateConfig.latestReleaseApi.endsWith("/repos/${UpdateConfig.owner}/${UpdateConfig.repo}/releases?per_page=40"))
    }

    @Test fun `only upstream builds use the hosted update manifest`() {
        assertTrue(UpdateConfig.usesOfficialUpdateManifest("siamform", "yumeiro"))
        assertTrue(UpdateConfig.usesOfficialUpdateManifest("SIAMFORM", "YUMEIRO"))
        assertFalse(UpdateConfig.usesOfficialUpdateManifest("cfuenteso-unemi", "yumeirofork"))
        assertTrue(UpdateConfig.isConfiguredReleaseAsset(
            "https://github.com/cfuenteso-unemi/yumeirofork/releases/download/v1/update.apk",
        ))
        assertFalse(UpdateConfig.isConfiguredReleaseAsset(
            "https://github.com/siamform/yumeiro/releases/download/v1/update.apk",
        ))
    }

    @Test fun `the switch is saved and is never part of a backup`() {
        UpdatePreferences(ctx).betaUpdates = true
        assertTrue(UpdatePreferences(ctx).betaUpdates)
        assertFalse(dev.asfakul.yumeiro.backup.Backup.prefIncluded("mt_updater"))
        UpdatePreferences(ctx).betaUpdates = false
    }

    @Test fun `versionCode line - Betas of a version are below its Stable and above the Stable before`() {
        // app/build.gradle.kts effectiveVersionCode and release-beta.yml: Stable N -> N*10000+9000, Beta run r -> N*10000+r.
        fun stable(n: Int) = n * 10_000L + 9_000
        fun beta(n: Int, run: Int) = n * 10_000L + run
        assertTrue(beta(23, 8999) < stable(23))
        assertTrue(stable(22) < beta(23, 1))
        assertTrue(stable(23) < beta(24, 1))
        // The installed old Stable 2.3.0 (versionCode 22) and the old Beta app (230004) both sit below the new line.
        assertTrue(22L < stable(23)); assertTrue(230_004L < stable(23))
        // This build sits on the line: a normal build (version.properties VERSION_CODE=N) in the Stable slot, a Beta
        // release build (release-beta.yml writes N*10000+run and a "-beta.<run>" name) in a Beta slot below it.
        // The run number is the digits right after "-beta."; build types add a suffix ("2.4.0-beta.7-debug").
        fun betaRun(name: String): Int? =
            if ("-beta." in name) name.substringAfterLast("-beta.").takeWhile { it.isDigit() }.toIntOrNull() else null
        assertEquals(7, betaRun("2.4.0-beta.7-debug")); assertEquals(7, betaRun("2.4.0-beta.7"))
        assertEquals(123, betaRun("2.4.0-beta.123-preview")); assertEquals(null, betaRun("2.4.0-debug"))
        val slot = BuildConfig.VERSION_CODE % 10_000
        val run = betaRun(BuildConfig.VERSION_NAME)
        if (run != null) {
            assertTrue("Beta slot $slot", slot in 1 until 9_000)
            assertEquals(run, slot)
        } else {
            assertEquals(9_000, slot)
        }
    }

    @Test fun `Beta off - only Stable, never a beta tag`() {
        val list = JSONArray()
            .put(release("beta-v2.4.0-beta.9", 230009))
            .put(release("v2.3.0", 229000))
        assertEquals("v2.3.0", pick(list, beta = false))
        try { pick(JSONArray().put(release("beta-v2.4.0-beta.9", 230009)), beta = false); fail("a Beta was offered with Beta updates off") }
        catch (e: GitHubReleaseClient.UpdateCheckException) { assertEquals("No Stable release was found.", e.message) }
    }

    @Test fun `Beta on - highest versionCode of Stable and Beta wins, drafts skipped`() {
        val list = JSONArray()
            .put(release("beta-v2.5.0-beta.12", 240012, draft = true))
            .put(release("beta-v2.4.0-beta.11", 230011))
            .put(release("v2.3.0", 229000))
        assertEquals("beta-v2.4.0-beta.11", pick(list, beta = true))
        // Stable 2.4.0 published after its Betas: it is newer, so Beta users move to it (no downgrade).
        val withStable = JSONArray().put(release("v2.4.0", 239000)).put(release("beta-v2.4.0-beta.11", 230011))
        assertEquals("v2.4.0", pick(withStable, beta = true))
    }

    @Test fun `old separate Beta app releases are never offered to the one app`() {
        val list = JSONArray()
            .put(release("beta-v2.4.0-beta.4", 230004, style = "legacy"))
            .put(release("v2.3.0", 229000))
        assertEquals("v2.3.0", pick(list, beta = true))
        assertEquals("v2.3.0", pick(list, beta = true, tv = true))
    }

    @Test fun `bridge files go only to the bridge build, unified files only to the one app`() {
        val r = release("beta-v2.4.0-beta.12", 230012, style = "both")
        val one = GitHubReleaseClient.parseRelease(r.toString(), UpdateSource.PUBLIC, abis = emptyList(), tv = false, bridge = false)
        assertEquals("Yumeiro-v2.4.0-beta.12.apk", one.asset.name)
        val oneTv = GitHubReleaseClient.parseRelease(r.toString(), UpdateSource.PUBLIC, abis = emptyList(), tv = true, bridge = false)
        assertEquals("Yumeiro-TV-v2.4.0-beta.12.tv.apk", oneTv.asset.name)
        val br = GitHubReleaseClient.parseRelease(r.toString(), UpdateSource.PUBLIC, abis = emptyList(), tv = false, bridge = true)
        assertEquals("release-Yumeiro-Beta-bridge-v2.4.0-beta.12.apk", br.asset.name)
        val brTv = GitHubReleaseClient.parseRelease(r.toString(), UpdateSource.PUBLIC, abis = emptyList(), tv = true, bridge = true)
        assertEquals("release-Yumeiro-Beta-TV-bridge-v2.4.0-beta.12.tv.apk", brTv.asset.name)
        assertEquals(230012L, one.versionCode)
        assertEquals("2.4.0-beta.12", one.versionName)
        // A release made only for the old app (legacy files) has nothing for the bridge either: it skips to the next.
        val list = JSONArray().put(release("beta-v2.4.0-beta.4", 230004, style = "legacy")).put(r)
        assertEquals("beta-v2.4.0-beta.12", pick(list, beta = true, bridge = true))
    }

    @Test fun `the old separate Beta app's updater still takes the bridge file`() {
        // Its updater (Group I, beta.4) takes the first .apk and then any "release-" file; prove the bridge one wins.
        val r = release("beta-v2.4.0-beta.12", 230012, style = "both")
        val assets = r.getJSONArray("assets")
        var best: String? = null
        for (i in 0 until assets.length()) {
            val n = assets.getJSONObject(i).getString("name")
            if (!n.endsWith(".apk") || n.endsWith(".tv.apk")) continue
            if (best == null || n.startsWith("release-")) best = n
        }
        assertEquals("release-Yumeiro-Beta-bridge-v2.4.0-beta.12.apk", best)
    }

    @Test fun `assetFits keeps the two app ids apart`() {
        assertTrue(GitHubReleaseClient.assetFits("release-Yumeiro-v2.4.0.apk", bridge = false))
        assertTrue(GitHubReleaseClient.assetFits("Yumeiro-TV-v2.4.0-arm64-v8a.tv.apk", bridge = false))
        assertFalse(GitHubReleaseClient.assetFits("Yumeiro-Beta-v2.4.0-beta.4.apk", bridge = false))
        assertFalse(GitHubReleaseClient.assetFits("release-Yumeiro-Beta-bridge-v2.4.0-beta.12.apk", bridge = false))
        assertTrue(GitHubReleaseClient.assetFits("release-Yumeiro-Beta-bridge-v2.4.0-beta.12.apk", bridge = true))
        assertFalse(GitHubReleaseClient.assetFits("Yumeiro-v2.4.0-beta.12.apk", bridge = true))
    }

    @Test fun `no old Beta app installed means no migration card`() {
        assertEquals(LegacyBetaMigration.Stage.NONE, LegacyBetaMigration.stage(ctx))
    }
}
