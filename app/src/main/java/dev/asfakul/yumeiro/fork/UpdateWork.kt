/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-13): "update now" always runs, like Mihon / Chimahon's LibraryUpdateJob.startNow.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import androidx.work.ExistingWorkPolicy

object UpdateWork {
    /**
     * UPD-1: the manual update used KEEP. A run that had ended in Result.retry (sources still loading) stayed queued
     * with its back-off for minutes or hours, and every later "update now" was dropped behind it: the screen said
     * "Actualizando", nothing was checked and the summary came one second later. Now an update that is really
     * running is joined; anything else waiting is replaced by the new request.
     */
    fun nowPolicy(): ExistingWorkPolicy = if (UpdateProgress.active) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE
}
