/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sources

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Share
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.SourceHealthRules
import dev.asfakul.yumeiro.online.SourceStatusLog
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout

/** Result of one source check. */
data class Health(val ok: Boolean, val ms: Long, val detail: String)

/**
 * "Which sources work right now?" 22-Dec item 67: a summary (healthy / degraded / down), then every source grouped by
 * its repository (groups with problems first and open), then a source's detail: its last attempts with times and
 * errors, Retry now, Reset status, Turn off its extension and Notify me when it is down for a day. Attempts come from
 * the app's own searches and from these checks ([SourceStatusLog]); the share report stays for filing an issue.
 */
@Composable
fun SourceHealthScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { ExtensionManager.start(context); SourceStatusLog.init(context) }
    // Keyed on the engine: opened before the extensions finished loading, this used to stay
    // "No sources installed yet" for the whole visit.
    val engine by ExtensionManager.state.collectAsState()
    val apis = remember(engine.generation, engine.ready) { if (engine.ready) ExtensionManager.allProviders().sortedBy { it.name.lowercase() } else emptyList() }
    val results = remember { mutableStateMapOf<String, Health>() }
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(0) }
    val logTick by SourceStatusLog.changes.collectAsState()
    val brTick by dev.asfakul.yumeiro.diagnostics.Breakers.sources.changes.collectAsState()
    val summaries = remember(apis, logTick, brTick) { apis.associate { it.name to SourceStatusLog.summary(it.name, breakerOpen(it.name)) } }
    val groups = remember(apis, summaries) { groupsOf(apis, summaries) }
    val open = remember { mutableStateMapOf<String, Boolean>() }
    var detail by remember { mutableStateOf<String?>(null) }

    fun probe(api: MainAPI) = scope.launch {
        val h = checkSource(api)
        // 22-Dec item 71: a check is a probe: a working source closes its breaker, a failing one counts as a failure.
        if (h.ok) dev.asfakul.yumeiro.diagnostics.Breakers.sources.success(api.name) else dev.asfakul.yumeiro.diagnostics.Breakers.sources.failure(api.name)
        SourceStatusLog.record(api.name, h.ok, h.ms, if (h.ok) null else h.detail)
        results[api.name] = h
    }

    fun runAll() = scope.launch {
        running = true; done = 0; results.clear()
        val gate = Semaphore(4)
        apis.map { api -> async { gate.withPermit { probe(api).join(); done++ } } }.awaitAll()
        running = false
    }

    Column(Modifier.fillMaxSize()) {
        SubPageHeader(title = tr(R.string.source_status, "Source status"), onBack = onBack, subtitle = headline(apis.size, engine.ready, SourceHealthRules.totals(summaries.values))) {
            if (apis.isNotEmpty()) IconButton(onClick = { shareReport(context, apis, results, summaries) }) { Icon(Icons.Default.Share, stringResource(R.string.share_report), tint = TextSecondary) }
        }
        if (running) LinearProgressIndicator(progress = { if (apis.isEmpty()) 0f else done / apis.size.toFloat() }, color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
        LazyColumn(state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("source_health"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("hero") { StatusHero(SourceHealthRules.totals(summaries.values)) }
            item("run") { RunRow(running, apis.isNotEmpty(), results.isEmpty(), ::runAll) }
            if (apis.isEmpty() && engine.ready) item("empty") {
                dev.asfakul.yumeiro.ui.components.StateMessage(
                    icon = Icons.Default.Extension,
                    title = tr(R.string.nothing_to_check_yet, "Nothing to check yet"),
                    message = tr(R.string.install_a_yumix_source_from_videos, "Install a Yumix source from Videos, then come back to see which ones work on your network."),
                    modifier = Modifier.padding(top = 24.dp),
                    testTag = "source_status_empty",
                )
            }
            groups.forEachIndexed { gi, g ->
                val isOpen = open[g.repo] ?: (gi == 0 || g.problems > 0 || groups.size <= 2)
                item("g_${g.repo}") {
                    dev.asfakul.yumeiro.ui.components.SpaceGroupHeader(
                        dev.asfakul.yumeiro.ui.components.SpaceGroup(g.repo, g.apis.size, hint = groupHint(g), kana = "源"), isOpen, "ss_group_$gi",
                    ) { open[g.repo] = !isOpen }
                }
                if (isOpen) items(g.apis, key = { it.name }) { a ->
                    SourceRow(a, SourceRowState(summaries[a.name], results[a.name], detail == a.name), onToggle = { detail = if (detail == a.name) null else a.name }, actions = SourceActions(
                        onRetry = { probe(a) },
                        onReset = {
                            SourceStatusLog.reset(a.name); dev.asfakul.yumeiro.diagnostics.Breakers.sources.reset(a.name)
                            dev.asfakul.yumeiro.online.ExtensionSpeed.forgive(a.name); results.remove(a.name)
                        },
                        onDisable = ExtensionManager.extensionOf(a)?.let { ext -> { scope.launch { ExtensionManager.setEnabled(context, ext.key, false) }; Unit } },
                    ))
                }
            }
        }
    }
}

private fun breakerOpen(name: String): Boolean =
    dev.asfakul.yumeiro.diagnostics.Breakers.sources.snapshot(name).state == dev.asfakul.yumeiro.diagnostics.CircuitBreaker.State.OPEN

/** One repository's sources, and how many of them are degraded or down. */
internal class SourceGroup(val repo: String, val apis: List<MainAPI>, val problems: Int, val down: Int)

/** Groups by repository; groups with problems first, then by name. Sources without a repository go to "Other". */
private fun groupsOf(apis: List<MainAPI>, s: Map<String, SourceStatusLog.Summary>): List<SourceGroup> {
    val other = tr(R.string.ss_other_repo, "Other sources")
    return apis.groupBy { runCatching { dev.asfakul.yumeiro.online.ExtensionLabels.repoOf(it) }.getOrNull() ?: other }.map { (repo, list) ->
        val sorted = list.sortedWith(compareBy<MainAPI> { healthRank(s[it.name]?.health) }.thenBy { it.name.lowercase() })
        SourceGroup(repo, sorted, list.count { s[it.name]?.health.let { h -> h == SourceStatusLog.Health.DEGRADED || h == SourceStatusLog.Health.DOWN } },
            list.count { s[it.name]?.health == SourceStatusLog.Health.DOWN })
    }.sortedWith(compareByDescending<SourceGroup> { it.problems }.thenBy { it.repo.lowercase() })
}

internal fun healthRank(h: SourceStatusLog.Health?): Int = when (h) {
    SourceStatusLog.Health.DOWN -> 0
    SourceStatusLog.Health.DEGRADED -> 1
    SourceStatusLog.Health.HEALTHY -> 2
    else -> 3
}

private fun groupHint(g: SourceGroup): String = when {
    g.down > 0 -> tr(R.string.ss_group_down, "%1\$d down, %2\$d with problems", g.down, g.problems)
    g.problems > 0 -> tr(R.string.ss_group_problems, "%1\$d with problems", g.problems)
    else -> tr(R.string.ss_group_ok, "No problems seen")
}

private fun headline(n: Int, ready: Boolean, t: SourceStatusLog.Totals): String = when {
    n == 0 -> if (ready) tr(R.string.no_sources_installed_yet, "No sources installed yet") else tr(R.string.loading_sources, "Loading sources…")
    else -> tr(R.string.ss_headline, "%1\$d sources: %2\$d healthy, %3\$d degraded, %4\$d down", n, t.healthy, t.degraded, t.down)
}

/** Loads a source's home page (or a search for sources without one), bounded to 25 s, off the main thread. */
private suspend fun checkSource(api: MainAPI): Health {
    val t0 = System.currentTimeMillis()
    return runCatching {
        // Extension code does blocking network calls; never on the main thread.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { withTimeout(25_000) {
            if (api.hasMainPage) {
                val rows = OnlineRepository.home(api, force = true)
                val n = rows.sumOf { it.items.size }
                if (n > 0) Health(true, System.currentTimeMillis() - t0, tr(R.string.titles_on_home, "%1\$s titles on home", n)) else Health(false, System.currentTimeMillis() - t0, dev.asfakul.yumeiro.online.EmptyHome.probe(api, dev.asfakul.yumeiro.network.NetworkClient.get()).message) // B-32
            } else {
                val r = dev.asfakul.yumeiro.online.ExtensionCall.bounded(25_000) { api.search("the", 1) }?.items.orEmpty()
                if (r.isNotEmpty()) Health(true, System.currentTimeMillis() - t0, "${r.size} search results") else Health(false, System.currentTimeMillis() - t0, tr(R.string.search_returned_nothing, "Search returned nothing"))
            }
        } }
    }.getOrElse {
        if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it
        Health(false, System.currentTimeMillis() - t0, OnlineErrors.friendly(it))
    }
}

