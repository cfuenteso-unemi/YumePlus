# Yumeiro — R8 rules
# AndroidX (Compose, Media3, Lifecycle, Navigation) ship their own consumer rules.

# Keep readable stack traces for crash reports (mapping.txt is attached to CI artifacts).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Manifest-declared components are kept automatically; keep updater receivers explicit for clarity.
-keep class dev.asfakul.yumeiro.update.DownloadCompleteReceiver { <init>(); }
-keep class dev.asfakul.yumeiro.update.InstallResultReceiver { <init>(); }

# ---- Online extensions (CloudStream .cs3 plugins) ----
# Extensions are separate dex files compiled against the CloudStream library and its dependencies.
# They reference those classes/members by name at runtime, so none of them may be renamed or removed.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,KotlinMetadata,Exceptions
-keep class com.lagradost.** { *; }
# R28 item 19: the interface Hikari .hiki extensions link against, by name.
-keep class com.hikari.ext.** { *; }
# r75: Hikari app class names some extensions read (com/hikari/app/HikariApp.kt).
-keep class com.hikari.app.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class kotlinx.serialization.** { *; }
-keep class kotlinx.datetime.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class org.jsoup.** { *; }
-keep class com.fleeksoft.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class org.mozilla.** { *; }
-keep class me.xdrop.** { *; }
-keep class dev.whyoleg.** { *; }
-keep class io.ktor.** { *; }
-keep class org.schabi.newpipe.** { *; }
-keep class org.json.** { *; }
-keep class com.google.gson.** { *; }
-dontwarn com.lagradost.**
-dontwarn org.mozilla.**
-dontwarn org.schabi.newpipe.**
-dontwarn com.fasterxml.jackson.**
-dontwarn io.ktor.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn javax.lang.model.**
-dontwarn org.slf4j.**
-dontwarn org.jspecify.**
-dontwarn com.google.re2j.**
-dontwarn java.awt.**
-dontwarn java.lang.management.**
-dontwarn jdk.dynalink.**

# ---- CloudStream app compat (extensions call these Android UI/support classes by name) ----
-keep class androidx.appcompat.** { *; }
-keep class androidx.fragment.** { *; }
-keep class androidx.preference.** { *; }
-keep class androidx.navigation.** { *; }
-keep class androidx.recyclerview.** { *; }
# Round 8 (security review): keep androidx.core for extensions, except the compat helpers for
# phone identifiers (TelephonyManagerCompat.getImei), location requests and accessibility-service
# lists. Yumeiro never calls them and has no phone / location permission; the blanket keep made
# R8 ship them anyway, and antivirus heuristics read them as the app's own capabilities
# ("telephony", "checks-gps"). Anything the app or a library really uses is still kept by R8's
# normal reachability analysis.
-keep class !androidx.core.telephony.**,!androidx.core.location.**,!androidx.core.accessibilityservice.**,androidx.core.** { *; }
-keep class androidx.lifecycle.** { *; }
-keep class androidx.webkit.** { *; }
-keep class androidx.activity.** { *; }
-keep class com.google.android.gms.cast.** { *; }
-keep class com.google.android.gms.common.api.** { *; }
-keep class androidx.viewpager2.** { *; }
# Newer extensions (StreamPlay and others from late 2025 on) draw their settings with Jetpack
# Compose from the host app, like CloudStream 4.6+. Keep Compose's public API by name; R8 may still
# optimise the bodies, so the app's own Compose code stays fast. Found by the extension link audit
# (docs/EXTENSION-COMPAT.md): without this, 101 Compose classes were missing in release builds.
-keep,allowoptimization class androidx.compose.runtime.**, androidx.compose.ui.**, androidx.compose.foundation.**, androidx.compose.material3.**, androidx.compose.material.**, androidx.compose.animation.** { public protected *; }
-keep class androidx.constraintlayout.** { *; }
-keep class com.google.android.material.** { *; }
-keep class dev.asfakul.yumeiro.online.web.** { *; }
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }
-keep class dev.asfakul.yumeiro.cast.CastOptionsProvider { <init>(); }
-dontwarn androidx.**
-dontwarn com.google.android.material.**

