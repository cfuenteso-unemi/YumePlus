import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  // Item 59: jsoup selectXpath on Android (build-logic/.../JsoupW3cDoctypeFix.kt). Covered by JsoupXpathAndroidDeviceTest.
  id("yumeiro.jsoup-doctype-fix")
}

// r52 B1 (P3): code coverage is a report, not a gate, and stays out of the PR checks. Kover is applied only when
// -Pyumeiro.coverage=true is passed (coverage.yml, weekly + manual); every other build is unchanged.
if (providers.gradleProperty("yumeiro.coverage").orNull == "true") {
  pluginManager.apply("org.jetbrains.kotlinx.kover")
}

// ---------------------------------------------------------------------------------------------
// Version — single source of truth lives in /version.properties (bumped by the Release workflow)
// ---------------------------------------------------------------------------------------------
val versionProps = Properties().apply {
  rootProject.file("version.properties").inputStream().use { load(it) }
}
val appVersionName: String = versionProps.getProperty("VERSION_NAME")
val appVersionCode: Int = versionProps.getProperty("VERSION_CODE").toInt()

// ---------------------------------------------------------------------------------------------
// Constant release keystore
//
// Every release MUST be signed with the same keystore, otherwise Android refuses to install the
// update over the existing app. The keystore is NEVER generated on the fly:
//   * CI:    decoded from the encrypted GitHub secret MT_KEYSTORE_BASE64 (see release.yml)
//   * Local: referenced from the git-ignored file /keystore.properties (see keystore.properties.example)
// If neither is present, release builds are produced UNSIGNED instead of with a random key.
// ---------------------------------------------------------------------------------------------
val keystoreProps = Properties().apply {
  val f = rootProject.file("keystore.properties")
  if (f.exists()) f.inputStream().use { load(it) }
}

fun secret(envName: String, propName: String): String? =
  System.getenv(envName)?.takeIf { it.isNotBlank() }
    ?: keystoreProps.getProperty(propName)?.takeIf { it.isNotBlank() }

