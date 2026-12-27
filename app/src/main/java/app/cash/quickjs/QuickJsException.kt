/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package app.cash.quickjs

/**
 * r75 bundle parity: the exception Mihon's `app.cash.quickjs` API throws for a JavaScript error (unchecked, with the
 * script's stack when there is one). Keiyoushi's lunaranime catches it; without the class here that extension failed
 * to load in Yumeiro only. [QuickJs] turns the engine's errors into this type.
 */
class QuickJsException @JvmOverloads constructor(message: String?, val jsStackTrace: String? = null) : RuntimeException(message)
