/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import dev.asfakul.yumeiro.online.ExtensionLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 79: the repository's declared name, else where it lives; one short line. */
class R74RepoLabelTest {
    private val cnc = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/CNC.json"

    @Test fun declaredNameWins() = assertEquals("CNC Repo (All Language)", ExtensionLabels.repoLabel("CNC Repo (All Language)", cnc))

    @Test fun blankOrLinkFallsBackToWhereItLives() {
        assertEquals("GitHub · NivinCNC/CNCVerse-Cloud-Stream-Extension", ExtensionLabels.repoLabel("", cnc))
        assertEquals("GitHub · NivinCNC/CNCVerse-Cloud-Stream-Extension", ExtensionLabels.repoLabel(cnc, cnc))
        assertEquals("Codeberg · cloudstream/x", ExtensionLabels.repoLabel(null, "https://codeberg.org/cloudstream/x/raw/branch/builds/repo.json"))
        assertEquals("example.org", ExtensionLabels.repoLabel(null, "https://www.example.org/repo.json"))
    }

    @Test fun nothingKnownIsNull() = assertNull(ExtensionLabels.repoLabel(null, null))

    @Test fun neverLong() {
        val l = ExtensionLabels.repoLabel("A".repeat(200), cnc)!!
        assertTrue(l.length <= 64)
    }

    @Test fun shownOnTheRowLine() {
        val label = ExtensionLabels.build("Netflix", "ta", 7, "CloudStream", ExtensionLabels.repoLabel("CNC Repo (All Language)", cnc))
        assertEquals("7 sources • CloudStream • CNC Repo (All Language)", label.line)
    }
}