val releaseStoreFile = secret("MT_KEYSTORE_PATH", "storeFile")
val releaseStorePassword = secret("MT_KEYSTORE_PASSWORD", "storePassword")
val releaseKeyAlias = secret("MT_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = secret("MT_KEY_PASSWORD", "keyPassword")
val hasReleaseSigning = listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
  .all { it != null } && rootProject.file(releaseStoreFile!!).exists()

// ---------------------------------------------------------------------------------------------
// In-app updater configuration (GitHub Releases)
// ---------------------------------------------------------------------------------------------
val updateRepoOwner = secret("MT_UPDATE_REPO_OWNER", "updateRepoOwner") ?: "cfuenteso-unemi"
val configuredUpdateRepo = secret("MT_UPDATE_REPO_NAME", "updateRepoName")
val updateRepoName = when {
    updateRepoOwner.equals("cfuenteso-unemi", ignoreCase = true) &&
        (configuredUpdateRepo == null || configuredUpdateRepo.equals("yumeirofork", ignoreCase = true)) -> "YumePlus"
    else -> configuredUpdateRepo ?: "YumePlus"
}

// Optional read-only token so the updater keeps working once the repository becomes private.
// It is injected at build time only (never committed) and lightly obfuscated in the binary.
val updaterToken = secret("MT_UPDATER_TOKEN", "updaterToken") ?: ""
// ADR-013: a GitHub token is a true secret and the release repository is public, so no release or
// preview APK may carry one. Debug builds of a private fork still can.
if (updaterToken.isNotBlank() && gradle.startParameter.taskNames.any { it.contains("release", true) || it.contains("preview", true) }) {
  throw GradleException("MT_UPDATER_TOKEN is set: a GitHub token must never ship in a release or preview APK (ADR-013)")
}
val obfuscationKey = (appVersionCode * 31 + 0x5A) and 0xFF
// SHA-256 of the official release signing certificate. The app compares its own signature
// against it at runtime (IntegrityGuard) so re-signed / repackaged copies are flagged.
val officialCertSha = rootProject.file(".github/release-signing-cert.sha256")
  .takeIf { it.exists() }?.readText()?.trim()?.lowercase()?.filter { it in "0123456789abcdef" } ?: ""
val obfuscatedCert = officialCertSha.toByteArray(Charsets.US_ASCII)
  .mapIndexed { i, b -> (b.toInt() xor ((obfuscationKey + i * 7) and 0xFF)) }.joinToString(",")
val obfuscatedToken = updaterToken.toByteArray(Charsets.UTF_8)
  .joinToString(",") { ((it.toInt() xor obfuscationKey) and 0xFF).toString() }

/**
 * Keeps only characters that are safe inside a BuildConfig string literal. Client IDs may be
 * base64url (letters, digits, `-`, `_`; Trakt IDs since 2026-10, LRCLIB app IDs) or JWTs (`.`; TMDB
 * read tokens), so only quotes, backslashes, spaces and other punctuation are dropped. Stripping `-`
 * and `_` (the old `isLetterOrDigit` filter) turned a valid Trakt ID into one Trakt rejects with 401.
 */
/**
 * Firebase Cloud Messaging *client* config (never the service account — that lives only in the
 * Worker as a secret). Read from an untracked app/google-services.json (picks the client whose
 * package matches each build type) or from Gradle properties / environment variables. Blank values
 * turn push off; the app still builds and runs. App ids contain ':' so they get their own filter.
 */
fun fcmSafe(value: String): String = value.trim().filter { it.isLetterOrDigit() || it in "-_.:" }
val fcmJson: Map<String, Any?>? = rootProject.file("app/google-services.json").takeIf { it.exists() }
  ?.let { @Suppress("UNCHECKED_CAST") (groovy.json.JsonSlurper().parse(it) as? Map<String, Any?>) }
@Suppress("UNCHECKED_CAST")
fun fcmFromJson(pkg: String): Pair<String, String>? {
  val clients = fcmJson?.get("client") as? List<Map<String, Any?>> ?: return null
  val c = clients.firstOrNull { ((it["client_info"] as? Map<String, Any?>)?.get("android_client_info") as? Map<String, Any?>)?.get("package_name") == pkg } ?: return null
  val appId = (c["client_info"] as? Map<String, Any?>)?.get("mobilesdk_app_id") as? String ?: return null
  val key = ((c["api_key"] as? List<Map<String, Any?>>)?.firstOrNull())?.get("current_key") as? String ?: ""
  return appId to key
}
fun fcmProp(prop: String, env: String): String = providers.gradleProperty(prop).orNull ?: System.getenv(env) ?: ""
val fcmProjectInfo = fcmJson?.get("project_info") as? Map<*, *>
val fcmProjectId: String = fcmSafe(fcmProp("fcmProjectId", "YUMEIRO_FCM_PROJECT_ID").ifBlank { fcmProjectInfo?.get("project_id") as? String ?: "" })
val fcmSenderId: String = fcmSafe(fcmProp("fcmSenderId", "YUMEIRO_FCM_SENDER_ID").ifBlank { fcmProjectInfo?.get("project_number") as? String ?: "" })
/** (appId, apiKey) for a package; props/env override the JSON, so CI needs no file. */
fun fcmClient(pkg: String, suffix: String): Pair<String, String> {
  // A Firebase project often registers only the store package. Preview/debug builds then reuse that
  // client (same project, same key): their topics are channel-prefixed (`preview-…`, `debug-…`), so a
  // test build never receives or sends real-user broadcasts. A dedicated client always wins.
  val json = fcmFromJson(pkg) ?: fcmFromJson("dev.asfakul.yumeiro")
  val appId = fcmProp("fcmAppId$suffix", "YUMEIRO_FCM_APP_ID${suffix.uppercase().let { if (it.isEmpty()) "" else "_$it" }}").ifBlank { json?.first ?: "" }
  val key = fcmProp("fcmApiKey", "YUMEIRO_FCM_API_KEY").ifBlank { json?.second ?: "" }
  return fcmSafe(appId) to fcmSafe(key)
}

fun buildConfigSafe(value: String): String = value.trim().filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }

/**
 * R28 item 36 (unified channels): Stable and Beta are ONE app, `dev.asfakul.yumeiro`, signed with the same key.
 * `yumeiro.channel=beta` (gradle.properties on beta-main) only marks the build as a Beta build (BuildConfig.UPDATE_CHANNEL);
 * which releases the updater offers is the user's "Beta updates" switch (off by default).
 * `yumeiro.legacyBetaBridge=true` builds the last update of the old separate Beta app (`dev.asfakul.yumeiro.beta`): it
 * hands its data to the unified app (MigrationExportProvider) and then can be removed. Nothing else uses the `.beta` id.
 */
val updateChannel: String = if (providers.gradleProperty("yumeiro.channel").orNull?.trim() == "beta") "beta" else "stable"
val legacyBetaBridge: Boolean = providers.gradleProperty("yumeiro.legacyBetaBridge").orNull?.trim() == "true"
val releasePackage: String = if (legacyBetaBridge) "dev.asfakul.yumeiro.beta" else "dev.asfakul.yumeiro"

/**
 * R28 item 36: one versionCode line for both channels, so moving between them never needs a downgrade.
 * version.properties keeps the small Stable counter N; the app's versionCode is N * 10000 + 9000 for Stable and
 * N * 10000 + run (run < 9000) for the Betas of that version (release-beta.yml writes that number itself).
 * So: Betas of 2.4.0 < Stable 2.4.0 < Betas of 2.5.0 < Stable 2.5.0. Numbers ≥ 10000 are taken as they are.
 */
val effectiveVersionCode: Int = if (appVersionCode < 10_000) appVersionCode * 10_000 + 9_000 else appVersionCode

