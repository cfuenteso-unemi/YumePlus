/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.os.Looper

/**
 * Item 70 (spec D): the bridge from a plain call into suspend code ([kotlinx.coroutines.runBlocking]) for the places an
 * API forces it (a Media3 loader, a binder call, an extension's blocking interface). On the main thread it would
 * freeze the screen: there it is recorded (DiagLog Performance, once per place per 30 s) so the freeze has a name,
 * and the work still runs, so nothing is lost. Guarded by SourceGuardTest: new runBlocking calls go through here.
 */
object OffMain {
    fun <T> block(where: String, work: suspend kotlinx.coroutines.CoroutineScope.() -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching { DiagLog.log(DiagLog.Cat.PERFORMANCE, where, "blocking wait on the main thread", key = "offmain:$where") }
        }
        return kotlinx.coroutines.runBlocking(block = work)
    }
}
