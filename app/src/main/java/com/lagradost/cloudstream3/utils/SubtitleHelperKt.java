package com.lagradost.cloudstream3.utils;

import java.util.Locale;

/*
 * Compatibility shim. CloudStream library 4.8 and older had getCurrentLocale() in SubtitleHelperKt; 4.9 moved it to
 * SubtitleHelperPlatform_androidKt. Extensions compiled against the old library still call the old class, so it
 * stays here (Java, so it does not clash with the Kotlin getCurrentLocale() in the same package).
 * See docs/EXTENSION-COMPAT.md.
 */
public final class SubtitleHelperKt {
    private SubtitleHelperKt() { }

    public static String getCurrentLocale() {
        return Locale.getDefault().toLanguageTag();
    }
}