val onlyArm64 = providers.gradleProperty("yumeiro.onlyArm64").orNull == "true"
val yumeiroAbis = if (onlyArm64) listOf("arm64-v8a") else listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
val abiSplits = providers.gradleProperty("yumeiro.abiSplits").orNull == "true"

android {
  namespace = "dev.asfakul.yumeiro"
  compileSdk { version = release(37) }

  // r75 (owner, 25 Dec): a language may ship partly translated; Android shows the English (values/) string for
  // anything it lacks, as apps translated on Weblate do. GroupSLocalizationTest guards what does ship (coverage
  // floor, placeholders, plural forms, no unknown keys) instead of MissingTranslation.
  lint { disable += "MissingTranslation" }

  defaultConfig {
    applicationId = "dev.asfakul.yumeiro"
    // Round 13: phones need Android 9 (API 28); Yumeiro TV keeps Android 7.0 (API 24) for TV boxes
    // and Fire TV sticks (Fire OS 6 = Android 7.1), set on the tv flavor below. API 26–28 calls
    // stay guarded (OsCompat, PipController, Privacy); java.time is desugared.
    minSdk = 28
    targetSdk = 37 // Android 17
    versionCode = effectiveVersionCode
    versionName = appVersionName
    // R28 item 36: the bridge build of the old separate Beta app keeps that app's id; every other build is the one app.
    applicationIdSuffix = ".forkbycarl"
    // Round 13: one universal APK with native code for every Android processor. With E3 ABI splits
    // on (-Pyumeiro.abiSplits=true) the processors come from splits.abi instead (AGP rejects both).
    if (!abiSplits) ndk { abiFilters += yumeiroAbis }

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    buildConfigField("String", "UPDATE_REPO_OWNER", "\"$updateRepoOwner\"")
    buildConfigField("String", "UPDATE_REPO_NAME", "\"$updateRepoName\"")
    buildConfigField("String", "UPDATE_CHANNEL", "\"$updateChannel\"")
    buildConfigField("boolean", "LEGACY_BETA_BRIDGE", "$legacyBetaBridge")
    // The old Beta app's id for this build type (".beta" + the build type's suffix), read by LegacyBetaMigration.
    buildConfigField("String", "LEGACY_BETA_PACKAGE", "\"dev.asfakul.yumeiro.beta\"")
    manifestPlaceholders["legacyBetaPackage"] = "dev.asfakul.yumeiro.beta"
    manifestPlaceholders["unifiedPackage"] = "dev.asfakul.yumeiro.forkbycarl"
    manifestPlaceholders["migrationExport"] = "$legacyBetaBridge"
    buildConfigField("int[]", "UPDATER_TOKEN_BYTES", "new int[]{$obfuscatedToken}")
    buildConfigField("int", "UPDATER_TOKEN_KEY", "$obfuscationKey")
    buildConfigField("int[]", "INTEGRITY_BYTES", "new int[]{$obfuscatedCert}")
    // OAuth client ids for AniList / MyAnimeList sync (public ids, not secrets). Set them as
    // Gradle properties or CI env vars; users can also enter their own in Settings.
    val anilistClient = (providers.gradleProperty("anilistClientId").orNull ?: System.getenv("ANILIST_CLIENT_ID") ?: "").let(::buildConfigSafe)
    val malClient = (providers.gradleProperty("malClientId").orNull ?: System.getenv("MAL_CLIENT_ID") ?: "").let(::buildConfigSafe)
    buildConfigField("String", "ANILIST_CLIENT_ID", "\"$anilistClient\"")
    buildConfigField("String", "MAL_CLIENT_ID", "\"$malClient\"")
    // r75 Q1: MangaBaka public OAuth client (PKCE, no secret). Empty = only a personal access token works.
    val mangabakaClient = (providers.gradleProperty("mangabakaClientId").orNull ?: System.getenv("MANGABAKA_CLIENT_ID") ?: "").let(::buildConfigSafe)
    buildConfigField("String", "MANGABAKA_CLIENT_ID", "\"$mangabakaClient\"")
    // Trakt (movies / shows tracking): free API app from trakt.tv/oauth/applications. Optional.
    val traktClient = (providers.gradleProperty("traktClientId").orNull ?: System.getenv("TRAKT_CLIENT_ID") ?: "").let(::buildConfigSafe)
    // ADR-013: no Trakt client secret in the APK. Trakt: "The Client Secret is deprecated for user
    // sign-in and should only be used server to server"; device sign-in works with the id alone.
    // A user's own Trakt app (Settings) may still carry its own secret.
    buildConfigField("String", "TRAKT_CLIENT_ID", "\"$traktClient\"")
    // ADR-013: Kitsu has no app registration; its password grant works with no client fields, so
    // the build carries no Kitsu credential (Kitsu.kt).
    // Free API keys for Simkl (tracking), Last.fm (scrobbling), LRCLIB (lyrics) and OpenSubtitles. All optional (features hide or ask for the user's own key when blank); never committed.
    fun optionalKey(prop: String, env: String) = (providers.gradleProperty(prop).orNull ?: System.getenv(env) ?: "").let(::buildConfigSafe)
    buildConfigField("String", "SIMKL_CLIENT_ID", "\"${optionalKey("simklClientId", "SIMKL_CLIENT_ID")}\"")
    buildConfigField("String", "LASTFM_API_KEY", "\"${optionalKey("lastfmApiKey", "LASTFM_API_KEY")}\"")
    // SEC-LFM (ADR-048): no Last.fm shared secret in the APK; Yumeiro Cloud signs the built-in key's calls.
    buildConfigField("String", "LRCLIB_APP_ID", "\"${optionalKey("lrclibAppId", "LRCLIB_APP_ID")}\"")
    buildConfigField("String", "OPENSUBTITLES_API_KEY", "\"${optionalKey("opensubtitlesApiKey", "OPENSUBTITLES_API_KEY")}\"")
    // F-02 login (owner decision 2026-11-21): Telegram app id / hash for TDLib sign-in. Repo secrets
    // YUMEIRO_TG_API_ID / YUMEIRO_TG_API_HASH; blank = Telegram sign-in hidden. Never committed.
    buildConfigField("String", "TG_API_ID", "\"${optionalKey("tgApiId", "YUMEIRO_TG_API_ID")}\"")
    buildConfigField("String", "TG_API_HASH", "\"${optionalKey("tgApiHash", "YUMEIRO_TG_API_HASH")}\"")
    // Yumeiro Cloud (server/): host of the tiny wake-up server. Blank turns the feature off.
    buildConfigField("String", "CLOUD_HOST", "\"${(providers.gradleProperty("cloudHost").orNull ?: System.getenv("YUMEIRO_CLOUD_HOST") ?: "api.yumeiro.click").let(::buildConfigSafe)}\"")

    // R28 item 8: second hub host, asked only when the main one fails (an older Worker that lacks /discover,
    // /providers or a shelf answers 404/400). Blank turns it off.
    buildConfigField("String", "CLOUD_HUB_FALLBACK", "\"${(providers.gradleProperty("cloudHubFallback").orNull ?: System.getenv("YUMEIRO_CLOUD_HUB_FALLBACK") ?: "yumeiro-cloud-beta.yumeiro.workers.dev").let(::buildConfigSafe)}\"")

    // Push (FCM). Per-build-type app id/key are set in buildTypes below.
    buildConfigField("String", "FCM_PROJECT_ID", "\"$fcmProjectId\"")
    buildConfigField("String", "FCM_SENDER_ID", "\"$fcmSenderId\"")
  }

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = rootProject.file(releaseStoreFile!!)
        storePassword = releaseStorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
        enableV1Signing = true // not needed on API 24+ (TV minSdk 24, phone 28); kept for older tooling
        enableV2Signing = true
        enableV3Signing = true // enables future key rotation
      }
    }
  }

  buildTypes {
    release {
      // R8 code + resource shrinking: ~85% smaller APK (faster update downloads).
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = if (hasReleaseSigning) signingConfigs.getByName("release") else null
      buildConfigField("boolean", "AUTO_UPDATE_CHECK", "true")
      fcmClient(releasePackage, "").let { (id, key) ->
        buildConfigField("String", "FCM_APP_ID", "\"$id\"")
        buildConfigField("String", "FCM_API_KEY", "\"$key\"")
      }
      buildConfigField("String", "PUSH_CHANNEL", "\"release\"")
    }
    // Round 8: an R8-optimised build for owner / tester try-outs before a release. Same code as
    // release, but it installs next to the store app (".preview"), is signed with the local debug
    // key and never checks for updates, so it can't replace or update a real install.
    create("preview") {
      initWith(getByName("release"))
      applicationIdSuffix = ".preview"
      versionNameSuffix = "-preview"
      buildConfigField("String", "LEGACY_BETA_PACKAGE", "\"dev.asfakul.yumeiro.beta.preview\"")
      manifestPlaceholders["legacyBetaPackage"] = "dev.asfakul.yumeiro.beta.preview"
      manifestPlaceholders["unifiedPackage"] = "dev.asfakul.yumeiro.forkbycarl.preview"
      signingConfig = signingConfigs.getByName("debug")
      matchingFallbacks += listOf("release")
      buildConfigField("boolean", "AUTO_UPDATE_CHECK", "false")
      fcmClient("dev.asfakul.yumeiro.preview", "Preview").let { (id, key) ->
        buildConfigField("String", "FCM_APP_ID", "\"$id\"")
        buildConfigField("String", "FCM_API_KEY", "\"$key\"")
      }
      buildConfigField("String", "PUSH_CHANNEL", "\"preview\"")
      // X2-1: baseline profile generation (macrobenchmark.yml what=profile, -Pyu.profileGen=true)
      // needs real class/method names, or the rules (`La41;`) match nothing in a later build. R8
      // still shrinks; the release type and normal preview builds are unchanged.
      if (providers.gradleProperty("yu.profileGen").orNull == "true") proguardFile("proguard-profilegen.pro")
    }
    debug {
      // Debug builds install side-by-side with the release app and never replace it.
      applicationIdSuffix = ".debug"
      versionNameSuffix = "-debug"
      buildConfigField("String", "LEGACY_BETA_PACKAGE", "\"dev.asfakul.yumeiro.beta.debug\"")
      manifestPlaceholders["legacyBetaPackage"] = "dev.asfakul.yumeiro.beta.debug"
      manifestPlaceholders["unifiedPackage"] = "dev.asfakul.yumeiro.forkbycarl.debug"
      buildConfigField("boolean", "AUTO_UPDATE_CHECK", "false")
      fcmClient("dev.asfakul.yumeiro.debug", "Debug").let { (id, key) ->
        buildConfigField("String", "FCM_APP_ID", "\"$id\"")
        buildConfigField("String", "FCM_API_KEY", "\"$key\"")
      }
      buildConfigField("String", "PUSH_CHANNEL", "\"debug\"")
    }
  }

  // Round 12 (1.7.0): the phone app and the TV app are two separate builds. They share the code and
  // the package name (one is installed per device, data and updates carry over), but each has its
  // own manifest (no Leanback launcher on phones; Leanback, banner, no picture-in-picture on TVs),
  // its own tuning (BuildConfig.IS_TV_APP) and its own release files, so a phone never downloads
  // the TV build and the other way round. See docs/TV-AND-PHONE.md.
  flavorDimensions += "device"
  productFlavors {
    create("mobile") {
      dimension = "device"
      isDefault = true
      buildConfigField("boolean", "IS_TV_APP", "false")
      buildConfigField("String", "EDITION", "\"phone\"")
    }
    create("tv") {
      dimension = "device"
      minSdk = 24
      buildConfigField("boolean", "IS_TV_APP", "true")
      buildConfigField("String", "EDITION", "\"tv\"")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    // java.time & co. on Android 7 (our code, NewPipe's extractor and CloudStream use them).
    isCoreLibraryDesugaringEnabled = true
  }

  // Round 13: each edition ships as ONE universal APK (phone and TV) with native libraries for
  // arm64-v8a, armeabi-v7a, x86 and x86_64 (see ndk.abiFilters).
  // E3 (kill switch: Gradle property yumeiro.abiSplits, off by default): also build one smaller
  // APK per processor next to the universal one. ADR-054: every APK keeps the SAME versionCode
  // (we sideload, Play's unique-code rule does not apply), so the switch can be turned off again
  // without stranding anyone on a higher code; the updater picks the device's processor file
  // first and the universal file otherwise (GitHubReleaseClient.parseRelease).
  splits {
    abi {
      isEnable = abiSplits
      reset()
      include(*yumeiroAbis.toTypedArray())
      isUniversalApk = true
    }
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      // Small machines (2 cores / 8 GB) ran the Robolectric JVM out of memory. Opt in with
      // -Pyumeiro.lowMemTests=true to cap the heap and recycle the test JVM.
      if (providers.gradleProperty("yumeiro.lowMemTests").orNull == "true") {
        all { it.maxHeapSize = "1600m"; it.setForkEvery(25) }
      } else {
        // 2.1.0: with about 400 test classes one JVM on Gradle's default 512 MB heap ran out of memory
        // (CI 45047538777: OutOfMemoryError, then a hang). Give it room and start a fresh JVM now and then.
        all { it.maxHeapSize = "3g"; it.setForkEvery(150) }
      }
      // Live network tests (Yumeiro Drama tap-to-play): -Pyumeiro.live=true.
      if (providers.gradleProperty("yumeiro.live").orNull == "true") {
        all { it.systemProperty("yumeiro.live", "true") }
      }
    }
  }

  packaging {
    resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    jniLibs {
      // Round 13: FFmpeg (NextLib) ships for all four ABIs, so x86 / x86_64 devices (Chromebooks,
      // emulators, some TV boxes) get the same decoders as ARM phones. Size is not a concern.
      // Compressed in the APK.
      useLegacyPackaging = true
      // r77: with ABI splits on, ndk.abiFilters is off, so the universal APK took every ABI a library ships. JNA
      // 5.18.1 (vosk, #109 item 5) also ships armeabi, mips and mips64, which Android dropped and Yumeiro does not
      // support; the release's ABI check refused the APK. Keep the universal APK to the same four ABIs as the splits.
      excludes += setOf("**/armeabi/*.so", "**/mips/*.so", "**/mips64/*.so")
    }
  }

  dependenciesInfo {
    // Don't embed the (Google-encrypted) dependency block: we ship via GitHub, not Play.
    includeInApk = false
    includeInBundle = false
  }
}

