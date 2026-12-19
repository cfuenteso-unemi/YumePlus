/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.telegram.td.TgAccountSlots
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * r53 (owner, 17 Dec 02:33): the Telegram accounts on this phone, each signed in by phone number. The checked one is
 * the default for both the Telegram tab and YTG Cloud. Shared by the Telegram user sheet and YTG Cloud settings.
 */
@Composable
internal fun TelegramAccountsList(onSwitched: () -> Unit, onAdd: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    val tick by TgAccountSlots.changes.collectAsState()
    val accounts by produceState(emptyList<TgAccounts.Account>(), tick) { value = withContext(Dispatchers.IO) { TgAccounts.accounts(context) } }
    Column(Modifier.fillMaxWidth().testTag("tg_accounts")) {
        Text(tr(R.string.tg_accounts, "Telegram accounts"), color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
        Text(tr(R.string.tg_accounts_default_note, "The default account is used by the Telegram tab and YTG Cloud"), color = p.textTertiary, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
        accounts.forEachIndexed { i, a ->
            Row(
                Modifier.fillMaxWidth().clip(yuRound(12)).clickable(enabled = !a.isDefault) {
                    scope.launch { TgAccounts.switchTo(context, a.slot); onSwitched() }
                }.padding(vertical = 2.dp).testTag("tg_account_" + a.slot.ifEmpty { "primary" }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = a.isDefault, onClick = null, modifier = Modifier.padding(horizontal = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.name ?: tr(R.string.tg_account_n, "Account %1\$d", i + 1), color = p.textPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (a.signedIn) tr(R.string.signed_in, "Signed in") else tr(R.string.not_signed_in, "Not signed in"), color = p.textTertiary, fontSize = 12.sp)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(yuRound(12)).clickable { scope.launch { TgAccounts.addAccount(context); onAdd() } }.padding(vertical = 10.dp).testTag("tg_account_add"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(14.dp))
            Icon(Icons.Default.PersonAdd, null, tint = p.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            Text(tr(R.string.tg_account_add, "Add another account"), color = p.accent, fontSize = 15.sp)
        }
    }
}
