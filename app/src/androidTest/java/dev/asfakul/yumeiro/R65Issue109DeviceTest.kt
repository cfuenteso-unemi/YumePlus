/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.ui.screens.online.HuePage
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Issue #109 item 3: on an extension's page, pick a section tab ("Series"), open a title, come back: the same tab and scroll position are
 * still chosen (it fell back to "Everything"). The page leaves composition while the title is open and comes back
 * through a SaveableStateHolder, as it does in the app's pager. Log tag YuR65i109; "R65_109_3 PASS".
 */
@RunWith(AndroidJUnit4::class)
class R65Issue109DeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createComposeRule()
    private fun log(s: String) = Log.i("YuR65i109", s)

    private class Site : MainAPI() {
        override var name = "Yu 109 Site"
        override var mainUrl = "https://yu-109-site.invalid"
        override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)
        override val hasMainPage = true
        override val mainPage = mainPageOf("$mainUrl/movies" to "Movies", "$mainUrl/series" to "Series")
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse =
            newHomePageResponse(request.name, (1..40).map { i -> newMovieSearchResponse("${request.name} #$i", "${request.data}/$i", TvType.Movie) }, hasNext = false)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("Yu", url, TvType.Movie, url)
    }

    @Test fun chosenSectionStaysAfterOpeningATitle() {
        val api = Site()
        OnlineRepository.clearCaches()
        val rows = runBlocking { OnlineRepository.home(api, force = true) }
        assertTrue("two sections: ${rows.map { it.title }}", rows.count { it.items.isNotEmpty() } == 2)
        val series = rows.indexOfFirst { it.title == "Series" }
        var open by mutableStateOf<String?>(null)
        rule.setContent {
            MTPlayerTheme {
                val holder = rememberSaveableStateHolder()
                Box(Modifier.fillMaxSize()) {
                    val t = open
                    if (t == null) holder.SaveableStateProvider("hue") {
                        HuePage(name = api.name, api = api, rows = rows, loading = false, error = null, listState = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("online_home:" + api.name),
                            strip = {}, onSearch = {}, onRetry = {}, openItem = { open = it.name }, openInfo = { open = it.name }, onOpenRow = {})
                    } else Text("details of $t")
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("hue_tab_$series", true).performClick(); rule.waitForIdle()
        rule.onNodeWithTag("hue_tab_$series", true).assertIsSelected()
        // Scroll well down the section, open a title there, come back: same section, same place in the list.
        rule.onNodeWithTag("online_home_list").performScrollToNode(hasText("Series #30")); rule.waitForIdle()
        rule.onNodeWithText("Series #30", useUnmergedTree = true).performClick(); rule.waitForIdle()
        rule.onNodeWithText("details of Series #30").assertExists()
        open = null; rule.waitForIdle()
        FirstRun.shot("r65_109_3_back")
        rule.onNodeWithText("Series #30", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("online_home_list").performScrollToNode(hasTestTag("hue_tabs")); rule.waitForIdle()
        rule.onNodeWithTag("hue_tab_$series", true).assertIsSelected()
        rule.onNodeWithTag("hue_tab_all", true).assertIsNotSelected()
        log("R65_109_3 PASS")
    }
}