// r64: NextLib's AAR without its FFmpeg libraries (libmpv brings the same FFmpeg ABI line).
// Built from the upstream artifact at build time: no binaries in git.
val nextlibFfmpegLibs = setOf("libavcodec.so", "libavutil.so", "libswresample.so", "libswscale.so")
val nextlibNoFfmpeg = layout.buildDirectory.file("nextlib-noffmpeg/nextlib-media3ext-noffmpeg.aar")
val stripNextlibFfmpeg = tasks.register("stripNextlibFfmpeg") {
  val upstream = configurations.detachedConfiguration(
    libs.nextlib.media3ext.get().let { d -> dependencies.create("${d.module.group}:${d.module.name}:${d.versionConstraint.requiredVersion}@aar") },
  ).apply { isTransitive = false }.let { project.files(it) } // a plain file collection: configuration-cache safe
  val drop = nextlibFfmpegLibs
  val out = nextlibNoFfmpeg
  inputs.files(upstream)
  outputs.file(out)
  doLast {
    val target = out.get().asFile
    target.parentFile.mkdirs()
    var dropped = 0
    ZipFile(upstream.singleFile).use { zin ->
      ZipOutputStream(target.outputStream()).use { zout ->
        for (entry in zin.entries()) {
          if (entry.name.startsWith("jni/") && entry.name.substringAfterLast('/') in drop) { dropped++; continue }
          zout.putNextEntry(ZipEntry(entry.name))
          if (!entry.isDirectory) zin.getInputStream(entry).use { it.copyTo(zout) }
          zout.closeEntry()
        }
      }
    }
    // 4 libraries x 4 ABIs; anything else means the upstream layout changed: stop instead of shipping two FFmpegs.
    check(dropped == 16) { "NextLib layout changed: dropped $dropped FFmpeg libraries, expected 16" }
  }
}

