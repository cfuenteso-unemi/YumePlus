package dev.asfakul.yumeiro.r36

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.profiles.Profiles
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** r36 R3 (#52 / #47 regression): everything kept per profile leaves the phone with the profile. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfileDataGoesWithItTest {
    private val ctx: android.content.Context = ApplicationProvider.getApplicationContext()

    @Test fun everyPerProfilePrefsFileIsRemovedWithItsProfile() {
        // Every Profiles.prefsName(.., "x") in the app must be in SCOPED_PREFS, or "x@p<id>" outlives the profile.
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val used = src.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            Regex("""prefsName\([^,()]*,\s*"([a-z_]+)"""").findAll(f.readText()).map { it.groupValues[1] }
        }.toSet()
        val missing = used - Profiles.SCOPED_PREFS.toSet()
        assertTrue("per-profile prefs not removed with the profile: $missing", missing.isEmpty())
    }

    @Test fun aDeletedProfileTakesItsTelegramAccount() {
        val db = File(ctx.noBackupFilesDir, "tg/p9/db").apply { mkdirs() }
        File(db, "td.binlog").writeText("x")
        val cache = File(ctx.cacheDir, "tg/p9").apply { mkdirs() }
        val other = File(ctx.noBackupFilesDir, "tg/p8/db").apply { mkdirs() }
        runBlocking { TgAccounts.forgetProfile(ctx, "p9") }
        assertFalse(File(ctx.noBackupFilesDir, "tg/p9").exists())
        assertFalse(cache.exists())
        assertTrue("another profile's account stays", other.exists())
        val remove = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
            .resolve("dev/asfakul/yumeiro/profiles/ProfileData.kt").readText().substringAfter("fun wipe(").substringBefore("\n    }\n")
        // r62 item 7: Profiles.remove / reset go through ProfileData.wipe, the one list of a profile's stores.
        assertTrue("Profiles.remove forgets the Telegram account", "TgAccounts.forgetProfile" in remove)
    }
}
