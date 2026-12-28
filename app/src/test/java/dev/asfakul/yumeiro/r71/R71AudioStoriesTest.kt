package dev.asfakul.yumeiro.r71

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.audiostory.Audience
import dev.asfakul.yumeiro.audiostory.AudioStoryCatalog
import dev.asfakul.yumeiro.audiostory.AudioStoryPrefs
import dev.asfakul.yumeiro.audiostory.AudioStoryRepository
import dev.asfakul.yumeiro.audiostory.ArchiveParse
import dev.asfakul.yumeiro.audiostory.AudiobookBanglaParse
import dev.asfakul.yumeiro.audiostory.FeedParse
import dev.asfakul.yumeiro.audiostory.LibriVoxParse
import dev.asfakul.yumeiro.audiostory.SourceKind
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.space.SpacePrefs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 22-Dec item 19: Audio Stories. The answers below are cut down from the real ones (LibriVox, archive.org and
 * AudiobookBangla.com on 23 Dec 2026), so the parsers are held to the formats the services really send.
 */
@RunWith(RobolectricTestRunner::class)
class R71AudioStoriesTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @After fun tearDown() { AudioStoryRepository.fetchForTest = null; AudioStoryPrefs.forget() }

    private val librivox = """{"books":[{"id":"59","title":"Adventures of Huckleberry Finn","description":"<em>Huck</em> &amp; Jim",
        "language":"English","totaltimesecs":40000,"url_iarchive":"https://www.archive.org/details/huck_finn_librivox",
        "authors":[{"first_name":"Mark","last_name":"Twain"}],"genres":[{"name":"Action & Adventure"}],
        "sections":[{"section_number":"1","title":"Chapter 01","listen_url":"http://www.archive.org/download/huck_finn_librivox/huckfinn_01.mp3","playtime":"532"},
        {"section_number":"2","title":"","listen_url":"https://www.archive.org/download/huck_finn_librivox/huckfinn_02.mp3","playtime":"751"}]},
        {"id":"376","title":"Fanny Hill","language":"English","genres":[{"name":"Erotica"}],"sections":[]}]}"""

    @Test fun libriVoxBooksBecomeStoriesWithChaptersAndACover() {
        val books = LibriVoxParse.books(librivox, "librivox")
        val huck = books.first()
        assertEquals("Adventures of Huckleberry Finn", huck.title)
        assertEquals("Mark Twain", huck.author)
        assertEquals("Huck & Jim", huck.description)
        assertEquals("en", huck.language)
        assertEquals("https://archive.org/services/img/huck_finn_librivox", huck.cover)
        assertEquals(2, huck.chapters.size)
        assertTrue("LibriVox http links are played over https", huck.chapters[0].url.startsWith("https://"))
        assertEquals("Part 2", huck.chapters[1].title)
        assertEquals(532L, huck.chapters[0].durationSec)
    }

    @Test fun theGeneralLibriVoxListLeavesOutErotica() = runBlocking {
        AudioStoryRepository.fetchForTest = { librivox }
        val general = AudioStoryRepository.page(AudioStoryCatalog.builtIn(AudioStoryCatalog.LIBRIVOX)!!, "", 0, null)
        assertEquals(listOf("59"), general.map { it.id })
        val adult = AudioStoryRepository.page(AudioStoryCatalog.builtIn(AudioStoryCatalog.LIBRIVOX_EROTICA)!!, "", 0, null)
        assertTrue(adult.any { it.id == "376" })
    }

    @Test fun libriVoxSearchAsksTitleAndAuthorAndAdultListAsksTheEroticaGenre() = runBlocking {
        val asked = mutableListOf<String>()
        AudioStoryRepository.fetchForTest = { asked += it; """{"books":[]}""" }
        AudioStoryRepository.page(AudioStoryCatalog.builtIn(AudioStoryCatalog.LIBRIVOX)!!, "twain", 0, null)
        assertTrue(asked.any { "title=%5Etwain" in it })
        assertTrue(asked.any { "author=twain" in it })
        asked.clear()
        AudioStoryRepository.page(AudioStoryCatalog.builtIn(AudioStoryCatalog.LIBRIVOX_EROTICA)!!, "", 1, null)
        assertTrue(asked.single().contains("genre=Erotica") && asked.single().contains("offset=30"))
    }

    private val archiveSearch = """{"response":{"numFound":3,"docs":[
        {"identifier":"kakababu-ss","title":"Kakababu on Sunday Suspense","creator":"Radio Mirchi","language":"ben"},
        {"identifier":"s-123-ulluwebseries-0011-hot-videos","title":"Bangla Audio Story 2026"},
        {"identifier":"OTRR_Gunsmoke_Singles","title":"Gunsmoke - Single Episodes","subject":["radio","western"]}]}}"""

    @Test fun archiveSearchDropsAdultSpamFromTheGeneralSection() {
        val general = ArchiveParse.docs(archiveSearch, "archive_bangla", adultSection = false)
        assertEquals(listOf("kakababu-ss", "OTRR_Gunsmoke_Singles"), general.map { it.id })
        assertEquals("bn", general.first().language)
        assertEquals(3, ArchiveParse.docs(archiveSearch, "x", adultSection = true).size)
    }

    @Test fun archiveFilesGiveOneFormatInTrackOrder() {
        val meta = """{"files":[
            {"name":"Kakababu SS Kolkatar Jongoley.mp3","format":"VBR MP3","length":"4586.27","track":"03"},
            {"name":"Kakababu SS Bhoyonkor Sundar.mp3","format":"VBR MP3","length":"10763","track":"01"},
            {"name":"Kakababu SS Bhoyonkor Sundar_64kb.mp3","format":"64Kbps MP3","length":"10763","track":"01"},
            {"name":"cover.jpg","format":"JPEG"}]}"""
        val ch = ArchiveParse.chapters(meta, "kakababu-ss")
        assertEquals(2, ch.size)
        assertEquals("Kakababu SS Bhoyonkor Sundar", ch[0].title)
        assertEquals("https://archive.org/download/kakababu-ss/Kakababu%20SS%20Bhoyonkor%20Sundar.mp3", ch[0].url)
        assertEquals(10763L, ch[0].durationSec)
        assertEquals(532L, ArchiveParse.seconds("08:52"))
        assertEquals(3723L, ArchiveParse.seconds("1:02:03"))
    }

    @Test fun audiobookBanglaCardsPlayTheirYouTubeAudio() {
        val html = """<a class="video-card" href="https://audiobookbangla.com/audiobook/arber-12ti-bajar">
            <div class="video-card__thumb"><img src="https://i.ytimg.com/vi/BdWYKqeJzt0/sddefault.jpg" alt="x" loading="lazy">
            <span class="video-card__badge">1:51</span></div><div class="video-card__body">
            <h2 class="video-card__title">আরবের ১২টি বাজার</h2></div></a>"""
        val s = AudiobookBanglaParse.cards(html, AudioStoryCatalog.AUDIOBOOK_BANGLA).single()
        assertEquals("আরবের ১২টি বাজার", s.title)
        assertEquals("bn", s.language)
        assertEquals(111L, s.durationSec)
        val p = AudioStoryCatalog.builtIn(AudioStoryCatalog.AUDIOBOOK_BANGLA)!!
        val t = AudioStoryRepository.tracks(p, s, s.chapters).single()
        assertEquals(dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource.uriFor("BdWYKqeJzt0"), t.uri)
        assertEquals("আরবের ১২টি বাজার", t.title)
        assertEquals("AudiobookBangla", t.folderName)
    }

    @Test fun feedItemsWithAudioAreStories() {
        val xml = """<rss><channel><title>Golpo Night</title><itunes:author>Kollol</itunes:author>
            <itunes:image href="https://ex.org/art.jpg"/>
            <item><title><![CDATA[Episode 1 &amp; more]]></title><guid>ep1</guid><itunes:duration>12:30</itunes:duration>
            <enclosure url="https://ex.org/1.mp3?a=1&amp;b=2" type="audio/mpeg"/></item>
            <item><title>No audio</title></item></channel></rss>"""
        assertEquals("Golpo Night", FeedParse.title(xml))
        val s = FeedParse.items(xml, "feed_x").single()
        assertEquals("Episode 1 & more", s.title)
        assertEquals("https://ex.org/1.mp3?a=1&b=2", s.chapters.single().url)
        assertEquals(750L, s.durationSec)
        assertEquals("https://ex.org/art.jpg", s.cover)
        assertEquals("Kollol", s.author)
    }

    @Test fun adultStoriesStartOffAndNeedTheSwitchAndTheAgeCheck() {
        val s0 = AudioStoryPrefs.load(ctx)
        assertFalse(s0.adultOn)
        assertFalse(s0.adultOpen)
        AudioStoryPrefs.setAdult(ctx, true)
        assertFalse("the switch alone doesn't open 18+", AudioStoryPrefs.state.value.adultOpen)
        AudioStoryPrefs.confirmAge(ctx)
        assertTrue(AudioStoryPrefs.state.value.adultOpen)
        AudioStoryPrefs.setAdult(ctx, false)
        AudioStoryPrefs.setAdult(ctx, true)
        assertFalse("turning it off forgets the age check", AudioStoryPrefs.state.value.adultOpen)
        AudioStoryPrefs.forget()
        assertTrue("kept across a restart", AudioStoryPrefs.load(ctx).adultOn)
    }

    @Test fun providersToggleAndAddedFeedsAreKeptAndRemovable() {
        AudioStoryPrefs.load(ctx)
        AudioStoryPrefs.setEnabled(ctx, AudioStoryCatalog.ARCHIVE_OTR, false)
        val feed = dev.asfakul.yumeiro.audiostory.StoryFeeds.feed("", "Golpo Night", "https://ex.org/feed.xml", listOf("bn"), adult = true)
        AudioStoryPrefs.add(ctx, feed)
        AudioStoryPrefs.setLanguage(ctx, "bn")
        AudioStoryPrefs.forget()
        val s = AudioStoryPrefs.load(ctx)
        assertFalse(s.enabled(AudioStoryCatalog.builtIn(AudioStoryCatalog.ARCHIVE_OTR)!!))
        val added = s.added.single()
        assertEquals("Golpo Night", added.name)
        assertEquals(Audience.ADULT, added.audience)
        assertEquals(SourceKind.FEED, added.kind)
        assertEquals("https://ex.org", added.site)
        assertEquals("bn", s.language)
        AudioStoryPrefs.remove(ctx, added.id)
        assertTrue(AudioStoryPrefs.state.value.added.isEmpty())
    }

    @Test fun theLanguageFilterKeepsProvidersThatSpeakIt() {
        val bn = AudioStoryCatalog.BUILT_IN.filter { AudioStoryCatalog.speaks(it, "bn") }.map { it.id }
        assertTrue(AudioStoryCatalog.LIBRIVOX in bn && AudioStoryCatalog.AUDIOBOOK_BANGLA in bn && AudioStoryCatalog.ARCHIVE_BANGLA in bn)
        assertFalse(AudioStoryCatalog.ARCHIVE_OTR in bn)
        assertEquals(AudioStoryCatalog.BUILT_IN.size, AudioStoryCatalog.BUILT_IN.count { AudioStoryCatalog.speaks(it, null) })
    }

    @Test fun everyBuiltInHasANameLanguagesATagAndAKind() {
        AudioStoryCatalog.BUILT_IN.forEach { p ->
            assertTrue(p.name.isNotBlank() && p.languages.isNotEmpty() && p.types.isNotEmpty() && p.site.startsWith("https://"))
        }
        assertTrue(AudioStoryCatalog.BUILT_IN.any { it.adult })
        assertTrue(AudioStoryCatalog.BUILT_IN.count { !it.adult } >= 4)
    }

    @Test fun audioStoriesIsInYumeiroSpaceWithItsOwnLook() {
        assertTrue(NavPrefs.Shortcut.AUDIO_STORIES in SpacePrefs.DEFAULTS)
        assertTrue(dev.asfakul.yumeiro.ui.components.ToolLooks.of("audio_stories").kanji != null)
    }
}
