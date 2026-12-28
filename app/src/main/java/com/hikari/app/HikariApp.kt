/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 *
 * r75 bundle parity: Hikari extensions that bundle CloudStream plugins (Anime, CNC Verse, Phisher) read
 * `HikariApp.mainActivity` / `HikariApp.instance` to pick the Context they load the plugin with. In Hikari these are
 * its app classes; in Yumeiro they were missing, so the read threw NoClassDefFoundError and the bundled providers
 * never loaded. Only the names and types the extensions link against. Nothing is ever set: `mainActivity` stays
 * null and `instance` unset, so the extension takes its own fallback (CloudStream's CommonActivity.activity, which
 * Yumeiro keeps current, then the application). Never instantiated, never in the manifest.
 */
package com.hikari.app

/** Type of [HikariApp.mainActivity] only. */
abstract class MainActivity : android.app.Activity()

/** Type of [HikariApp.instance] only. */
abstract class HikariApp : android.app.Application() {
    companion object {
        lateinit var instance: HikariApp

        @Volatile
        var mainActivity: MainActivity? = null
    }
}
