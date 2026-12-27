package tv.own.owntv.mobile.picks

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.model.HomeRow
import tv.own.owntv.mobile.titles.KnownTitle
import tv.own.owntv.mobile.titles.TitleCatalogue
import tv.own.owntv.mobile.titles.TitleIndex

class PicksTest {
    private val duneOld = WantedTitle(841, 1984, listOf("Duna", "Dune"), family = false)
    private val dune = WantedTitle(438631, 2021, listOf("Duna", "Dune"), family = false)
    private val wicked = WantedTitle(402431, 2024, listOf("Wicked"), family = true)
    private val films = WantedTitles(listOf(dune, duneOld, wicked), isFilm = true)

    private fun WantedTitles.named(name: String, year: Int? = null, index: TitleIndex = TitleIndex.EMPTY) = match(name, year, null, index)?.id

    @Test
    fun aFilmIsFoundByEitherNameAndItsYear() {
        assertEquals(dune.id, films.named("Duna (2021) (Legendado)"))
        assertEquals(dune.id, films.named("DUNE 4K", 2022))
        assertEquals(duneOld.id, films.named("Duna (1984)"))
        assertNull(films.named("Duna (2000)"))
        assertNull(films.named("Duna: Parte Dois (2024)"))
    }

    @Test
    fun aFilmWithoutAYearIsLeftOutUnlessTmdbKnowsIt() {
        assertNull(films.named("Wicked"))
        val known = TitleIndex(TitleCatalogue(listOf(KnownTitle(wicked.id, 2024, 1, 5000, listOf("wicked")))), emptyMap())
        assertEquals(wicked.id, films.named("Wicked", index = known))
    }

    @Test
    fun tmdbsNumberOutweighsTheName() {
        // Another film called Wicked, which is not wanted.
        val other = TitleIndex(TitleCatalogue(listOf(KnownTitle(1, 2023, 1, 100, listOf("wicked")))), emptyMap())
        assertNull(films.named("Wicked (2023)", index = other))
    }

    @Test
    fun aShowMayHaveNoYearOrThatOfItsNewestSeason() {
        val shows = WantedTitles(listOf(WantedTitle(1396, 2008, listOf("Breaking Bad"), family = false)), isFilm = false)
        assertEquals(1396, shows.named("Breaking Bad"))
        assertEquals(1396, shows.named("Breaking Bad (2013)"))
        assertNull(shows.named("Breaking Bad (1999)"))
    }

    @Test
    fun theOrderKeepsRbzRowsAmongCores() {
        val core = listOf(HomeRow.HERO, HomeRow.LIVE_SPORTS, HomeRow.FAVORITE_MOVIES)
        val byDefault = HomeSection.arrange(core, emptyList())
        assertEquals(core.map { it.name } + listOf("rbztv:OSCARS", "rbztv:TOP_SHOWS", "rbztv:TOP_FILMS"), byDefault.map { it.key })

        val stored = listOf("rbztv:OSCARS", "HERO", "rbztv:TOP_FILMS", "LIVE_SPORTS", "FAVORITE_MOVIES", "rbztv:GONE")
        // Core's rows were moved elsewhere since: its order counts, ours stand where they stood.
        val moved = HomeSection.arrange(listOf(HomeRow.LIVE_SPORTS, HomeRow.HERO, HomeRow.FAVORITE_MOVIES, HomeRow.FAVORITE_SERIES), stored)
        assertEquals(
            listOf("rbztv:OSCARS", "LIVE_SPORTS", "rbztv:TOP_FILMS", "HERO", "FAVORITE_MOVIES", "FAVORITE_SERIES", "rbztv:TOP_SHOWS"),
            moved.map { it.key },
        )
    }

    @Test
    fun whatWasFoundIsReadOnlyForItsStamp() {
        val found = mapOf(841 to listOf(5L, 9L), 402431 to listOf(7L))
        val text = FoundFile.write(found, "10 20")
        assertEquals(found, FoundFile.read(text, "10 20"))
        assertNull(FoundFile.read(text, "11 20"))
        assertEquals(emptyMap<Int, List<Long>>(), FoundFile.read(FoundFile.write(emptyMap(), "1"), "1"))
    }

    @Test
    fun theNomineesAreReadLatestFirst() {
        val films = File("src/main/assets/oscars.tsv").bufferedReader().useLines(OscarFilm::read)
        assertTrue(films.size > 3900)
        assertEquals(films.sortedByDescending { it.ceremony }.map { it.ceremony }, films.map { it.ceremony })
        assertEquals(films.size, films.distinctBy { it.title.id }.size)
        val parasite = films.first { it.title.id == 496243 }
        assertEquals(listOf(92, 2020), listOf(parasite.ceremony, parasite.held))
        assertTrue(parasite.won)
    }

    /** With playlists at hand (their folder in RBZ_LIST), how much of the Oscars it has. */
    @Test
    fun aRealPlaylist() {
        val folder = System.getenv("RBZ_LIST")?.let(::File) ?: return
        val nominees = File("src/main/assets/oscars.tsv").bufferedReader().useLines(OscarFilm::read)
        val wanted = WantedTitles(nominees.map { it.title }, isFilm = true)
        val names = folder.listFiles().orEmpty().filter { it.extension == "m3u8" }.flatMap { f ->
            f.useLines { lines -> lines.filter { it.startsWith("#EXTINF") && "tvg-type=\"movie\"" in it }.map { it.substringAfterLast("\",") }.toList() }
        }
        val start = System.nanoTime()
        val found = names.mapNotNullTo(HashSet()) { wanted.named(it) }
        println("RBZ entries=${names.size} found=${found.size} noYear=${names.count { !Regex("\\(\\d{4}\\)").containsMatchIn(it) }} ms=${(System.nanoTime() - start) / 1_000_000}")
    }
}
