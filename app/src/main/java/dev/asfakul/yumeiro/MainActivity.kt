/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.graphics.toArgb
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.player.PipController
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRepository
import dev.asfakul.yumeiro.ui.screens.MTPlayerApp
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.theme.rememberMtPalette
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import dev.asfakul.yumeiro.update.UpdateManager
import dev.asfakul.yumeiro.update.UpdateNotifier

/**
 * Extends CloudStream's compatible MainActivity (an AppCompatActivity) so extensions can show their
 * own dialogs and settings screens from the current activity.
 */
class MainActivity : com.lagradost.cloudstream3.MainActivity() {
    /**
     * ADR-014: when extension code asks for the window manager (it is about to build a dialog or a
     * pop-up), the window it opens next is checked against the extension pop-up policy. The
     * manager itself is never wrapped (the framework casts it). The stack is only read while an
     * extension is loaded.
     */
    override fun getSystemService(name: String): Any? {
        val service = super.getSystemService(name)
        if (name == WINDOW_SERVICE && service is android.view.WindowManager) {
            dev.asfakul.yumeiro.online.ExtensionWindowWatch.onWindowServiceRequested(service)
        }
        return service
    }

    /** F12: compact text app-wide (every window this activity opens), see [dev.asfakul.yumeiro.ui.theme.UiScale]. */
    override fun attachBaseContext(newBase: android.content.Context) {
        // F2: the picked language first, then F12's compact text scale on top of it.
        super.attachBaseContext(dev.asfakul.yumeiro.ui.theme.UiScale.wrap(dev.asfakul.yumeiro.l10n.AppLanguage.wrap(newBase)))
    }