# Libraries some extensions build their settings screens / players with (WatchParty, SleepGuard,
# AutoExtensions, M6Plus...). Found by auditing every market extension against a release build.
-keep class androidx.compose.foundation.interaction.MutableInteractionSource { *; }
-keep class androidx.compose.material3.ColorScheme { *; }
-keep class androidx.compose.material3.MaterialThemeKt { *; }
-keep class androidx.compose.material3.Shapes { *; }
-keep class androidx.compose.material3.SliderColors { *; }
-keep class androidx.compose.material3.SliderDefaults { *; }
-keep class androidx.compose.material3.SliderKt { *; }
-keep class androidx.compose.material3.SwitchColors { *; }
-keep class androidx.compose.material3.SwitchDefaults { *; }
-keep class androidx.compose.material3.SwitchKt { *; }
-keep class androidx.compose.material3.Typography { *; }
-keep class androidx.compose.runtime.Composable { *; }
-keep class androidx.compose.runtime.ComposableTarget { *; }
-keep class androidx.compose.runtime.Composer { *; }
-keep class androidx.compose.runtime.Composer$Companion { *; }
-keep class androidx.compose.runtime.ComposerKt { *; }
-keep class androidx.compose.runtime.MutableState { *; }
-keep class androidx.compose.runtime.SnapshotMutationPolicy { *; }
-keep class androidx.compose.runtime.SnapshotStateKt { *; }
-keep class androidx.compose.runtime.internal.ComposableLambda { *; }
-keep class androidx.compose.runtime.internal.ComposableLambdaKt { *; }
-keep class androidx.compose.runtime.internal.StabilityInferred { *; }
-keep class androidx.compose.ui.Modifier { *; }
-keep class androidx.compose.ui.graphics.ColorKt { *; }
-keep class androidx.compose.ui.platform.ComposeView { *; }
-keep class androidx.media3.common.Player { *; }
-keep class androidx.media3.ui.PlayerView { *; }
-keep class androidx.mediarouter.app.MediaRouteChooserDialog { *; }
-keep class androidx.mediarouter.media.MediaRouteSelector { *; }
-keep class androidx.mediarouter.media.MediaRouteSelector$Builder { *; }
-keep class androidx.mediarouter.media.MediaRouter { *; }
-keep class androidx.mediarouter.media.MediaRouter$RouteInfo { *; }
-keep class androidx.compose.runtime.internal.ComposableLambda* { *; }
-keep class androidx.compose.runtime.Composer* { *; }

# NewPipeExtractor (YouTube / YouTube Music) — JSON parser + JavaScript engine used for deobfuscation.
-keep class com.grack.nanojson.** { *; }
-dontwarn com.grack.nanojson.**
-dontwarn javax.script.**
-dontwarn java.beans.**

