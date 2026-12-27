@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.asfakul.yumeiro.ui.screens.profiles

import androidx.compose.material3.minimumInteractiveComponentSize
import dev.asfakul.yumeiro.ui.theme.pageBackground
import androidx.compose.foundation.layout.navigationBarsPadding
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.FeatureFlags
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.ui.theme.DangerTone
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainer
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * PR-1 (ADR-041): a profile is a small moon in its own colour with a thin crescent shadow (Yumeiro's night
 * sky, not a square avatar grid). R70 item 6: the moon wears the profile's face ([ProfileFaces], CC0 art),
 * never its initial; its own picture, when it has one, replaces the moon.
 */
@Composable
fun ProfileAvatar(profile: Profiles.Profile, size: Dp, selected: Boolean = false, modifier: Modifier = Modifier) {
    val c = profile.tone.swatch
    val context = androidx.compose.ui.platform.LocalContext.current
    // PROFILE-PIC-1: the profile's own picture when it has one (decoded off the main thread, cached),
    // otherwise the moon. A picture that can't be read falls back to the moon, never a blank circle.
    val photo by androidx.compose.runtime.produceState(dev.asfakul.yumeiro.profiles.ProfilePhotos.cached(profile), profile.id, profile.photo) {
        value = dev.asfakul.yumeiro.profiles.ProfilePhotos.load(context, profile)
    }
    Box(
        modifier.size(size).clip(CircleShape)
            .background(Brush.radialGradient(listOf(c, c.copy(alpha = 0.72f))))
            .border(if (selected) 3.dp else 0.dp, if (selected) TextPrimary else Color.Transparent, CircleShape)
            .testTag(if (photo != null) "profile_avatar_photo_${profile.id}" else "profile_avatar_moon_${profile.id}"),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = photo
        if (bmp != null) {
            androidx.compose.foundation.Image(
                bmp.asImageBitmap(), contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
        } else {
            // Crescent shadow: a darker disc offset to the lower right, clipped by the moon.
            Box(Modifier.size(size).offset(x = size * 0.38f, y = size * 0.30f).clip(CircleShape).background(Color(0x22000000)))
            val face = dev.asfakul.yumeiro.profiles.ProfileFaces.indexFor(profile)
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(dev.asfakul.yumeiro.profiles.ProfileFaces.drawable(face)), contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(top = size * 0.08f).testTag("profile_face_$face"),
            )
        }
        if (profile.locked) Box(
            Modifier.align(Alignment.BottomEnd).padding(size * 0.06f).size(size * 0.30f).clip(CircleShape)
                .background(Color(0xCC101014)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Lock, null, tint = Color.White, modifier = Modifier.size(size * 0.20f))
        }
    }
}

/** The "Who's watching?" cover was passed in this process (or the app restarted into a chosen profile). */
object ProfileSession {
    val chosen = MutableStateFlow(false)

    /**
     * OWN-15: true once the person passed "Who's watching?" in this process. The logo was already on screen before
     * the gate, so the app then opens straight in (Netflix and Disney+ go to Home after the profile pick). Before,
     * the logo played again after the PIN and, on a cold start, stayed up (device run 45039700220, api33 + api36).
     */
    @Volatile var passedGate = false
        private set

    /** MainActivity.onCreate, before the first frame. */
    fun decide(context: android.content.Context) {
        if (chosen.value) return
        // R28 item 37: a restart into the profile just picked (or switched to) passed the gate in the process before,
        // where the logo already played, so it does not play again in this one.
        val pass = runCatching { Profiles.consumePass(context) }.getOrDefault(false)
        if (pass) passedGate = true
        val need = runCatching {
            FeatureFlags.on(context, FeatureFlags.Flag.PROFILES) && Profiles.askAtStart(context) && !pass
        }.getOrElse { t ->
            // A broken profile file must never keep the app closed: ask, so a locked profile stays locked.
            dev.asfakul.yumeiro.diagnostics.CrashLog.nonFatal("ProfileSession.decide", t); true
        }
        android.util.Log.i("YuProfile", "decide gate=$need pass=$pass")
        chosen.value = !need
    }

