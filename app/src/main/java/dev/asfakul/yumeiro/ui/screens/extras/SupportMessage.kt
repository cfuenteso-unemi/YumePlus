/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.extras

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.notify.Reminders
import dev.asfakul.yumeiro.ui.screens.settings.DeveloperInfo
import dev.asfakul.yumeiro.ui.theme.BrandCoral
import dev.asfakul.yumeiro.ui.theme.BrandGold
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * The one place the "why support Yumeiro" words live, so the support page, Settings, About and
 * the reminder card all say the same honest thing: giving is optional, the app stays free.
 */
object SupportMessage {
    val TITLE: String get() = tr(R.string.yumeiro_is_free_keeping_it_alive, "YumePlus is free. Keeping it alive isn't.")
    val OPTIONAL: String get() = tr(R.string.donating_is_never_required_yumeiro_stays, "Donating is never required. YumePlus stays free for everyone, with no ads and no tracking, whether you give or not.")
    val paragraphs = listOf(
        OPTIONAL,
        tr(R.string.we_all_spend_a_little_on, "We all spend a little on things that simply make the day nicer: a coffee, a snack, one more subscription. ") +
            tr(R.string.if_yumeiro_has_given_you_a, "If YumePlus has given you a good evening, a song on repeat or just one more episode, maybe it has earned a coffee too."),
        "YumePlus is still in active development. ${DeveloperInfo.NAME} and the small YumePlus team build it in their own time, " +
            "with no funding, and keeping the community going is a real struggle.",
        tr(R.string.your_support_keeps_the_community_alive, "Your support keeps the community alive, keeps our developer motivated and keeps new features coming. ") +
            tr(R.string.cant_donate_a_star_on_github, "Can't donate? A star on GitHub costs nothing and means a lot. Thank you for being here and for loving YumePlus."),
    )
    val SHORT: String get() = tr(R.string.donating_is_never_required_and_yumeiro, "Donating is never required, and YumePlus will always be free with no ads. But it's still in development, ") +
        "and the developer and the YumePlus team keep it alive on their own. If it has earned a coffee, it would mean a lot."
    val STAR: String get() = tr(R.string.a_star_costs_nothing_helps_more, "A star costs nothing, helps more people find YumePlus and tells our developer the late nights are worth it.")
}

private val CoffeeYellow = Color(0xFFFFDD00)

/**
 * Support card. [full] shows every paragraph (support page, About); the compact form is the
 * Settings home banner. Both offer Buy me a coffee and Star on GitHub.
 */
@Composable
fun SupportYumeiroCard(modifier: Modifier = Modifier, full: Boolean = false, showCoffee: Boolean = true) {
    val context = LocalContext.current
    val shape = yuRound(24)
    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(BrandGold.copy(alpha = 0.20f), BrandCoral.copy(alpha = 0.10f), GlassFill)))
            .border(1.dp, Brush.linearGradient(listOf(BrandGold.copy(alpha = 0.55f), BrandCoral.copy(alpha = 0.18f))), shape)
            .padding(16.dp)
            .testTag(if (full) "support_message_full" else "support_message"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Favorite, null, tint = BrandCoral, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(SupportMessage.TITLE, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
        if (full) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SupportMessage.paragraphs.forEach { Text(it, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp) }
            }
        } else {
            Text(SupportMessage.SHORT, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (showCoffee) Button(
                onClick = { AppPages.open(AppPages.Page.SUPPORT) },
                colors = ButtonDefaults.buttonColors(containerColor = CoffeeYellow, contentColor = Color(0xFF1A1A1A)),
                shape = yuRound(20), modifier = Modifier.weight(1f).testTag("support_card_coffee"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Icon(Icons.Default.Coffee, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.buy_a_coffee), fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = { if (Links.open(context, Reminders.GITHUB_URL)) Reminders.recordStar(context) },
                shape = yuRound(20), modifier = Modifier.weight(1f).testTag("support_card_star"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Icon(Icons.Default.Star, null, tint = BrandGold, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.star_on_github), color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}
