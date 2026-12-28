package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.player.SubtitleStyle
import dev.asfakul.yumeiro.player.SubtitleStyleSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r72 item 49 (StreamLah #32): captions can be made smaller than 60 %. */
class R72CaptionSizeTest {
    @Test fun a_choicesGoBelowSixtyPercent() {
        assertTrue("a size under 60 % is offered: ${SubtitleStyle.SIZES}", SubtitleStyle.SIZES.any { it < 0.6f })
        assertEquals("smallest choice", 0.4f, SubtitleStyle.SIZES.first(), 0.001f)
        assertEquals("choices stay in order", SubtitleStyle.SIZES.sorted(), SubtitleStyle.SIZES)
        assertTrue("100 % is still offered", 1f in SubtitleStyle.SIZES)
    }

    @Test fun b_smallSizeSurvivesSaving() {
        assertEquals(0.4f, SubtitleStyleSettings.sanitize(SubtitleStyle(size = 0.4f)).size, 0.001f)
        assertEquals(0.5f, SubtitleStyleSettings.sanitize(SubtitleStyle(size = 0.5f)).size, 0.001f)
    }

    @Test fun c_corruptValuesStillClamp() {
        assertEquals(0.4f, SubtitleStyleSettings.sanitize(SubtitleStyle(size = 0.05f)).size, 0.001f)
        assertEquals(2f, SubtitleStyleSettings.sanitize(SubtitleStyle(size = 9f)).size, 0.001f)
        assertEquals(1f, SubtitleStyleSettings.sanitize(SubtitleStyle(size = Float.NaN)).size, 0.001f)
    }
}
