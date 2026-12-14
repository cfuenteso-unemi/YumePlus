/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.library.LibraryCategories.Builtin
import dev.asfakul.yumeiro.library.LibraryCategories.Domain
import dev.asfakul.yumeiro.library.LibraryCategories.Problem
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.ui.theme.AccentTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r37 item 7: Video, manga and novel categories. Defaults can be renamed, reordered and removed; custom categories
 * can be created and deleted; titles can be assigned and moved; each library and profile keeps its own set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibraryCategoriesTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val label: (LibraryCategories.Category) -> String = { it.name ?: it.id }

    // Profiles are kept in memory across test classes: leave no PIN-locked or extra profile for the app-start tests.
    @org.junit.After fun unloadProfiles() { Profiles.resetForTests(ctx) }
    @Before fun reset() {
        Privacy.setIncognito(ctx, false); Profiles.resetForTests(ctx)
        Domain.entries.forEach { java.io.File(ctx.filesDir, it.file).delete() }
        java.io.File(ctx.filesDir, "library_categories_reading.json").delete()
        LibraryCategories.Store.resetForTests()
        OnlineBookmarks.unloadForTests(); java.io.File(ctx.filesDir, "online_bookmarks.json").delete()
    }

    @Test fun defaultsComeInTheAskedOrder() {
        assertEquals(listOf(Builtin.FAVORITES, Builtin.WATCHING, Builtin.COMPLETED, Builtin.ON_HOLD, Builtin.PLANNING, Builtin.DROPPED),
            LibraryCategories.Data().categories.map { it.builtin })
    }

    @Test fun createRenameReorderDelete() {
        var d = LibraryCategories.Data()
        val (d1, c) = d.create("  Rewatch  ", label); d = d1
        assertEquals("Rewatch", c!!.name); assertEquals(c.id, d.categories.last().id)
        assertEquals(Problem.TAKEN, d.problem("rewatch", label))
        assertEquals(Problem.BLANK, d.problem("   ", label))
        assertEquals(Problem.TOO_LONG, d.problem("x".repeat(LibraryCategories.MAX_NAME + 1), label))
        assertNull("renaming to its own name is fine", d.problem("Rewatch", label, except = c.id))
        d = d.rename(c.id, "Comfort", label); assertEquals("Comfort", d.categories.last().name)
        d = d.rename(Builtin.DROPPED.id, "Gave up", label); assertEquals("defaults can be renamed", "Gave up", d.categories.first { it.id == "dropped" }.name)
        d = d.move(c.id, -1); assertEquals(c.id, d.categories[d.categories.size - 2].id)
        d = d.move(Builtin.FAVORITES.id, -1); assertEquals("clamped at the top", Builtin.FAVORITES.id, d.categories.first().id)
        d = d.add("t1", c.id)
        d = d.delete(c.id)
        assertFalse(d.categories.any { it.id == c.id }); assertTrue("its titles lose the category only", d.of("t1").isEmpty())
        assertEquals("defaults can't be deleted", d, d.delete(Builtin.WATCHING.id))
    }

    @Test fun ownCategoriesAreCapped() {
        var d = LibraryCategories.Data()
        repeat(LibraryCategories.MAX_CUSTOM) { d = d.create("L$it", label).first }
        assertEquals(Problem.TOO_MANY, d.problem("One more", label))
        assertNull(d.create("One more", label).second)
    }

    @Test fun addRemoveMoveTitles() {
        var d = LibraryCategories.Data().create("A", label).first.create("B", label).first
        val (a, b) = d.categories.takeLast(2).map { it.id }
        d = d.add("x", a); d = d.add("x", b); assertEquals(setOf(a, b), d.of("x"))
        d = d.remove("x", a); assertEquals(setOf(b), d.of("x"))
        d = d.assign("x", setOf(a, "nope")); assertEquals("move: exactly the picked, unknown ignored", setOf(a), d.of("x"))
        d = d.prune(setOf("y")); assertTrue(d.of("x").isEmpty())
    }

    @Test fun fileRoundTripAndRepair() {
        val d = LibraryCategories.Data().create("Mine", label).first.let { it.add("k", it.categories.last().id) }.move("c1", -3)
        assertEquals(d, LibraryCategories.decode(LibraryCategories.encode(d)))
        val broken = LibraryCategories.decode("""{"cats":[{"id":"c9","name":"Old"}],"members":{"k":["c9","gone"]},"next":10}""")
        assertEquals("missing defaults come back", 7, broken.categories.size)
        assertEquals(setOf("c9"), broken.of("k"))
        assertEquals(LibraryCategories.Data(), LibraryCategories.decode("not json"))
    }

    @Test fun videoDefaultsFollowTheTitleStatusAndFavorite() {
        val item = OnlineItem("Show", "yu://show", "Api", null)
        OnlineBookmarks.save(ctx, item, OnlineBookmarks.Status.WATCHING)
        val b = OnlineBookmarks.get(item.api, item.url)!!
        LibraryCategories.Store.update(ctx, Domain.VIDEO) { it.create("Mine", label).first }
        val mine = LibraryCategories.Store.state(Domain.VIDEO).value.categories.last().id
        assertEquals(setOf("watching"), LibraryCategories.videoIds(LibraryCategories.Store.state(Domain.VIDEO).value, b))
        // Move to Completed, mark Favorite, add to Mine.
        LibraryCategories.Store.applyVideo(ctx, b, listOf("completed", "fav", mine))
        val after = OnlineBookmarks.get(item.api, item.url)!!
        assertEquals(OnlineBookmarks.Status.COMPLETED, after.status); assertTrue(after.favorite)
        val d = LibraryCategories.Store.state(Domain.VIDEO).value
        assertEquals(setOf("completed", "fav", mine), LibraryCategories.videoIds(d, after))
        assertEquals(listOf(after), LibraryCategories.videoIn(d, listOf(after), mine))
        assertTrue(LibraryCategories.videoIn(d, listOf(after), "dropped").isEmpty())
        // The status picked first wins (a title has one).
        assertEquals(OnlineBookmarks.Status.DROPPED, LibraryCategories.videoPick(listOf("dropped", "watching")).status)
    }

    @Test fun videoMangaAndNovelCategoriesAreIndependentAndEachProfileHasItsOwn() {
        LibraryCategories.Store.update(ctx, Domain.VIDEO) { it.create("Video only", label).first }
        LibraryCategories.Store.ensureLoaded(ctx, Domain.MANGA)
        assertEquals(6, LibraryCategories.Store.state(Domain.MANGA).value.categories.size)
        LibraryCategories.Store.ensureLoaded(ctx, Domain.NOVEL)
        assertEquals(6, LibraryCategories.Store.state(Domain.NOVEL).value.categories.size)
        LibraryCategories.Store.update(ctx, Domain.MANGA) { it.create("Manga only", label).first }
        LibraryCategories.Store.update(ctx, Domain.NOVEL) { it.create("Novel only", label).first }
        assertTrue(java.io.File(ctx.filesDir, Domain.VIDEO.file).readText().contains("Video only"))
        assertFalse(java.io.File(ctx.filesDir, Domain.VIDEO.file).readText().contains("Manga only"))
        assertFalse(java.io.File(ctx.filesDir, Domain.MANGA.file).readText().contains("Novel only"))
        val p = Profiles.add(ctx, "Second", AccentTone.entries.first())
        Profiles.select(ctx, p.id)
        LibraryCategories.Store.ensureLoaded(ctx, Domain.VIDEO)
        LibraryCategories.Store.ensureLoaded(ctx, Domain.MANGA)
        LibraryCategories.Store.ensureLoaded(ctx, Domain.NOVEL)
        assertEquals("a new profile starts with the defaults", 6, LibraryCategories.Store.state(Domain.MANGA).value.categories.size)
        Profiles.select(ctx, Profiles.DEFAULT)
        LibraryCategories.Store.ensureLoaded(ctx, Domain.MANGA)
        assertEquals("Manga only", LibraryCategories.Store.state(Domain.MANGA).value.categories.last().name)
    }

    @Test fun legacyReadingCategoriesSplitWithoutLosingMemberships() {
        val legacyFile = java.io.File(ctx.filesDir, "library_categories_reading.json")
        val (withCategory, category) = LibraryCategories.Data().create("Imported", label)
        val mangaKey = "m:provider|manga"
        val novelKey = "n:plugin|novel"
        legacyFile.writeText(LibraryCategories.encode(withCategory.assign(mangaKey, setOf(category!!.id)).assign(novelKey, setOf(category.id))))

        LibraryCategories.Store.ensureLoaded(ctx, Domain.MANGA)
        LibraryCategories.Store.ensureLoaded(ctx, Domain.NOVEL)
        assertTrue(java.io.File(ctx.filesDir, Domain.MANGA.file).isFile)
        assertTrue(java.io.File(ctx.filesDir, Domain.NOVEL.file).isFile)
        val manga = LibraryCategories.Store.state(Domain.MANGA).value
        val novel = LibraryCategories.Store.state(Domain.NOVEL).value
        assertEquals("Imported", manga.categories.last().name)
        assertEquals("Imported", novel.categories.last().name)
        assertEquals(setOf(mangaKey), manga.members.keys)
        assertEquals(setOf(novelKey), novel.members.keys)
        assertEquals(setOf(category.id), manga.of(mangaKey))
        assertEquals(setOf(category.id), novel.of(novelKey))

        LibraryCategories.Store.update(ctx, Domain.MANGA) { it.delete(category.id) }
        assertFalse(LibraryCategories.Store.state(Domain.MANGA).value.categories.any { it.id == category.id })
        assertEquals(setOf(category.id), LibraryCategories.Store.state(Domain.NOVEL).value.of(novelKey))
        assertTrue("the source file remains available for rollback", legacyFile.isFile)
    }
}