    /** OWN-15: MTPlayerApp's first frame shows the logo unless the gate was just passed. Pure apart from the flag. */
    fun showLogo(): Boolean = !(passedGate && FeatureFlags.isOn(FeatureFlags.Flag.GATE_SKIPS_LOGO))

    /** Opens [id]: in place when it is the current one, otherwise saves it and restarts the app. */
    fun open(activity: Activity, id: String) {
        val same = runCatching { id == Profiles.currentId(activity) }.getOrDefault(false)
        android.util.Log.i("YuProfile", "open same=$same")
        if (same) { passedGate = true; chosen.value = true; return }
        try {
            Profiles.select(activity, id)
            Profiles.passRestart(activity, id)
            dev.asfakul.yumeiro.backup.Restart.now(activity)
        } catch (t: Throwable) {
            // OWN-15: never a force close here. The gate stays; the person can try again or pick another profile.
            dev.asfakul.yumeiro.diagnostics.CrashLog.nonFatal("ProfileSession.open", t)
            dev.asfakul.yumeiro.ui.components.AppMessages.error(activity, "Could not open this profile. Try again.")
        }
    }
}

/** At start: "Who's watching?" when there are several profiles or the profile is locked. */
@Composable
fun ProfileGate(activity: Activity) {
    val chosen by ProfileSession.chosen.collectAsState()
    if (chosen) return
    WhoIsWatching(activity, onManage = null)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhoIsWatching(activity: Activity, onManage: (() -> Unit)?) {
    val all by Profiles.profiles.collectAsState()
    val current by Profiles.currentFlow.collectAsState()
    // r37 item 8: profiles turned off in Settings → Who's watching? are not offered (the open one always is).
    val list = remember(all, current) { Profiles.offered(all, current) }
    var unlocking by remember { mutableStateOf<Profiles.Profile?>(null) }
    val first = remember { FocusRequester() }
    BackHandler { activity.moveTaskToBack(true) }
    Column(
        Modifier.fillMaxSize().pageBackground()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .verticalScroll(rememberScrollState()).padding(24.dp).testTag("profile_gate"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Spacer(Modifier.height(48.dp))
        Text(tr(R.string.whos_watching_2, "Who's watching").uppercase(), color = SpotifyGreen, fontSize = 13.sp, letterSpacing = 2.sp)
        Text(stringResource(R.string.whos_watching), color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(28.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.widthIn(max = 640.dp)) {
            list.forEachIndexed { i, p ->
                Column(
                    Modifier.width(96.dp).clip(yuRound(16))
                        .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                        .clickable(onClickLabel = tr(R.string.dw_open, "Open %1\$s", p.name)) { if (p.locked) unlocking = p else ProfileSession.open(activity, p.id) }
                        .padding(8.dp).testTag("profile_pick_${p.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ProfileAvatar(p, 72.dp, selected = p.id == current)
                    Spacer(Modifier.height(8.dp))
                    Text(p.name, color = TextPrimary, fontSize = 13.sp, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
        if (onManage != null) TextButton(onClick = onManage, modifier = Modifier.padding(top = 20.dp)) { Text(stringResource(R.string.manage_profiles)) }
        Spacer(Modifier.height(48.dp))
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    unlocking?.let { p -> UnlockProfileDialog(activity, p, onDismiss = { unlocking = null }, onUnlocked = { unlocking = null; ProfileSession.open(activity, p.id) }) }
}

/**
 * Unlocks [profile]: the phone's biometric / screen lock when the profile allows it, and the PIN pad
 * when it has a PIN. With neither available (biometric only, and the phone lost its screen lock) the
 * profile can not be opened here; its PIN can be set again from the default profile.
 */
@Composable
fun UnlockProfileDialog(activity: Activity, profile: Profiles.Profile, title: String = tr(R.string.dw_open, "Open %1\$s", profile.name), onDismiss: () -> Unit, onUnlocked: () -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    val bioOk = remember { profile.biometric && Privacy.canAuthenticate(activity) }
    fun bio() = Privacy.verify(activity, title) { ok -> if (ok) onUnlocked() else if (!profile.hasPin) onDismiss() }
    LaunchedEffect(profile.id) { if (bioOk) bio() }
    if (!profile.hasPin && !bioOk) {
        LaunchedEffect(Unit) {
            dev.asfakul.yumeiro.ui.components.AppMessages.error(context, "${profile.name} is locked with the phone's screen lock, which is off. Set a screen lock, or remove the lock from another profile.")
            onDismiss()
        }
        return
    }
    if (!profile.hasPin) return // the system prompt is up
    var forgot by remember { mutableStateOf(false) }
    var otherWay by remember { mutableStateOf(false) }
    if (forgot) {
        // F-19: with security questions set, they replace the phone's screen lock (a child may know it).
        if (profile.hasRecovery && !otherWay) RecoveryAnswerDialog(profile, onDismiss = { forgot = false }, onOtherWay = { otherWay = true }, onCleared = onUnlocked)
        else ForgotPinDialog(activity, profile, allowDevice = !profile.hasRecovery, onDismiss = { forgot = false; otherWay = false }, onCleared = onUnlocked)
        return
    }
    PinPadDialog(
        title = title, subtitle = if (bioOk) tr(R.string.enter_the_pin_or_use_your, "Enter the PIN or use your fingerprint") else tr(R.string.enter_the_pin, "Enter the PIN"),
        error = error,
        onBiometric = if (bioOk) ({ bio() }) else null,
        onForgot = { forgot = true },
        onDismiss = onDismiss,
        onPin = { pin ->
            when (Profiles.checkPin(context, profile.id, pin)) {
                Profiles.PinCheck.OK, Profiles.PinCheck.NO_PIN -> { error = null; onUnlocked() }
                Profiles.PinCheck.WRONG -> error = tr(R.string.wrong_pin, "Wrong PIN")
                Profiles.PinCheck.LOCKED_OUT -> error = tr(R.string.too_many_tries_wait, "Too many tries. Wait %1\$s", Profiles.waitText(Profiles.lockoutLeft(context, profile.id)))
            }
        },
    )
}

/**
 * Forgot PIN. With a phone screen lock, the phone's owner removes the PIN with it (the profile keeps its
 * data). Without one, nothing can prove who is asking, so the PIN goes only together with what it
 * protects (as a phone's safe folder): the profile is deleted, or for the main profile its own lists,
 * history and private downloads are cleared.
 */
@Composable
private fun ForgotPinDialog(activity: Activity, profile: Profiles.Profile, allowDevice: Boolean = true, onDismiss: () -> Unit, onCleared: () -> Unit) {
    val context = LocalContext.current
    val device = remember { allowDevice && Privacy.canAuthenticate(activity) }
    dev.asfakul.yumeiro.ui.components.TsukiDialog(
        tone = if (device) dev.asfakul.yumeiro.ui.components.DialogTone.NEUTRAL else dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.forgot_the_pin)) },
        text = {
            Text(
                if (device) tr(R.string.use_this_phones_screen_lock_to, "Use this phone's screen lock to remove %1\$s's PIN. Nothing else changes.", profile.name)
                else if (!allowDevice && profile.id == Profiles.DEFAULT) tr(R.string.pin_remove_main_no_answers, "Without the security answers, the PIN can only be removed together with %1\$s's history, lists, YouTube history and private downloads. Extensions and settings stay.", profile.name)
                else if (!allowDevice) tr(R.string.without_the_security_answers_the_pin, "Without the security answers, the PIN can only be removed by deleting %1\$s with its history, lists and private downloads.", profile.name)
                else if (profile.id == Profiles.DEFAULT) tr(R.string.pin_remove_main_no_lock, "This phone has no screen lock, so the PIN can only be removed together with %1\$s's history, lists, YouTube history and private downloads. Extensions and settings stay.", profile.name)
                else tr(R.string.this_phone_has_no_screen_lock, "This phone has no screen lock, so the PIN can only be removed by deleting %1\$s with its history, lists and private downloads.", profile.name),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                if (device) Privacy.verify(activity, tr(R.string.remove_s_pin, "Remove %1\$s's PIN", profile.name)) { ok ->
                    if (ok) { Profiles.setPin(context, profile.id, null); onCleared() } else onDismiss()
                } else {
                    Profiles.resetForgotten(context, profile.id)
                    dev.asfakul.yumeiro.backup.Restart.now(activity) // every store reloads without the old data
                }
            }, modifier = Modifier.testTag("pin_forgot_confirm")) { Text(if (device) "Use screen lock" else if (profile.id == Profiles.DEFAULT) "Clear and unlock" else "Delete ${profile.name}") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * A 4–8 digit PIN pad. Works by touch, with the remote's D-pad (every key is focusable) and with the
 * number keys on a TV remote or keyboard. [onPin] gets the digits when OK is pressed.
 */
@Composable
fun PinPadDialog(
    title: String,
    subtitle: String,
    error: String?,
    onDismiss: () -> Unit,
    onPin: (String) -> Unit,
    onBiometric: (() -> Unit)? = null,
    onForgot: (() -> Unit)? = null,
) {
    var pin by remember { mutableStateOf("") }
    // Every try clears the pad (the same "Wrong PIN" twice would not re-run an effect keyed on the text).
    fun submit() { val p = pin; pin = ""; onPin(p) }
    val focus = remember { FocusRequester() }
    // r31 §2: the PIN pad is the one Yumeiro sheet too (thumb reach for the keys; scrolls on short landscape screens).
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())
                .navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 20.dp).testTag("pin_pad")
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val d = digitOf(e.key)
                    when {
                        d != null -> { if (pin.length < 8) pin += d; true }
                        e.key == Key.Backspace || e.key == Key.Delete -> { pin = pin.dropLast(1); true }
                        e.key == Key.NumPadEnter -> { if (pin.length >= 4) submit(); true }
                        else -> false
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(subtitle, color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.semantics { contentDescription = "${pin.length} digits entered" }.testTag("pin_dots"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(maxOf(4, pin.length)) { i ->
                    Box(Modifier.size(12.dp).clip(CircleShape).background(if (i < pin.length) SpotifyGreen else TextTertiary.copy(alpha = 0.35f)))
                }
            }
            Text(error ?: " ", color = DangerTone, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp).testTag("pin_error"))
            Spacer(Modifier.height(8.dp))
            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("back", "0", "ok"))
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    row.forEach { k ->
                        val enabled = when (k) { "ok" -> pin.length >= 4; "back" -> pin.isNotEmpty(); else -> pin.length < 8 }
                        Box(
                            Modifier.size(64.dp).clip(CircleShape)
                                .background(if (k == "ok" && enabled) SpotifyGreen else TextPrimary.copy(alpha = 0.07f))
                                .then(if (k == "1") Modifier.focusRequester(focus) else Modifier)
                                .clickable(enabled = enabled, onClickLabel = when (k) { "ok" -> "OK"; "back" -> tr(R.string.delete, "Delete"); else -> k }) {
                                    when (k) { "ok" -> submit(); "back" -> pin = pin.dropLast(1); else -> pin += k }
                                }
                                .testTag("pin_key_$k"),
                            contentAlignment = Alignment.Center,
                        ) {
                            when (k) {
                                "back" -> Icon(Icons.AutoMirrored.Filled.Backspace, stringResource(R.string.delete), tint = if (enabled) TextPrimary else TextTertiary)
                                "ok" -> Text(stringResource(R.string.ok), color = if (enabled) dev.asfakul.yumeiro.ui.theme.OnAccent else TextTertiary, fontWeight = FontWeight.Bold)
                                else -> Text(k, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                if (onForgot != null) TextButton(onClick = onForgot, modifier = Modifier.testTag("pin_forgot")) { Text(stringResource(R.string.forgot)) }
                if (onBiometric != null) TextButton(onClick = onBiometric) {
                    Icon(Icons.Default.Fingerprint, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.screen_lock))
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { focus.requestFocus() } }
}

private fun digitOf(k: Key): String? = when (k) {
    Key.Zero, Key.NumPad0 -> "0"; Key.One, Key.NumPad1 -> "1"; Key.Two, Key.NumPad2 -> "2"
    Key.Three, Key.NumPad3 -> "3"; Key.Four, Key.NumPad4 -> "4"; Key.Five, Key.NumPad5 -> "5"
    Key.Six, Key.NumPad6 -> "6"; Key.Seven, Key.NumPad7 -> "7"; Key.Eight, Key.NumPad8 -> "8"
    Key.Nine, Key.NumPad9 -> "9"; else -> null
}

/**
 * r36 B11 (#62-11): quick profile switch from the main pages, the way CloudStream's home avatar works (behaviour only):
 * the current profile's avatar sits in the top bar; tapping it lists the profiles, a locked one asks for its PIN first,
 * and Manage profiles opens Settings › Profiles. Offered when the person has more than one profile.
 */
object QuickProfiles {
    fun offered(context: android.content.Context, count: Int): Boolean =
        count > 1 && runCatching { FeatureFlags.on(context, FeatureFlags.Flag.PROFILES) }.getOrDefault(false)
}

/** The top-bar avatar (44 dp target like the other header actions). */
@Composable
fun ProfileTopButton(profile: Profiles.Profile, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = tr(R.string.switch_profile_now, "Switch profile, now %1\$s", profile.name)
    Box(
        modifier.minimumInteractiveComponentSize().size(44.dp).clip(CircleShape)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag("topbar_profile_action"),
        contentAlignment = Alignment.Center,
    ) { ProfileAvatar(profile, 34.dp) }
}

/** The quick switch list. Picking the open profile just closes it; another one restarts into it ([ProfileSession.open]). */
@Composable
fun QuickProfileSheet(activity: Activity, open: Boolean, onDismiss: () -> Unit, onManage: () -> Unit) {
    val all by Profiles.profiles.collectAsState()
    val current by Profiles.currentFlow.collectAsState()
    // r37 item 8: profiles turned off in Settings → Who's watching? are not offered (the open one always is).
    val list = remember(all, current) { Profiles.offered(all, current) }
    var unlocking by remember { mutableStateOf<Profiles.Profile?>(null) }
    dev.asfakul.yumeiro.ui.components.YuMenu(expanded = open, onDismissRequest = onDismiss, title = tr(R.string.switch_profile, "Switch profile")) {
        list.forEach { p ->
            dev.asfakul.yumeiro.ui.components.YuMenuItem(
                text = { Text(p.name, maxLines = 1) },
                leadingIcon = { ProfileAvatar(p, 32.dp, selected = p.id == current) },
                trailingIcon = if (p.id == current) ({ Icon(Icons.Default.Check, null, tint = SpotifyGreen) }) else null,
                onClick = {
                    onDismiss()
                    when {
                        p.id == current -> Unit
                        p.locked -> unlocking = p
                        else -> ProfileSession.open(activity, p.id)
                    }
                },
                modifier = Modifier.testTag("quick_profile_${p.id}"),
            )
        }
        dev.asfakul.yumeiro.ui.components.YuMenuItem(
            text = { Text(stringResource(R.string.manage_profiles)) },
            leadingIcon = { Icon(Icons.Default.Edit, null) },
            onClick = { onDismiss(); onManage() },
            modifier = Modifier.testTag("quick_profile_manage"),
        )
    }
    unlocking?.let { p -> UnlockProfileDialog(activity, p, onDismiss = { unlocking = null }, onUnlocked = { unlocking = null; ProfileSession.open(activity, p.id) }) }
}
