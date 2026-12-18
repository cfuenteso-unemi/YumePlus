/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.CommonActivity
import dev.asfakul.yumeiro.online.BackgroundLoad
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r54 Q18 / CNC Verse (sweep 50028293996): SKTech, PlayZ TV, Sportzx, PlayFy and Subscription Manager from CNC Verse
 * failed to install with "can't run in this app: not a CloudStream extension". They cast the context of their load to
 * an activity (CloudStream always loads plugins from its activity); with no screen Yumeiro passed the application
 * context. A background job that starts the process does the same, so a user's CNC Verse sources broke until restart.
 * Real CNC Verse files from its repository; needs network.
 */
@RunWith(AndroidJUnit4::class)
class R54ActivityContextPluginDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR54Ctx", s)
    private val base = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/"
    private val keys = ArrayList<String>()

    @After fun tearDown() {
        BackgroundLoad.testBackground = null
        BackgroundLoad.testSettled = null
        keys.forEach { k -> runCatching { runBlocking { ExtensionManager.uninstall(ctx, k) } } }
    }

    @Test fun pluginThatNeedsTheActivityInstallsWithoutAScreenAndLoadsWithOne() = runBlocking {
        BackgroundLoad.testBackground = false
        BackgroundLoad.testSettled = true
        CommonActivity.setActivityInstance(null)
        ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
        val names = listOf("SubscriptionManager", "SKTechProvider")
        for (n in names) {
            val r = runCatching { ExtensionManager.installFromUrl(ctx, "$base$n.cs3", ExtensionReview.Mode.AUTO) }
            log("R54_CTX install $n without a screen: ${r.exceptionOrNull()?.message ?: "ok"}")
            assertTrue("$n installs without a screen: ${r.exceptionOrNull()?.message}", r.isSuccess)
            keys += r.getOrThrow().key
        }
        val sc = ActivityScenario.launch(MainActivity::class.java)
        try {
            val t0 = System.currentTimeMillis()
            fun loaded() = keys.all { ExtensionManager.state.value.runtime[it]?.loaded == true }
            while (!loaded() && System.currentTimeMillis() - t0 < 60_000) {
                ExtensionManager.loadWaiting(ctx)
                Thread.sleep(500)
            }
            val info = keys.map { ExtensionManager.state.value.runtime[it] }
            log("R54_CTX with a screen after ${System.currentTimeMillis() - t0} ms: $info")
            assertTrue("both load once the app has a screen: $info", loaded())
            val sk = APIHolder.allProviders.filter { ExtensionManager.extensionOf(it)?.key == keys[1] }.map { it.name }
            log("R54_CTX SKTech providers $sk")
            assertTrue("SKTech registers its sources: $sk", sk.isNotEmpty())
        } finally { sc.close() }
    }
}
