/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.cloud.CloudSettings
import dev.asfakul.yumeiro.online.telegram.td.TgAccountSlots
import org.junit.Assert.assertEquals
import org.junit.Test

/** r53 (owner 02:33): several Telegram accounts, one default shared by the Telegram tab and YTG Cloud. */
class R53Item27AccountsTest {
    @Test fun firstAccountKeepsItsOldStorageKey() {
        assertEquals("p1", TgAccountSlots.key("p1", TgAccountSlots.PRIMARY))
        assertEquals("p1__a2", TgAccountSlots.key("p1", "a2"))
        assertEquals("a2", TgAccountSlots.slotOf("p1__a2"))
        assertEquals(TgAccountSlots.PRIMARY, TgAccountSlots.slotOf("p1"))
    }

    @Test fun aChannelOfOneAccountIsNeverUsedByAnother() {
        val s = CloudSettings.State(destination = -100L, destinationName = "Movies", destinationAccount = "a2")
        assertEquals(-100L, CloudSettings.destinationFor(s, "a2"))
        assertEquals(CloudSettings.SAVED, CloudSettings.destinationFor(s, TgAccountSlots.PRIMARY))
        assertEquals(CloudSettings.SAVED, CloudSettings.destinationFor(CloudSettings.State(), "a2"))
    }
}