    // r41 item 61: rotation, multi-window and display changes re-read the screen's refresh rates.
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        dev.asfakul.yumeiro.ui.motion.FluidMotion.refresh(this)
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        dev.asfakul.yumeiro.ui.motion.FluidMotion.refresh(this)
    }

    override fun onDestroy() {
        dev.asfakul.yumeiro.ui.motion.FluidMotion.detach(this)
        dev.asfakul.yumeiro.online.ExtensionPopups.clear()
        dev.asfakul.yumeiro.ui.components.ScrollMemory.onHostDestroyed() // r52 LEAK-SCROLL-1
        // r44 N9: leaving the app deletes the Telegram videos it streamed (not a rotation or a theme change).
        if (isFinishing && !isChangingConfigurations) dev.asfakul.yumeiro.online.telegram.td.TgAccounts.appClosing(this)
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // r75: the glass tier (an Activity context: the window manager is read for the phone's own blur support).
        runCatching { dev.asfakul.yumeiro.ui.theme.LiquidGlass.init(this) }
        // 22-Dec item 72 C: counts this start of the main screen (not background wake-ups); 3 in a row that never
        // reach a stable screen turn Safe Mode on.
        if (savedInstanceState == null) dev.asfakul.yumeiro.diagnostics.StartupGuard.begin(this)
        // r33b: a new start (no saved state) opens every page at the top, not where the last visit left it.
        if (savedInstanceState == null) dev.asfakul.yumeiro.ui.components.ScrollMemory.onFreshStart()
        // F19: Android's own per-app language page changed the language while this process ran: restart, so no
        // text made earlier stays in the old language. Otherwise text outside screens uses this activity's language.
        dev.asfakul.yumeiro.l10n.AppLanguage.resetCache()
        if (dev.asfakul.yumeiro.l10n.Tr.staleFor(dev.asfakul.yumeiro.l10n.AppLanguage.saved(this))) {
            dev.asfakul.yumeiro.l10n.AppLanguage.restartInto(this)
            return
        }
        dev.asfakul.yumeiro.l10n.Tr.use(this)
        if (dev.asfakul.yumeiro.l10n.AppLanguage.takeReopenSettings(this)) dev.asfakul.yumeiro.ui.screens.extras.AppPages.runAction("settings")
        // F-07: one result launcher for hand-offs to VLC / MX / mpv / Just (watched position comes back here).
        dev.asfakul.yumeiro.player.ExternalPlayerHost.launcher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) {
            dev.asfakul.yumeiro.player.ExternalPlayerHost.onResult(it.data)
        }
        dev.asfakul.yumeiro.online.ExtensionPopups.init(this)
        enableEdgeToEdge()
        // R28 item 37: who-is-watching is decided first, so the opening's window colour knows whether the logo plays
        // (a restart into a just-picked profile does not play it again).
        dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession.decide(this)
        // SPLASH-2: the window is the saved theme's page colour from the first pixel (it was always black).
        dev.asfakul.yumeiro.ui.theme.LaunchLook.beforeFirstFrame(this)
        StreamRepository.init(this)
        // Messages from extensions use the app's own message bar.
        com.lagradost.cloudstream3.CommonActivity.toastHandler = { text, _ ->
            dev.asfakul.yumeiro.ui.components.AppMessages.show(this, text)
        }

        // Background update check on app open (once per process; restores running downloads).
        // Re-signed / repackaged copies never auto-update (official APKs could not install over them).
        val unofficial = dev.asfakul.yumeiro.security.IntegrityGuard.isUnofficial(this)
        UpdateManager.get(this).onAppStart(autoCheckAllowedForBuild = BuildConfig.AUTO_UPDATE_CHECK && !unofficial)
        handleIntent(intent)
        dev.asfakul.yumeiro.ui.tv.TvMode.init(this)

        // PR-1: "Who's watching?" is decided before the first frame (above, R28 item 37), so nothing of the app is
        // drawn (or reachable with the remote) behind it (Plex fixed exactly that bypass on Android TV).
        // A11Y-EXT-1: an extension's invisible 1 px WebView stays out of screen readers and remote focus.
        dev.asfakul.yumeiro.online.ForeignViewGuard.attach(this)
        // r41 item 61: Fluid Motion (refresh rate per screen, battery / heat caps, jank detector).
        dev.asfakul.yumeiro.ui.motion.FluidMotion.attach(this)
        // r41 item 62: Settings > Appearance > Glass.
        dev.asfakul.yumeiro.ui.theme.GlassStyle.load(this)
        // r41 item 64: Settings > Appearance > Poster colours.
        dev.asfakul.yumeiro.ui.theme.PosterTheme.load(this)
        // r44 N7: Settings → YouTube (download codec, audio rate / format) apply from the first download.
        dev.asfakul.yumeiro.youtube.YtPrefs.init(this)
        // r58 item 33: a WireGuard tunnel the user left on comes back while Yumeiro is in front (Android lets a VPN
        // service start only then). Off by default: one prefs read, nothing else.
        if (savedInstanceState == null) lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { dev.asfakul.yumeiro.network.YuWireGuard.restoreIfOn(this@MainActivity) }
        }
        lifecycleScope.launch {
            dev.asfakul.yumeiro.player.HeatGuard.level.collect { dev.asfakul.yumeiro.ui.motion.FluidMotion.onHeatChanged() }
        }
        setContent {
            val palette = rememberMtPalette()
            LaunchedEffect(palette.isDark, palette.background) {
                // SPLASH-2: a theme change also changes the window colour and the next cold start's splash.
                dev.asfakul.yumeiro.ui.theme.LaunchLook.apply(
                    this@MainActivity,
                    dev.asfakul.yumeiro.ui.theme.LaunchLook.lookFor(palette.isDark, palette.background == androidx.compose.ui.graphics.Color.Black),
                    palette.background.toArgb(),
                )
                val style = if (palette.isDark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            // TV layout: what the device reports, unless Settings → Navigation bar → Layout overrides it.
            val tvDetected = androidx.compose.runtime.remember { dev.asfakul.yumeiro.ui.tv.TvMode.detect(this@MainActivity) }
            val tvPref by dev.asfakul.yumeiro.ui.tv.TvMode.pref.collectAsState()
            val tv = dev.asfakul.yumeiro.ui.tv.TvMode.resolve(tvPref, tvDetected)
            // r42: whether modals may frost (ModalGlass: each sheet blurs its own copy of the page); Android 12+, not on low-RAM.
            val modalFrost = androidx.compose.runtime.remember { dev.asfakul.yumeiro.ui.theme.LiquidGlass.blurAllowed(this@MainActivity) }
            androidx.compose.runtime.CompositionLocalProvider(dev.asfakul.yumeiro.ui.tv.LocalTvMode provides tv, dev.asfakul.yumeiro.ui.theme.LocalModalFrost provides modalFrost) {
                MTPlayerTheme(palette = palette) {
                  androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                    val viewModel: MainViewModel = viewModel()
                    val profileChosen by dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession.chosen.collectAsState()
                    // R28 item 37: the opening plays first, then "Who's watching?". Before, the gate came first and the
                    // logo only showed after a pick that restarted the app. Once per process (SplashGate), so the app
                    // opened from the gate does not play it again. The gate is composed only when the logo leaves, so
                    // no remote key or tap reaches a profile tile under the opening.
                    var gateSplash by androidx.compose.runtime.saveable.rememberSaveable {
                        androidx.compose.runtime.mutableStateOf(!profileChosen && dev.asfakul.yumeiro.ui.screens.splash.SplashGate.shouldShow(
                            dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession.showLogo()))
                    }
                    if (profileChosen) MTPlayerApp(viewModel = viewModel)
                    else if (!gateSplash) dev.asfakul.yumeiro.ui.screens.profiles.ProfileGate(this@MainActivity) // PR-1
                    dev.asfakul.yumeiro.ui.screens.splash.GateSplash(show = gateSplash && !profileChosen, onFinished = { gateSplash = false })
                    dev.asfakul.yumeiro.ui.screens.extras.AppLockGate(this@MainActivity)
                    // 22-Dec item 73 J: dev-build Perf mode (nothing composed while off).
                    dev.asfakul.yumeiro.ui.motion.PerfOverlay()
                  }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        dev.asfakul.yumeiro.security.Privacy.onStart(this)
        // 22-Dec item 72 C: a start that stays up a few seconds is stable (Safe Mode counts the ones that are not).
        window.decorView.postDelayed({ dev.asfakul.yumeiro.diagnostics.StartupGuard.confirm(this) }, dev.asfakul.yumeiro.diagnostics.StartupGuard.STABLE_MS)
    }

    override fun onStop() {
        super.onStop()
        dev.asfakul.yumeiro.security.Privacy.onStop()
        if (!isChangingConfigurations) dev.asfakul.yumeiro.diagnostics.StartupGuard.confirm(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    @Deprecated("Only for the Android 7–8 app-lock screen (no BiometricPrompt there).")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == dev.asfakul.yumeiro.security.Privacy.REQ_CONFIRM_CREDENTIAL) {
            dev.asfakul.yumeiro.security.Privacy.onCredentialResult(resultCode == RESULT_OK)
        }
    }

    /** Android 9–11: enter picture-in-picture when the user presses Home during video playback. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        PipController.onUserLeaveHint?.invoke()
    }

    private fun handleIntent(intent: Intent?) {
        // Item 50: the playing notification brings its player back.
        dev.asfakul.yumeiro.ui.navigation.PlayerNav.kindOf(intent?.action)?.let { dev.asfakul.yumeiro.ui.navigation.PlayerNav.open(it); return }
        if (intent?.action == UpdateNotifier.ACTION_OPEN_UPDATE) {
            // Opened from the "update ready" notification: bring the update dialog back.
            UpdateManager.get(this).showDialog()
            return
        }
        if (intent?.action == dev.asfakul.yumeiro.online.download.DownloadWorker.ACTION_OPEN_DOWNLOADS) {
            dev.asfakul.yumeiro.ui.screens.downloads.DownloadsNav.open()
            return
        }
        if (intent?.action == dev.asfakul.yumeiro.notify.AppNotifier.ACTION_OPEN_INBOX) {
            // Opened from a Yumeiro notification: show the inbox and mark that item as read.
            intent.getStringExtra(dev.asfakul.yumeiro.notify.AppNotifier.EXTRA_ITEM)?.let {
                dev.asfakul.yumeiro.notify.Inbox.markRead(this, it)
            }
            // A notice with a deep link opens its target straight away (validated again here: the
            // intent could come from an old notification). Anything else lands in the inbox.
            // r53 item 23: a title link (resolved against this profile's own library) or a checked https/action link.
            val raw = intent.getStringExtra(dev.asfakul.yumeiro.notify.AppNotifier.EXTRA_LINK)
            val link = raw?.takeIf { dev.asfakul.yumeiro.notify.TitleLinks.isTitleLink(it) }
                ?: dev.asfakul.yumeiro.notify.FcmPlan.safeLink(raw)
            val pages = dev.asfakul.yumeiro.ui.screens.extras.AppPages
            when {
                link == null || link == "inbox" -> pages.open(dev.asfakul.yumeiro.ui.screens.extras.AppPages.Page.INBOX)
                link.startsWith("https://") -> if (!dev.asfakul.yumeiro.ui.screens.extras.Links.open(this, link, tell = false)) pages.open(dev.asfakul.yumeiro.ui.screens.extras.AppPages.Page.INBOX)
                else -> pages.runAction(link)
            }
            return
        }
        dev.asfakul.yumeiro.widget.ContinueWidget.itemFrom(intent)?.let { dev.asfakul.yumeiro.widget.TitleNav.open(it); return }
        intent?.data?.let { uri ->
            if (dev.asfakul.yumeiro.online.anime.AnimeSync.handleRedirect(this, uri) { msg -> runOnUiThread { dev.asfakul.yumeiro.ui.components.AppMessages.show(this, msg) } }) return
        }
        // Extension, repository and add-on links / files (any ecosystem) go to "Add anything".
        val incoming = intent?.data ?: intent?.takeIf { it.action == Intent.ACTION_SEND }?.let {
            @Suppress("DEPRECATION") (it.getParcelableExtra(Intent.EXTRA_STREAM) as? android.net.Uri)
                ?: it.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { t -> !t.contains(' ') }?.let(android.net.Uri::parse)
        }
        val incomingName = incoming?.takeIf { it.scheme == "content" }?.let { u ->
            runCatching { contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull()
        }
        // r54: the same private-storage guard as IncomingMedia (another app must not hand us our own files).
        if (incoming != null && !IncomingMedia.pointsIntoPrivateStorage(this, incoming) &&
            dev.asfakul.yumeiro.ui.screens.sources.UniversalAddInbox.offer(incoming, incomingName)) return
        IncomingMedia.handle(this, intent)
    }
}
