/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Item 70 (spec C): the app-wide coroutine handler, found by kotlinx.coroutines through
 * META-INF/services/kotlinx.coroutines.CoroutineExceptionHandler. It runs for every coroutine failure no scope
 * handled, before the thread's uncaught handler, and records where it came from (coroutine name, error kind) in
 * DiagLog: the thread handler alone only sees a pool thread. It never swallows: the crash path (CrashLog, recovery
 * screen) still runs right after it.
 */
class CoroutineCrashRecorder : AbstractCoroutineContextElement(CoroutineExceptionHandler), CoroutineExceptionHandler {
    override fun handleException(context: CoroutineContext, exception: Throwable) {
        runCatching {
            DiagLog.log(DiagLog.Cat.CRASH, "coroutine", line(context[CoroutineName]?.name, exception))
            DiagLog.flushNow()
        }
    }

    internal companion object {
        /** The DiagLog line (pure). */
        fun line(name: String?, e: Throwable): String {
            val t = YuError.of(e, uncaught = true)
            return "uncaught in coroutine ${name ?: "(unnamed)"}: ${e.javaClass.simpleName}, $t"
        }
    }
}
