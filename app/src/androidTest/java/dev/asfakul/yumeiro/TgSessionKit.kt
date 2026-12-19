/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.online.telegram.td.TgAuthState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * r54 (root, option A): the YTG Cloud account tests use ONE real Telegram account (TG_TEST_PHONE, production DC).
 * It is signed in once in a sealed probe run (the code is relayed by the owner); the TDLib database it leaves
 * (td.binlog + its 32-byte key) is exported sealed and kept only as a GitHub secret (TG_TEST_SESSION_*). Every
 * account test run restores it ([restore]) instead of signing in.
 *
 * Files pass through the app's private files folder only (scripts/r54-tg-session.sh writes and reads them with
 * run-as). Nothing here logs a number, a code, a password, a key or session bytes: only kinds, states and sizes.
 */
object TgSessionKit {
    const val TAG = "YuCloudLogin"
    private const val PHONE = "r54phone"
    private const val BUNDLE_IN = "r54session.bin"
    private const val BUNDLE_OUT = "r54session.out"
    private const val MAGIC = 0x52353453 // "R54S"

    private fun file(ctx: Context, name: String) = File(ctx.filesDir, name)

    /** Takes the restored session put in place by the script; true when the account is signed in. */
    suspend fun restore(ctx: Context): Boolean {
        FeatureFlags.set(ctx, FeatureFlags.Flag.TELEGRAM_LOGIN, true)
        TgAccounts.useTestDc = false
        val f = file(ctx, BUNDLE_IN)
        if (!f.isFile) { Log.i(TAG, "SESSION none given"); return false }
        val (binlog, key) = try { read(f) } finally { f.delete() }
        if (!TgAccounts.installDatabase(ctx, binlog, key)) { Log.i(TAG, "SESSION key could not be sealed"); return false }
        key.fill(0)
        val s = withTimeoutOrNull(240_000) { TgAccounts.session(ctx) } ?: run { Log.i(TAG, "SESSION no TDLib"); return false }
        val st = withTimeoutOrNull(120_000) { s.state.first { it !is TgAuthState.Starting } }
        Log.i(TAG, "SESSION restored: state=${st?.javaClass?.simpleName}")
        return st == TgAuthState.Ready
    }

    /**
     * The sealed probe: signs in with the number the script put in place, asking the script for the code (and the
     * two-step password when Telegram wants one), then exports the database for the secret.
     */
    suspend fun signInAndExport(ctx: Context): String {
        check(signIn(ctx)) { "not signed in" }
        return export(ctx)
    }

    /**
     * r54 (root, 17 Dec): signs the real test account in on the production DC with the number the script put in
     * place, asking the script for the code (and the two-step password when Telegram wants one). True when Ready.
     */
    suspend fun signIn(ctx: Context): Boolean {
        FeatureFlags.set(ctx, FeatureFlags.Flag.TELEGRAM_LOGIN, true)
        TgAccounts.useTestDc = false
        val phone = file(ctx, PHONE).let { f -> (if (f.isFile) f.readText() else "").filter { it.isDigit() }.also { f.delete() } }
        check(phone.length >= 7) { "no phone given" }
        val s = withTimeoutOrNull(240_000) { TgAccounts.session(ctx) } ?: error("no TDLib session")
        var st = withTimeoutOrNull(120_000) { s.state.first { it !is TgAuthState.Starting } } ?: error("TDLib did not start")
        Log.i(TAG, "PROBE first state ${st.javaClass.simpleName}")
        if (st is TgAuthState.WaitPhone) {
            check(s.submitPhone("+$phone")) { "phone refused: " + s.error.value?.take(80) }
            st = withTimeoutOrNull(120_000) { s.state.first { it !is TgAuthState.WaitPhone } } ?: error("no code step")
        }
        repeat(6) {
            Log.i(TAG, "PROBE state ${st.javaClass.simpleName}")
            st = when (val now = st) {
                is TgAuthState.WaitCode -> step(s.state) { s.submitCode(ask(ctx, "c")) }
                // r57 SEC4: the 2-step password is never relayed to a CI run; such an account is signed in by hand.
                is TgAuthState.WaitPassword -> error("the test account has a 2-step password: sign it in by hand")
                else -> now
            }
            if (st == TgAuthState.Ready) { Log.i(TAG, "PROBE signed in"); return true }
        }
        error("sign-in ended at ${st.javaClass.simpleName}: ${s.error.value?.take(80)}")
    }

    /** Ends the session on Telegram's side (it leaves the account's Active Sessions) and wipes the local database. */
    suspend fun logOut(ctx: Context): Boolean {
        val s = withTimeoutOrNull(60_000) { TgAccounts.session(ctx) } ?: run { Log.i(TAG, "LOGOUT no session"); return false }
        if (s.state.value != TgAuthState.Ready) { Log.i(TAG, "LOGOUT not signed in (${s.state.value.javaClass.simpleName})"); return false }
        val ok = runCatching { s.logOut() }.getOrDefault(false)
        val end = withTimeoutOrNull(90_000) { s.state.first { it == TgAuthState.Closed || it == TgAuthState.WaitPhone } }
        Log.i(TAG, "LOGOUT asked=$ok end=${end?.javaClass?.simpleName}")
        runCatching { TgAccounts.closeAll() }
        TgAccounts.databaseDir(ctx).parentFile?.deleteRecursively()
        return ok && end != null
    }

    private suspend fun step(state: kotlinx.coroutines.flow.StateFlow<TgAuthState>, submit: suspend () -> Boolean): TgAuthState {
        val before = state.value
        if (!submit()) Log.i(TAG, "PROBE answer refused (asking again)")
        return withTimeoutOrNull(60_000) { state.first { it != before } } ?: state.value
    }

    /** Asks the script for a value of [kind] (c = login code) and waits up to 40 minutes for it. */
    private suspend fun ask(ctx: Context, kind: String): String {
        val got = file(ctx, "r54got_$kind").apply { delete() }
        file(ctx, "r54want").writeText(kind)
        Log.i(TAG, "PROBE waiting for $kind")
        val until = System.currentTimeMillis() + 40 * 60_000L
        while (System.currentTimeMillis() < until) {
            if (got.isFile && got.length() > 0) {
                val v = got.readText().trim()
                got.delete(); file(ctx, "r54want").delete()
                Log.i(TAG, "PROBE got $kind")
                return v
            }
            delay(1000)
        }
        error("no $kind relayed in 40 minutes")
    }

    private suspend fun export(ctx: Context): String {
        TgAccounts.closeAll() // td.binlog complete on disk
        val binlog = File(TgAccounts.databaseDir(ctx), "td.binlog").readBytes()
        val key = TgAccounts.currentDatabaseKey(ctx) ?: error("no database key")
        DataOutputStream(file(ctx, BUNDLE_OUT).outputStream().buffered()).use { o ->
            o.writeInt(MAGIC); o.writeInt(key.size); o.write(key); o.writeInt(binlog.size); o.write(binlog)
        }
        key.fill(0)
        Log.i(TAG, "PROBE SESSION_READY binlog=${binlog.size} bytes")
        return "ready"
    }

    private fun read(f: File): Pair<ByteArray, ByteArray> = DataInputStream(f.inputStream().buffered()).use { i ->
        check(i.readInt() == MAGIC) { "not a session bundle" }
        val key = ByteArray(i.readInt()).also { i.readFully(it) }
        val binlog = ByteArray(i.readInt()).also { i.readFully(it) }
        binlog to key
    }
}