// r70 (TV api24 run 51363597926): libmpv's FreeType must not pick up Android 7's private HarfBuzz at run time
// (SIGSEGV on the first subtitle). Same-length rename of its one lookup string in the merged libmpv.so of every
// ABI; see build-logic LibmpvHarfbuzzFix. Fails the build when libmpv's layout changes (review on every upgrade).
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("NativeLibs") }.configureEach {
  doLast {
    // Every ABI that is packaged (patchTree checks each file); test-only APKs have no libmpv.
    outputs.files.files.filter { it.isDirectory }.forEach { dev.asfakul.gradlefix.LibmpvHarfbuzzFix.patchTree(it) }
  }
}

dependencies {
  // 22-Dec item 74: pure core modules (no Android, no feature code).
  implementation(project(":core-common"))
  implementation(project(":core-error"))
  implementation(project(":core-circuit-breaker"))
  implementation(project(":core-diagnostics"))
  implementation(project(":core-metrics"))
  implementation(project(":core-network"))
  coreLibraryDesugaring(libs.desugar.jdk.libs)
  // Security floor for vulnerable transitive libraries (OSV scan, 2026-11-07).
  constraints {
    implementation("org.jsoup:jsoup:1.24.1") { because("GHSA-65r4-943x-97jj, GHSA-pmhh-3w7g-xqp8 (via CloudStream library)") }
    implementation("com.google.guava:guava:33.8.0-android") { because("GHSA-xxph-c9ww-hj94 (via Media3)") }
  }
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.ui.text.google.fonts) // r62 manga lane: translated text fonts
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.haze)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.core.ktx)
  // CloudStream extensions build their settings screens with AppCompat / Fragment / Material views.
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.fragment.ktx)
  implementation(libs.google.material)
  implementation(libs.androidx.preference.ktx)
  implementation(libs.androidx.recyclerview)
  implementation(libs.androidx.webkit)
  implementation(libs.androidx.work.runtime.ktx)
  // UnifiedPush (Apache-2.0): optional free push through ntfy or any distributor, no Google services.
  // Tink's full protobuf runtime clashes with protobuf-lite and isn't needed for Web Push.
  implementation(libs.unifiedpush.connector) { exclude(group = "com.google.protobuf", module = "protobuf-java") }
  // Installs the baseline profiles bundled with Compose/Media3 on sideloaded APKs → smoother frames.
  implementation(libs.androidx.profileinstaller)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  // CloudStream extensions look up NavHostFragment; keep the class available to them.
  implementation(libs.androidx.navigation.fragment)
  implementation(libs.coil.compose)
  implementation(libs.coil.svg) // NB14-OB1: SVG channel logos
  implementation(libs.zxing.core) // r31 §11: Telegram QR sign-in (Apache-2.0)

  // Media3
  implementation(libs.media3.exoplayer)
  implementation(libs.media3.ui)
  implementation(libs.media3.session)
  implementation(libs.media3.common)
  implementation(libs.media3.database) // r48 item 15: YouTube Music song cache index
  implementation(libs.media3.exoplayer.hls)
  implementation(libs.media3.exoplayer.dash)
  implementation(libs.media3.exoplayer.smoothstreaming)
  implementation(libs.media3.exoplayer.rtsp)
  // Round 13: GPU video effects (Anime4K-style line and detail enhancement).
  implementation(libs.media3.effect)
  // ADR-022: Media3 MP4 writer and file reader for the video+audio join on Android 7–8.1 (TV).
  implementation(libs.media3.muxer)
  implementation(libs.media3.inspector)
  // #109 item 5: auto subtitles. Transformer reads any playable video's audio; Vosk recognises speech on the device.
  implementation(libs.media3.transformer)
  implementation(libs.vosk.android)
  // OkHttp data source: one HTTP stack for probing, playlists and playback, with DNS fallback / DoH.
  implementation(libs.media3.datasource.okhttp)
  // FFmpeg audio fallback: AC-3 / E-AC-3 / DTS / TrueHD / Opus / Vorbis tracks the phone can't decode played silent.
  // r64 (dual engine): one FFmpeg for both engines. NextLib's media3ext glue + libass stay; its own
  // libavcodec / libavutil / libswresample / libswscale are dropped (see stripNextlibFfmpeg below) so
  // the copies from libmpv load for both. Same ABI line (LIBAVCODEC_63, LIBAVUTIL_61,
  // LIBSWRESAMPLE_7, LIBSWSCALE_10); every symbol libmedia3ext.so needs is exported on all 4 ABIs.
  implementation(files(nextlibNoFfmpeg).builtBy(stripNextlibFfmpeg))
  // Media3 · exoplayer is already above; NextLib's own POM adds nothing else that is missing.
  // r64: the 2nd playback engine (libmpv + FFmpeg 8 + libass + libplacebo). Wrapper MIT, natives GPL
  // (fine with Yumeiro's GPL-3.0). Used when Media3 can't play a file (player/mpv/MpvPlayer).
  implementation(libs.mpv.android.lib)
  implementation(libs.okhttp)
  implementation(libs.okhttp.dnsoverhttps)
  implementation(libs.okhttp.brotli)
  implementation(libs.okhttp.zstd)
  // r58 item 33: Conscrypt (TLS 1.3 and current ciphers on Android 7–9) and the user's own WireGuard config.
  implementation(libs.conscrypt.android)
  implementation(libs.wireguard.tunnel)

  // Online: runs CloudStream-compatible extensions (MainAPI providers / extractors).
  implementation(libs.cloudstream.library)
  // Rhino already ships at runtime with the CloudStream library; compile against it for the
  // restored Vidguard extractor (com/lagradost/cloudstream3/extractors/Vidguard.kt).
  compileOnly(libs.rhino)
  implementation(libs.cast.framework) // Chromecast
  // Push: Firebase Cloud Messaging only. Initialised by hand from BuildConfig (no google-services
  // plugin, no Analytics); a build without FCM config simply runs with push off.
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.messaging)
  // F-11 (ADR-044): manga page translation on the device (ML Kit). OCR bundled, translation packs on demand.
  implementation(libs.mlkit.text.latin)
  implementation(libs.mlkit.text.japanese)
  implementation(libs.mlkit.text.chinese)
  implementation(libs.mlkit.text.korean)
  implementation(libs.mlkit.translate)
  implementation(libs.androidx.mediarouter)
  implementation(libs.jackson.module.kotlin) // same Jackson the CloudStream library already ships; extensions use it
  implementation(libs.nicehttp) // CloudStream's `app` HTTP helper, wired to our OkHttp client
  // YouTube / YouTube Music (no login). The CloudStream library already pulls an older NewPipeExtractor
  // under the lowercase "teamnewpipe" group; the substitution below makes both resolve to one copy.
  implementation(libs.newpipe.extractor)

  // Aniyomi (anime) and Mihon (manga) extensions: their source API is vendored under eu.kanade.tachiyomi
  // (Apache-2.0, see NOTICE); these are the libraries those extensions expect the host app to provide.
  implementation(libs.injekt)
  implementation(libs.rxjava)
  implementation(libs.nanohttpd)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.libtorrent4j) // B-31 (ADR-053) Java part; TV pinned to 2.1.0-38 below
  implementation(libs.kotlinx.serialization.json.okio)
  implementation(libs.kotlinx.serialization.protobuf)
  // Mangayomi-style JavaScript sources
  implementation(libs.quickjs.kt)
  // r75 bundle parity: the image decoder Mihon gives manga extensions (ca.mpreg.imagedecoder, MIT).
  implementation(libs.imagedecoder)
  // r75 bundle parity: libarchive as Mihon gives it to extensions (me.zhanghai.android.libarchive, Apache-2.0).
  implementation(libs.libarchive)
  // r75 bundle parity: Cronet for CloudStream plugins, as CloudStream ships it, plus a provider without Play services.
  implementation(libs.play.services.cronet)
  implementation(libs.cronet.fallback)
  // #109 item 6: MiruTime Lua plugins (MIT, sandboxed in MiruLua).
  implementation(libs.luaj.jse)
  // SMB shares (home servers)
  implementation(libs.smbj)

  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)

  testImplementation(platform(libs.androidx.compose.bom))
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.test.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.okhttp.mockwebserver)
  // r62 ext: SkyStream runtime script (sky_runtime.js) checked on Rhino in unit tests.
  testImplementation(libs.rhino)

  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.compose.ui.test.junit4.accessibility)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  // NAV-2 device test: taps and system screenshots on the app's own clock (no Compose test clock).
  androidTestImplementation(libs.androidx.uiautomator)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.okhttp.mockwebserver)
  // r51 P2 item 8: LeakAssertions.assertNoLeaks() in LeakDetectionDeviceTest (weekly device check).
  androidTestImplementation(libs.leakcanary.android.instrumentation)

  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // r51 P2 item 8: LeakCanary watches destroyed activities, view models and views in debug builds only (never in
  // preview/release). Under instrumentation it does not dump on its own (JUnit is on the classpath); the device test
  // asserts instead. Its launcher icon is off (src/debug/res/values/leakcanary.xml).
  debugImplementation(libs.leakcanary.android)
  // GATE-1-RENDER: composable names in system traces of debug builds (scripts/gate-trace.pbtxt).
  debugImplementation(libs.androidx.compose.runtime.tracing)
  // PERF-A1: composable names in macrobenchmark traces of the preview build (macrobenchmark.yml what=jank-trace,
  // -Pyu.composeTrace=true together with -Pyu.profileGen=true for readable names). Never in a release.
  if (providers.gradleProperty("yu.composeTrace").orNull == "true") add("previewImplementation", libs.androidx.compose.runtime.tracing)
}