private fun shareReport(context: android.content.Context, apis: List<MainAPI>, results: Map<String, Health>, s: Map<String, SourceStatusLog.Summary>) {
    val text = buildString {
        appendLine(tr(R.string.yumeiro_source_status, "YumePlus source status — ") + java.text.DateFormat.getDateTimeInstance().format(java.util.Date()))
        appendLine()
        appendLine(tr(R.string.source_type_status_time_details, "| Source | Type | Status | Time | Details |"))
        appendLine("|---|---|---|---|---|")
        apis.forEach { a ->
            val h = results[a.name]
            val sum = s[a.name]
            val status = when { h != null -> if (h.ok) "working" else "failing"; sum != null -> sum.health.name.lowercase(); else -> "not checked" }
            appendLine("| ${a.name} | ${SourceHub.ecosystemOf(a).label} | $status | ${h?.ms?.let { "$it ms" } ?: sum?.avgMs?.takeIf { it > 0 }?.let { "$it ms" } ?: ""} | ${h?.detail.orEmpty().replace("|", "/")} |")
        }
    }
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share status").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** 22-Dec item 71 F: "Paused, next try in 25 s" / "Trying again" / "20% failed"; null when nothing failed. */
@Composable
internal fun breakerText(b: dev.asfakul.yumeiro.diagnostics.CircuitBreaker.Snapshot): String? = when {
    b.state == dev.asfakul.yumeiro.diagnostics.CircuitBreaker.State.OPEN ->
        tr(R.string.breaker_paused, "Paused after failures, next try in %1\$d s", ((b.retryInMs + 999) / 1000).toInt())
    b.state == dev.asfakul.yumeiro.diagnostics.CircuitBreaker.State.HALF_OPEN -> tr(R.string.breaker_probing, "Trying again")
    b.failed > 0 -> tr(R.string.breaker_failed_share, "%1\$d%% failed recently", (b.failureRate * 100).toInt())
    else -> null
}
