package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.cache.EpisodeSources
import dev.asfakul.yumeiro.cache.DataCache
import dev.asfakul.yumeiro.cache.DataCache.Settings.Notice
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.meta.AgeRating
import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.online.meta.MangaFacts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import dev.asfakul.yumeiro.ui.screens.online.extensionDiagnostic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleRefreshTest {
    @Test fun normalizedCandidatesKeepSearchOrderAndShortFormats() {
        val names = MangaFacts.searchNames(
            "A: B-C ~ D (Audio Latino) [ES] RAW Sin censura",
            "Titulo alternativo: Second Name", "https://example.org/title/third-name.html?lang=es",
        )
        assertEquals(listOf("A B C D", "Second Name", "third name"), names)
        for (format in listOf("MOVIE", "OVA", "SPECIAL", "ONA")) {
            assertTrue(dev.asfakul.yumeiro.online.meta.TrackerRatings.acceptsFormat(format, 1))
        }
        assertEquals("16+", MangaFacts.local(emptyList(), "Webtoon con gore", "").age)
        assertEquals("18+", MangaFacts.local(emptyList(), "Solo adultos, erótico", "").age)
    }

    @Test fun incompleteSnapshotDoesNotPreventAnotherLookup() {
        val facts = TitleFacts.Facts(runtimeMin = 85)
        assertFalse(TitleFacts.reusable(facts, null))
        assertFalse(TitleFacts.reusable(facts.copy(certification = "unknown"), null))
        assertFalse(TitleFacts.reusable(TitleFacts.Facts(certification = "PG"), null))
        assertTrue(TitleFacts.reusable(facts.copy(certification = "ALL"), null))
    }

    @Test fun repairedMigratedAndRemovedFailuresDoNotSurvive() {
        val errors = dev.asfakul.yumeiro.fork.UpdateFailures
        val fixed = dev.asfakul.yumeiro.fork.UpdateFailures.Failure("manga", "a", "", "", "", 0L)
        val migrated = fixed.copy(kind = "anime", id = "old|url")
        val removed = fixed.copy(kind = "novel")
        val pending = fixed.copy(kind = "anime")
        val all = listOf(fixed, migrated, removed, pending)
        val afterRepair = errors.retained(all, cleared = setOf("manga" to "a"))
        assertEquals(listOf(migrated, removed, pending), afterRepair)
        assertEquals(listOf(pending), errors.retained(afterRepair, mapOf("anime" to setOf("new|url", "a"))))
    }

    @Test fun tonikakuAllSurvivesReaderHandoffAndChapterChange() = kotlinx.coroutines.runBlocking {
        val incoming = MangaFacts.Info("Manga", "ALL", complete = true)
        val stale = MangaFacts.Info("Manga", "PG", complete = true)
        var disk: String? = Json.encodeToString(MangaFacts.Info.serializer(), stale)
        val key = MangaFacts.stableKey("mihon", "/manga/tonikaku-kawaii", "Tonikaku Kawaii")
        val chapters = mutableListOf<AgeRating?>()
        repeat(2) {
            MangaFacts.resolve(key, "Tonikaku Kawaii", "", "ja", MangaFacts.Info(),
                cacheOnly = true, received = incoming, read = { disk }, save = { disk = it },
                fetch = { _, _ -> error("Reading must not request a rating already received") }) { info ->
                assertEquals(null, MangaFacts.noticeRating(info, pageVisible = false, finished = false))
                assertEquals(null, MangaFacts.noticeRating(info, pageVisible = true, finished = true))
                chapters += MangaFacts.noticeRating(info, pageVisible = true, finished = false)
            }
        }
        assertEquals(listOf(AgeRating.ALL, AgeRating.ALL), chapters)
    }

    @Test fun retriesEmptyMangaCacheUsingExtensionAliasesAndSlug() = kotlinx.coroutines.runBlocking {
        val url = "https://example.org/series/love-for-sale"
        val description = "(Love for Sale) Una sinopsis"
        val names = MangaFacts.searchNames("Amor en Venta", description, url)
        assertTrue("Love for Sale" in names)
        assertTrue(MangaFacts.searchNames("Amor en Venta", "", url).any { it.equals("love for sale", true) })
        assertTrue("Isekai Ojisan" in MangaFacts.searchNames("Mi tío es de otro mundo", "Romaji: Isekai Ojisan", ""))
        assertEquals("18+", MangaFacts.local(listOf("MANHWA", "Solo ADULTOS", "Erótico"), "", "SubManhwa").age)
        assertEquals("18+", MangaFacts.local(emptyList(), "Contenido adulto", "SubManhwa", "Amor en Venta [R18]").age)
        assertEquals(null, MangaFacts.local(listOf("Adult Cast"), "", "SubManhwa").age)
        var disk: String? = Json.encodeToString(MangaFacts.Info.serializer(), MangaFacts.Info("Manhwa", complete = true))
        var rating: String? = null
        val attempted = mutableListOf<String>()
        MangaFacts.resolve("test-alias", "Amor en Venta", description, "es", MangaFacts.Info(), url = url,
            read = { disk }, save = { disk = it }, fetch = { _, name ->
                attempted += name
                if (name.equals("Love for Sale", true)) {
                    """{"data":[{"attributes":{"title":{"en":"Love for Sale"},"altTitles":[{"ko":"러브 포 세일"}],"originalLanguage":"ko","contentRating":"erotica","tags":[{"attributes":{"name":{"en":"Gore"}}}]}}]}"""
                } else null
            }) { rating = it.age }
        assertEquals(listOf("Amor en Venta", "Love for Sale"), attempted)
        assertEquals("18+", rating)
        assertEquals("18+", Json.decodeFromString(MangaFacts.Info.serializer(), requireNotNull(disk)).age)
    }

    @Test fun independentNoticeSettingsAndFreshnessBoundary() {
        val prefs = mutableMapOf<String, Int>()
        fun get(key: String, fallback: Int) = prefs[key] ?: fallback
        assertEquals(5, Notice.ANIME.read(::get))
        assertEquals(4, Notice.MANGA.read(::get))
        Notice.ANIME.write(10) { k, v -> prefs[k] = v }
        Notice.MANGA.write(3) { k, v -> prefs[k] = v }
        assertEquals(10, Notice.ANIME.read(::get))
        assertEquals(3, Notice.MANGA.read(::get))
        val interval = 3 * 3600000L
        assertTrue(DataCache.Settings.fresh(interval - 1, false, interval))
        assertFalse(DataCache.Settings.fresh(interval, false, interval))
        assertFalse(DataCache.Settings.fresh(1, true, interval))
        assertFalse(DataCache.Settings.fresh(null, false, interval))
    }

    @Test fun categoryEditingRetainsOtherMembershipsForBothShelves() {
        for (domain in listOf(LibraryCategories.Domain.MANGA, LibraryCategories.Domain.VIDEO)) {
            val key = domain.name + "|book"
            val labels: (LibraryCategories.Category) -> String = { it.name ?: it.id }
            val (one, first) = LibraryCategories.Data().create("Personal 1", labels)
            val (both, second) = one.create("Personal 2", labels)
            val a = requireNotNull(first).id
            val b = requireNotNull(second).id
            val edited = both.copy(defaultId = a).assign(key, setOf(a, b)).rename(a, "New", labels).move(a, -1)
            assertEquals(setOf(a, b), edited.of(key))
            assertEquals(setOf(b), edited.delete(a).of(key))
            assertEquals(null, edited.delete(a).defaultId)
            assertEquals(setOf(a, b), LibraryCategories.videoPick(listOf("watching", a, b)).custom)
        }
    }

    @Test fun mangaReaderRoundTripAndRefreshPolicy() = kotlinx.coroutines.runBlocking {
        val key = MangaFacts.stableKey("mihon", "book", "Moon [RAW]")
        assertEquals(key, MangaFacts.stableKey("mihon", "book", "달"))
        val disk = java.io.File.createTempFile("advisory", ".json")
        try {
            var calls = 0
            var shown = MangaFacts.Info()
            suspend fun visit(reader: Boolean, fresh: Boolean, force: Boolean = false) {
                MangaFacts.resolve(key, "Moon", "", "ko", MangaFacts.Info(), cacheOnly = reader,
                    force = force, fresh = fresh, read = { disk.readText() }, save = { disk.writeText(it) },
                    fetch = { _, _ ->
                        calls++
                        """{"data":[{"attributes":{"canonicalTitle":"Moon","subtype":"manhwa","ageRating":"PG","ageRatingGuide":"Violence"}}]}"""
                    }) { shown = it }
            }
            visit(false, false)
            val initial = calls
            assertTrue(initial > 0)
            visit(true, true)
            assertEquals("PG", shown.age)
            visit(false, true)
            assertEquals(listOf("Violence"), shown.warnings)
            assertEquals(initial, calls)
            visit(false, false)
            assertTrue(calls > initial)
            val expired = calls
            visit(false, true, true)
            assertTrue(calls > expired)
        } finally {
            disk.delete()
        }
    }

    @Test fun mihonAndExternalMangaClassifications() {
        val local = MangaFacts.local(listOf("Manhwa", "Smut"), "", "Mihon")
        assertEquals("Manhwa", local.type)
        assertEquals("18+", local.age)
        assertEquals(null, MangaFacts.local(listOf("Adult Cast"), "", "").age)
        listOf(
            """{"data":[{"attributes":{"title":{"en":"Moon"},"altTitles":[{"ko":"달"}],"originalLanguage":"ko","contentRating":"erotica"}}]}""",
            """{"data":[{"attributes":{"titles":{"ko":"달"},"subtype":"manhwa","ageRating":"R18"}}]}""",
            """{"Page":{"media":[{"title":{"native":"달"},"countryOfOrigin":"KR","format":"MANGA","isAdult":true}]}}""",
            """{"data":[{"title":"달","type":"Manhwa","explicit_genres":[{"name":"Hentai"}]}]}""",
            """{"results":[{"record":{"title":"Moon","associated":[{"title":"달"}],"type":"Manhwa","genres":[{"genre":"Adult"}]}}]}""",
        ).forEach { body ->
            val info = requireNotNull(MangaFacts.match(body, listOf("달 [RAW]"))).first
            assertEquals("Manhwa", info.type)
            assertEquals("18+", info.age)
            assertEquals(null, MangaFacts.match(body, listOf("달빛")))
        }
    }

    @Test fun mangaAliasesAndPersistentSnapshotAvoidRepeatRequests() = kotlinx.coroutines.runBlocking {
        val title = "달 [RAW] [Español] (Uncensored) (Official) (Full Color) Temporada 2"
        assertEquals("달", MangaFacts.clean(title))
        val key = MangaFacts.key("source", "url", title)
        assertEquals(MangaFacts.key("source", "url", "달"), key)
        assertFalse(key == "source|url")
        var disk: String? = null
        var calls = 0
        var restored = MangaFacts.Info()
        suspend fun open() = MangaFacts.resolve(key, title, "Alias: Moon", "es", MangaFacts.Info(),
            read = { disk }, save = { disk = it }, fetch = { _, query ->
                calls++
                if (query == "Moon") """{"data":[{"attributes":{"canonicalTitle":"Moon","subtype":"manhwa","nsfw":true,"ageRatingGuide":"Violence"}}]}"""
                else null
            }) { restored = it }
        open()
        assertEquals(2, calls)
        assertTrue(restored.complete)
        restored = MangaFacts.Info()
        open()
        assertEquals(2, calls)
        assertEquals("Manhwa", restored.type)
        assertEquals("18+", restored.age)
        assertEquals(listOf("Violence"), restored.warnings)
    }

    @Test fun sixViewerCategoriesPreferRealDescriptorsAndFallbackForEmptyOnes() {
        val cases = mapOf(
            "ALL" to listOf("G", "TV-G", "TV-Y", "PEGI 3", "TP"),
            "PG" to listOf("PG", "TV-PG", "TV-Y7", "PEGI 7"),
            "12+" to listOf("PG-13", "U/A 13+", "PEGI 12", "12A"),
            "14+" to listOf("TV-14", "15", "B15"),
            "16+" to listOf("R", "R - 17+", "PEGI 16"),
            "18+" to listOf("Rx", "NC-17", "TV-MA", "PEGI 18"),
        )
        assertEquals(cases.keys.toList(), AgeRating.values().map { it.label })
        cases.forEach { (label, codes) ->
            codes.forEach { assertEquals(it, label, AgeRating.from(it)?.label) }
            val category = requireNotNull(AgeRating.from(label))
            val fallback = "Guidance for " + label
            assertEquals(fallback, category.descriptionText(emptyList(), fallback))
            assertEquals(fallback, category.descriptionText(listOf(" ", "null"), fallback))
            assertEquals("Violencia, Lenguaje", category.descriptionText(listOf(" Violencia ", "Lenguaje"), fallback))
        }
    }

    private val link = OnlineLink("Server", "Extension", "https://example.org/index.m3u8",
        null, 720, true, false, mapOf("Cookie" to "test"))

    @Test fun sourceIdentityExpiryAndRefreshWindow() {
        fun key(episode: String, audio: String) = EpisodeSources.key("profile", "api", "title", episode, audio)
        assertEquals(key("e1", "sub"), key("e1", "sub"))
        assertFalse(key("e1", "dub") == key("e1", "sub"))
        assertFalse(key("e1", "sub") == key("e2", "sub"))
        val entry = EpisodeSources.Entry(link, emptyList(), 1000L, 2000L)
        assertFalse(entry.valid(999L))
        assertTrue(entry.valid(1800L))
        assertFalse(entry.stale(1799L))
        assertTrue(entry.stale(1800L))
        assertFalse(entry.valid(2000L))
        assertFalse(entry.copy(expires = 1001L + EpisodeSources.TTL).valid(1500L))
    }

    @Test fun cachedFailureGetsOnlyOneAutomaticRefreshAndManualRetryCanReuseUrl() {
        assertTrue(OnlineSession.shouldRefresh(cached = true, refreshed = false, exhausted = false))
        assertFalse(OnlineSession.shouldRefresh(cached = false, refreshed = false, exhausted = false))
        assertTrue(OnlineSession.shouldRefresh(cached = false, refreshed = false, exhausted = true))
        assertFalse(OnlineSession.shouldRefresh(cached = false, refreshed = true, exhausted = true))
        assertFalse(OnlineSession.acceptSource(link, link))
        assertFalse(OnlineSession.acceptSource(null, link.copy(url = " ")))
        assertTrue(OnlineSession.acceptSource(link, link.copy(headers = mapOf("Cookie" to "renewed"))))
        assertTrue(OnlineSession.acceptSource(link, link.copy(url = link.url + "?token=new")))
        assertTrue(OnlineSession.acceptSource(null, link))
    }

    @Test fun partialFactsRetainLogoDateVotesAndAdvisory() {
        val old = TitleFacts.Facts(released = "2021", runtimeMin = 24, certification = "TV-14",
            descriptors = listOf("Violencia"), logoUrl = "https://example.org/logo",
            votes = 42L, ratings = listOf(TitleFacts.Rating("TMDB", 7.0, votes = 90L)))
        val merged = TitleFacts.Facts(released = "", runtimeMin = 0, certification = "NR", logoUrl = "",
            descriptors = listOf(" "), rating = 8.0, ratings = listOf(TitleFacts.Rating("TMDB", 8.0))).or(old)
        assertEquals(old.logoUrl, merged.logoUrl)
        assertEquals(old.released, merged.released)
        assertEquals(old.runtimeMin, merged.runtimeMin)
        assertEquals(old.votes, merged.votes)
        assertEquals(90L, merged.ratings.single().votes)
        assertEquals("14+", AgeRating.normalized(merged.certification))
        assertEquals(old.descriptors, merged.descriptors)
    }

    @Test fun regionalRatingsAndWarningsFromSeriesAndMovies() {
        fun rating(body: String) = AgeRating.normalized(TitleFacts.tmdbCertificate(Json.parseToJsonElement(body).jsonObject))
        assertEquals("14+", rating("""{"content_ratings":{"results":[
            {"iso_3166_1":"MX","rating":"16+"},{"iso_3166_1":"US","rating":"TV-14"}]}}"""))
        assertEquals("12+", rating("""{"release_dates":{"results":[
            {"iso_3166_1":"ES","release_dates":[{"certification":""},{"certification":"12"}]}]}}"""))
        assertEquals("16+", AgeRating.normalized("Mayores de 16 años"))
        assertEquals(null, AgeRating.normalized("Estreno 2024"))
        val facts = TitleFacts.parseCinemeta("""{"meta":{"content_warnings":"Violencia; lenguaje, Violencia"}}""")
        assertEquals(listOf("Violencia", "lenguaje"), facts?.descriptors)
    }

    @Test fun normalizesCodesAndAgeRangesWithoutTreatingYearsAsAge() {
        val pairs = mapOf(
            "0" to "ALL", "6" to "ALL", "TV-Y" to "ALL",
            "7" to "PG", "11+" to "PG", "TV-Y7" to "PG",
            "FSK 12" to "12+", "13" to "12+", "13+" to "12+", "PG-13" to "12+",
            "Teens 13 or older" to "12+", "15" to "14+", "TV-14" to "14+",
            "16" to "16+", "17+" to "16+", "R - 17+" to "16+",
            "18" to "18+", "21+" to "18+", "NC-17" to "18+", "R18" to "18+",
        )
        pairs.forEach { (input, expected) ->
            assertEquals(input, expected, dev.asfakul.yumeiro.online.meta.AgeRating.normalized(input))
        }
        assertEquals(null, dev.asfakul.yumeiro.online.meta.AgeRating.normalized("2024"))
        assertEquals(null, dev.asfakul.yumeiro.online.meta.AgeRating.normalized("Temporada 2"))
    }

    @Test fun cleansExtensionTitlesAndNormalizesCertificates() {
        val tonikawa = TitleFacts.cleanTitle("TONIKAWA: Over the Moon for You [Sub] HD")
        assertEquals("TONIKAWA Over the Moon for You", tonikawa)
        assertEquals("Tantei wa Mou, Shindeiru", TitleFacts.cleanTitle("Tantei wa Mou, ShindeiruTemporada 2"))
        assertEquals("12+", dev.asfakul.yumeiro.online.meta.AgeRating.normalized("PG-13"))
        assertEquals("14+", dev.asfakul.yumeiro.online.meta.AgeRating.normalized("TV-14"))
    }

    @Test fun resolvesDecoratedAnimeTitlesWithoutChoosingAnAmbiguousYear() {
        val name = TitleFacts.cleanTitle("Dan Da Dan (Latino) [Sub] Temporada 1 HD")
        assertEquals("Dan Da Dan", name)
        val hits = listOf(TitleFacts.Hit("tt1234567", "Dandadan", 2024))
        assertEquals("tt1234567", TitleFacts.pickImdb(hits, name, 2024))
        assertEquals(null, TitleFacts.pickImdb(hits + hits.first().copy(id = "tt9876543"), name, 2024))
    }

    @Test fun readsLogoVotesAndAgeFromCatalogData() {
        val facts = requireNotNull(TitleFacts.parseCinemeta(
            """{"meta":{"logo":"https://example.org/logo.png","imdbVotes":"12,345","certification":"U/A 13+"}}"""
        ))
        assertEquals("https://example.org/logo.png", facts.logoUrl)
        assertEquals(12345L, facts.votes)
        assertEquals("12+", dev.asfakul.yumeiro.online.meta.AgeRating.from(facts.certification)?.label)
    }

    @Test fun preservesZeroAndCombinesVotesWithoutDuplicateSources() {
        val facts = TitleFacts.Facts(
            rating = 8.0, votes = 36L,
            ratings = listOf(TitleFacts.Rating("TMDB", 0.0, votes = 4L)),
        )
        val chips = TitleFacts.ratingChips(0.0, "TMDB", facts)
        assertEquals(listOf("TMDB", "IMDb"), chips.map { it.source })
        assertEquals(listOf(4L, 36L), chips.map { it.votes })
        assertTrue(TitleFacts.ratingChips(null, "Source", TitleFacts.Facts()).isEmpty())
    }

    @Test fun keepsNetworkCausesAndRedactsCredentials() {
        val error = IllegalStateException(
            "HTTP 403 Cloudflare https://example.org/?token=secret Cookie: private",
            java.net.UnknownHostException("example.org"),
        )
        val text = extensionDiagnostic(error)
        assertTrue(text.contains("403 Cloudflare"))
        assertTrue(text.contains("DNS"))
        assertFalse(text.contains("secret"))
        assertFalse(text.contains("private"))
        assertTrue(extensionDiagnostic(javax.net.ssl.SSLException("failed")).startsWith("TLS"))
        assertTrue(extensionDiagnostic(java.net.SocketTimeoutException()).startsWith("Tiempo"))
    }
}
