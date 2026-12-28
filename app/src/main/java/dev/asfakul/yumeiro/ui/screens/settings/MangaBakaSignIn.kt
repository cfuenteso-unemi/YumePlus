/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.tracking.MangaBaka
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.WarnTone
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * r75 Q1: MangaBaka sign-in. The browser (OAuth with PKCE; the page passes Cloudflare there, not in a WebView) when
 * this build has a MangaBaka client id, and always a personal access token (`mb-…`), checked with MangaBaka before it
 * is saved. [onBrowser] opens the authorize page; [onLinked] gets the account name after a token was accepted.
 */
@Composable
internal fun MangaBakaSignInDialog(onDismiss: () -> Unit, onBrowser: (String) -> Unit, onLinked: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    TsukiDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr(R.string.mb_title, "Sign in to MangaBaka")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (MangaBaka.oauthReady()) {
                    Button(onClick = { MangaBaka.loginUrl(context)?.let(onBrowser) }, enabled = !busy, shape = yuRound(18),
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                        modifier = Modifier.fillMaxWidth().testTag("mangabaka_oauth")) { Text(tr(R.string.mb_browser, "Sign in with the browser")) }
                    Text(tr(R.string.mb_or_token, "Or paste a personal access token:"), color = TextSecondary, fontSize = 13.sp)
                } else {
                    Text(tr(R.string.mb_token_only, "Paste a personal access token from MangaBaka (Developer settings → Personal access tokens → New token)."), color = TextSecondary, fontSize = 13.sp)
                }
                TextButton(onClick = { dev.asfakul.yumeiro.ui.screens.extras.Links.open(context, MangaBaka.TOKEN_PAGE) },
                    modifier = Modifier.testTag("mangabaka_token_page")) { Text(tr(R.string.mb_how, "How to create a token"), color = SpotifyGreen, fontSize = 13.sp) }
                OutlinedTextField(key, { key = it; error = null }, singleLine = true, enabled = !busy, label = { Text(tr(R.string.mb_label, "Token (mb-…)")) },
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().testTag("mangabaka_token_field"))
                error?.let { e ->
                    Text(e, color = WarnTone, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().testTag("mangabaka_token_error").semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (busy) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && key.isNotBlank(), modifier = Modifier.testTag("mangabaka_token_save"), onClick = {
                busy = true; error = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) { MangaBaka.linkPat(context, NetworkClient.get(context), key) }
                    busy = false
                    when (r) {
                        is MangaBaka.KeyCheck.Valid -> onLinked(r.name)
                        MangaBaka.KeyCheck.Rejected -> error = tr(R.string.mb_rejected, "MangaBaka didn't accept this token. Create a new one and paste it again.")
                        is MangaBaka.KeyCheck.Unreachable -> error = r.reason
                    }
                }
            }) { Text(tr(R.string.check_and_save, "Check and save")) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