# ---- Hardening ----
# Strip verbose/debug/info logging from release builds (no internal state in logcat).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# ---- Universal sources (Aniyomi / Mihon / JavaScript / home servers)
# Aniyomi/Mihon extension APKs are loaded at runtime and link against these API classes by name.
-keep class eu.kanade.tachiyomi.** { *; }
-keep class tachiyomi.** { *; }
-keep class mihon.** { *; }
-keep class uy.kohesive.injekt.** { *; }
# Generic type tokens. Injekt's inline `addSingleton` / `addSingletonFactory` / `get` / `injectLazy`
# create anonymous `FullTypeReference<T>` subclasses in the *calling* package (e.g.
# TachiyomiRuntime$init$$inlined$addSingleton$1). R8 full mode drops the generic `Signature` of
# classes that aren't kept and may merge them into one class; Injekt then reads a raw
# `getGenericSuperclass()` and throws "Internal error: TypeReference constructed without actual type
# information" — the v1.5.0 manga extension install failure (release builds only). Keep every
# token subclass (name may still be obfuscated) together with its Signature attribute.
-keep,allowobfuscation,allowshrinking class * extends uy.kohesive.injekt.api.FullTypeReference
-keep,allowobfuscation,allowshrinking class * implements uy.kohesive.injekt.api.TypeReference
-keep,allowobfuscation,allowshrinking class * extends com.fasterxml.jackson.core.type.TypeReference
-keep,allowobfuscation,allowshrinking class * extends com.google.gson.reflect.TypeToken
# extensions-lib 1.6 (Keiyoushi): QuickJS API (app.cash.quickjs, on dokar QuickJS), zstd/brotli decoding, WebView boundary
-keep class app.cash.quickjs.** { *; }
-keep class com.squareup.zstd.** { *; }
-keep class org.brotli.** { *; }
# r75 bundle parity: Mihon's image decoder (ca.mpreg:imagedecoder). Extensions call its Companion.open$default, which
# the app itself never uses (the library's own rules keep ImageDecoder and Frame only).
-keep class ca.mpreg.imagedecoder.** { *; }
# r75 bundle parity: libarchive for extensions (its own rules keep the same; stated here so it never depends on them).
-keep class me.zhanghai.android.libarchive.** { *; }
# r75 bundle parity: Cronet API and providers for plugins (the app never calls them; providers are found by class name).
-keep class org.chromium.net.** { *; }
-keep class com.google.android.gms.net.** { *; }
-dontwarn org.chromium.net.**
-keep class org.chromium.support_lib_boundary.** { *; }
-keep class rx.** { *; }
-dontwarn rx.**
-keep class fi.iki.elonen.** { *; }
# QuickJS (JavaScript sources) binds Kotlin functions by reflection-free JNI names.
-keep class com.dokar.quickjs.** { *; }
# SMB client and its crypto dependencies.
-keep class com.hierynomus.** { *; }
-keep class net.engio.** { *; }
-dontwarn com.hierynomus.**
-dontwarn net.engio.**
-dontwarn org.bouncycastle.**
-dontwarn javax.el.**
-dontwarn org.slf4j.**
# Our @Serializable models used by backup and the source bridges.
-keepclassmembers class dev.asfakul.yumeiro.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class dev.asfakul.yumeiro.widget.ContinueWidget { <init>(); }

# NextLib FFmpeg decoders: JNI looks these up by name.
-keep class io.github.anilbeesetti.nextlib.media3ext.ffdecoder.** { *; }
-keep class androidx.media3.decoder.SimpleDecoderOutputBuffer { *; }
-keep class androidx.media3.decoder.DecoderInputBuffer { *; }

# ---- F-02 / ADR-052: TDLib (Telegram login) ----
# libtdjsonjava.so's JNI_OnLoad registers its natives against these classes by name.
-keep class org.drinkless.tdlib.JsonClient { *; }
-keep interface org.drinkless.tdlib.JsonClient$LogMessageHandler { *; }

# B-31 (ADR-053): libtorrent4j's SWIG layer is called from native code by name (alerts, callbacks).
-keep class org.libtorrent4j.swig.** { *; }
-keep class org.libtorrent4j.** { *; }
-dontwarn org.libtorrent4j.**

# r58 item 33: the WireGuard tunnel library calls into Go through JNI (libwg-go.so); keep its backend as written.
-keep class com.wireguard.android.backend.** { *; }
-keep class com.wireguard.config.** { *; }
-keep class com.wireguard.crypto.** { *; }

# #109 item 5: Vosk calls its native library through JNA, which looks classes and members up by name.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
-dontwarn java.awt.**

# Item 70: the app-wide coroutine handler is found by ServiceLoader (META-INF/services), never by a direct reference.
-keep class dev.asfakul.yumeiro.diagnostics.CoroutineCrashRecorder { <init>(); }

# MPV native player: libplayer.so looks up MPV callbacks by name via JNI.
-keep class is.xyz.mpv.** { *; }
