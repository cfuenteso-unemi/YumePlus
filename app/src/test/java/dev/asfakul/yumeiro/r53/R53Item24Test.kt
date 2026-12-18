/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r53 item 24: a subtitle picked in the translation's online search replaces the saved source. */
class R53Item24Test {
    @Test fun savedSourceIsKeptUntilAnotherEnglishFileIsLoaded() {
        assertTrue("nothing loaded: keep the saved source", SubtitleTranslate.reuseSaved("https://a/en.srt", null))
        assertTrue("same file: keep", SubtitleTranslate.reuseSaved("https://a/en.srt", "https://a/en.srt"))
        assertFalse("a newly picked file replaces it", SubtitleTranslate.reuseSaved("https://a/en.srt", "https://b/picked.srt"))
        assertFalse("an old cache without its url and a loaded file: read the file", SubtitleTranslate.reuseSaved(null, "https://b/picked.srt"))
    }
}
