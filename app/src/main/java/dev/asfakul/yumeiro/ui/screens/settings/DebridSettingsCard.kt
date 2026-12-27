/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.stream.debrid.Debrid
import dev.asfakul.yumeiro.stream.debrid.DebridStreams
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 22-Dec item 4: the profile's Debrid account, under Torrent streaming. Same card, chip and button look as the
 * TorrServer card next to it (no new design). Check asks the service who the key belongs to and saves it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DebridSettingsCard() {
    val context = LocalContext.current
    remember(context) { OnlineSettings.init(context.applicationContext); 0 }
    var service by remember { mutableStateOf(DebridStreams.service()) }
    var key by remember { mutableStateOf(OnlineSettings.secret("debrid_key").orEmpty()) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    SettingsCard {
        Text(stringResource(R.string.debrid_title), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Text(stringResource(R.string.debrid_desc), color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = service == null, onClick = { service = null; status = null; DebridStreams.save(context, null, null); key = "" },
                label = { Text(stringResource(R.string.debrid_none)) }, modifier = Modifier.testTag("debrid_off"))
            Debrid.Service.entries.forEach { s ->
                FilterChip(selected = service == s, onClick = { service = s; status = null }, label = { Text(s.label) }, modifier = Modifier.testTag("debrid_${s.id}"))
            }
        }
        val s = service ?: return@SettingsCard
        OutlinedTextField(
            value = key, onValueChange = { key = it; status = null }, singleLine = true,
            label = { Text(stringResource(R.string.debrid_key)) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            supportingText = status?.let { t -> { Text(t, modifier = Modifier.testTag("debrid_status")) } },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("debrid_key_field"),
        )
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = { runCatching { uri.openUri(s.keyPage) } }) { Text(stringResource(R.string.debrid_get_key)) }
            TextButton(
                enabled = key.isNotBlank(),
                onClick = {
                    DebridStreams.save(context, s, key)
                    status = tr(R.string.debrid_checking, "Checking…")
                    scope.launch { status = check(context, s, key) }
                },
                modifier = Modifier.testTag("debrid_check"),
            ) { Text(stringResource(R.string.debrid_check), fontWeight = FontWeight.Bold) }
        }
    }
}

private suspend fun check(context: android.content.Context, s: Debrid.Service, key: String): String = withContext(Dispatchers.IO) {
    try {
        val a = Debrid.Client(s, key.trim(), NetworkClient.get(context)).account()
        val who = a.user.ifBlank { s.label }
        if (a.premium) tr(R.string.debrid_ok_premium, "Signed in as %1\$s (premium)", who)
        else tr(R.string.debrid_ok_free, "Signed in as %1\$s, but the account is not premium: Debrid needs premium.", who)
    } catch (e: java.io.IOException) {
        e.message ?: tr(R.string.debrid_failed, "it didn't work")
    } catch (e: kotlinx.serialization.SerializationException) {
        e.message ?: tr(R.string.debrid_failed, "it didn't work")
    }
}
