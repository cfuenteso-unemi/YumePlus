/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.ProviderLogoSettings
import dev.asfakul.yumeiro.ui.components.cleanLogoUrl

/** 22-Dec item 68 D: Settings > Look & feel > Provider logos. */
@Composable
internal fun ProviderLogosCard() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { ProviderLogoSettings.load(context) }
    val show by ProviderLogoSettings.show.collectAsState()
    val overrides by ProviderLogoSettings.overrides.collectAsState()
    var adding by remember { mutableStateOf(false) }
    SettingsCard {
        SettingsToggleRow(
            tr(R.string.logo_show, "Show provider logos"),
            tr(R.string.logo_show_sub, "Real logos next to providers, extensions and sources. Off shows a plain icon."),
            show, { ProviderLogoSettings.setShow(context, it) }, "logos_show",
        )
        SettingsDivider()
        SettingsActionRow(tr(R.string.logo_clear_cache, "Clear logo cache"), tr(R.string.logo_clear_cache_sub, "Logos download again the next time they're shown"), "logos_clear") {
            ProviderLogoSettings.clearCache(context)
            AppMessages.show(context, tr(R.string.logo_cache_cleared, "Logo cache cleared"))
        }
        SettingsDivider()
        SettingsActionRow(tr(R.string.logo_custom, "Custom provider logo"), tr(R.string.logo_custom_sub, "Use your own picture address for a provider"), "logos_add") { adding = true }
        overrides.toSortedMap(String.CASE_INSENSITIVE_ORDER).forEach { (name, url) ->
            SettingsActionRow(name, url, "logo_override_$name", status = tr(R.string.logo_remove, "Remove"), danger = true) {
                ProviderLogoSettings.setOverride(context, name, null)
            }
        }
    }
    if (adding) LogoOverrideDialog(onDone = { adding = false })
}

@Composable
private fun LogoOverrideDialog(onDone: () -> Unit) {
    val context = LocalContext.current
    var provider by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val names = remember {
        runCatching { dev.asfakul.yumeiro.online.ExtensionManager.allProviders().map { it.name } }.getOrDefault(emptyList()).distinct().sorted()
    }
    val matches = remember(provider, names) { names.filter { it.contains(provider.trim(), ignoreCase = true) && it != provider }.take(6) }
    val valid = provider.trim() in names && cleanLogoUrl(url) != null
    dev.asfakul.yumeiro.ui.components.TsukiDialog(
        onDismissRequest = onDone,
        title = { Text(tr(R.string.logo_custom, "Custom provider logo")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(provider, { provider = it }, label = { Text(tr(R.string.logo_provider, "Provider")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("logo_provider_field"))
                matches.forEach { n ->
                    Text(n, modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { provider = n }.padding(vertical = 10.dp).testTag("logo_provider_pick_$n"))
                }
                OutlinedTextField(url, { url = it }, label = { Text(tr(R.string.logo_address, "Picture address (https://…)")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("logo_url_field"))
            }
        },
        confirmButton = {
            TextButton(onClick = { ProviderLogoSettings.setOverride(context, provider.trim(), url); onDone() }, enabled = valid,
                modifier = Modifier.testTag("logo_override_save")) { Text(tr(R.string.save, "Save")) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(tr(R.string.cancel, "Cancel")) } },
    )
}