// One NewPipeExtractor on the classpath: CloudStream depends on "com.github.teamnewpipe" (lowercase),
// we use the current "com.github.TeamNewPipe" release. Same artifact, different JitPack group casing.
configurations.configureEach {
  resolutionStrategy.dependencySubstitution {
    substitute(module("com.github.teamnewpipe:NewPipeExtractor"))
      .using(module("com.github.TeamNewPipe:NewPipeExtractor:${libs.versions.newpipeExtractor.get()}"))
  }
}

// B-31 (ADR-053): libtorrent4j 2.1.0-39 needs Android 9; the TV build (Android 7) uses 2.1.0-38. The native part
// is fetched at runtime and its pin set follows LibTorrent.libtorrent4jVersion(), so each build loads its own .so.
configurations.matching { it.name.startsWith("tv") && it.name.endsWith("Classpath") }.configureEach {
  resolutionStrategy.eachDependency {
    if (requested.group == "org.libtorrent4j") {
      useVersion(libs.versions.libtorrent4jTv.get())
      because("libtorrent4j 2.1.0-39 raised minSdk to 28; the TV build runs on Android 7")
    }
  }
}

// G12 X13-1: the TV build (minSdk 24) gets Jackson 2.13.x; see libs.versions.toml (jacksonTv).
// Only tv* classpaths: the phone (minSdk 28) keeps the newer line. JacksonTvCompatTest guards it.
configurations.matching { it.name.startsWith("tv") && it.name.endsWith("Classpath") }.configureEach {
  resolutionStrategy.eachDependency {
    if (requested.group.startsWith("com.fasterxml.jackson")) {
      useVersion(libs.versions.jacksonTv.get())
      because("Jackson 2.14+ needs Android 8; the TV build runs on Android 7 (databind#4653)")
    }
  }
}

// r52: org.json:json arrives transitively in both editions; 20251224 ships GHSA-ghc9-756g-vrcv (unbounded numeric
// string DoS in JSONTokener). Force the first fixed release on every classpath (OSV gate, codeql.yml).
configurations.configureEach {
  resolutionStrategy.eachDependency {
    if (requested.group == "org.json" && requested.name == "json") {
      useVersion(libs.versions.orgJson.get())
      because("GHSA-ghc9-756g-vrcv fixed in 20260719")
    }
  }
}

// X13-6 (ADR-035): the phone build stays on one Jackson line (2.18.11, no open OSV advisories) even when a
// library asks for a newer one; the TV rule above keeps 2.13.x. JacksonPhoneVersion test in WsFBugBatch1Test.
configurations.matching { (it.name.startsWith("mobile") || it.name.startsWith("debug") || it.name.startsWith("release")) && it.name.endsWith("Classpath") }.configureEach {
  resolutionStrategy.eachDependency {
    if (requested.group.startsWith("com.fasterxml.jackson")) {
      useVersion(libs.versions.jackson.get())
      because("X13-6: the 2.19 line is unpatched; 2.18.11 is the newest patched line below the 2.20 invokeExact limit")
    }
  }
}

// r58 item 33: the JVM unit tests (Robolectric) bring their own desktop Conscrypt; the Android build of Conscrypt
// would replace its classes there and fail to load its Android-only native library (CI 50220627625).
configurations.configureEach {
  if (name.endsWith("UnitTestRuntimeClasspath")) exclude(group = "org.conscrypt", module = "conscrypt-android")
}
