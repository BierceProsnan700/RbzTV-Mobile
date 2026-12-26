package tv.own.owntv.mobile.titles

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.mobile.anime.AnimeGenre
import tv.own.owntv.mobile.movies.MovieGenre
import tv.own.owntv.mobile.movies.isGenre
import tv.own.owntv.mobile.series.SeriesGenre
import tv.own.owntv.mobile.ui.screens.library.MovieGrouping

class TitleCatalogueTest {
    private var last = 0

    private fun title(name: String, year: Int, mask: Int, votes: Int = 100, original: String = name) =
        KnownTitle(++last, year, mask, votes, listOf(name, original).map(TitleCatalogue::spaced).distinct())

    private fun TitleCatalogue.named(title: String, year: Int? = null) = find(TitleCatalogue.fold(title), year)

    private val catalogue = TitleCatalogue(
        listOf(
            title("Duna", 1984, 1, 4000), title("Duna", 2021, 2, 13000), title("Missão: Impossível 2", 2000, 4),
            title("Velozes & Furiosos 9", 2021, 8, original = "F9"), title("Sem data", 0, 16),
        ),
    )
    private val index = TitleIndex(catalogue, emptyMap())

    /** Which of [names] a list in this order shows. */
    private fun shown(vararg names: String): List<String> {
        val grouping = MovieGrouping(index)
        return names.filterIndexed { i, name -> grouping.shows(i + 1L, name, null) }
    }

    @Test
    fun aNameIsFoundHoweverItIsWritten() {
        assertEquals(4, catalogue.named("MISSAO IMPOSSIVEL 2")?.mask)
        assertEquals(8, catalogue.named("Velozes e Furiosos 9", 2021)?.mask)
        assertEquals(catalogue.named("Velozes e Furiosos 9"), catalogue.named("F9"))
        assertNull(catalogue.named("Missão Impossível 3"))
        assertNull(catalogue.named(""))
    }

    @Test
    fun theYearTellsARemakeApart() {
        assertEquals(TitleMatch(1, 1), catalogue.named("Duna", 1984))
        assertEquals(TitleMatch(1, 1), catalogue.named("Duna", 1985))
        assertEquals(TitleMatch(2, 2), catalogue.named("Duna", 2022))
        assertNull(catalogue.named("Duna", 2000))
        assertEquals(16, catalogue.named("Sem data", 1999)?.mask)
    }

    @Test
    fun aNameOfTwoFilmsHasGenresButNoNumber() {
        assertEquals("the better known's genres", TitleMatch(2, 0), catalogue.named("Duna"))
        assertEquals(0, index.idOf("Duna [DUB]", null))
        assertEquals(2, index.idOf("Duna (2021) [DUB]", null))
    }

    @Test
    fun aShowMayBeDatedByItsNewestSeason() {
        assertEquals(TitleMatch(4, 0), catalogue.find("missaoimpossivel2", 2006, laterYears = true))
        assertNull(catalogue.find("missaoimpossivel2", 1990, laterYears = true))
    }

    @Test
    fun aSliceIsReadAsItWasWritten() {
        val bytes = ByteArrayOutputStream().also { TitleCatalogue.write(listOf(title("Velozes & Furiosos", 2001, 2, 13000, "The Fast and the Furious")), it) }.toByteArray()
        val read = TitleCatalogue.read(ByteArrayInputStream(bytes)).single()
        assertEquals(listOf(last, 2001, 2, 13000), listOf(read.id, read.year, read.mask, read.votes))
        assertTrue(TitleCatalogue.isCurrent(ByteArrayInputStream(bytes)))
        assertEquals(listOf("velozes e furiosos", "the fast and the furious"), read.names)
    }

    @Test
    fun copiesUnderOtherNamesAreOneFilm() {
        assertEquals(listOf("F9 (2021)"), shown("F9 (2021)", "Velozes & Furiosos 9 [DUB]", "Velozes e Furiosos 9 (2021) 4K"))
        assertEquals(listOf("Duna (1984)", "Duna (2021)"), shown("Duna (1984)", "Duna (2021)", "Duna (2021) [LEG]"))
        val found = listOf("F9", "Velozes & Furiosos 9 [L]", "Velozes & Furiosos 8")
        assertEquals(found.take(2), MovieGrouping.copiesOf(found[0], found, { it }, { null }, { index.idOf(it, null) }).same)
        assertEquals("the names to look for, without the word the playlist may write as &", listOf("velozes furiosos 9", "f9"), index.searchesFor(4))
    }

    @Test
    fun aSearchGivesANumberOnlyForTheVeryName() {
        val play = title("Minha Mãe é uma Peça: O Filme", 2013, 32)
        assertEquals(TitleMatch(32, 0), TitleAnswers.pick("minhamaeeumapeca", null, listOf(play)).match)
        assertEquals(TitleMatch(32, play.id), TitleAnswers.pick("minhamaeeumapecaofilme", 2013, listOf(play, title("Outro", 2013, 1))).match)
        val twins = listOf(title("Gêmeos", 2010, 1), title("Gêmeos", 2010, 2))
        assertEquals(TitleMatch(1, 0), TitleAnswers.pick("gemeos", 2010, twins).match)
        assertEquals(TitleAnswer.MISSING, TitleAnswers.pick("nada", 2010, emptyList()))
    }

    @Test
    fun aFilmIsInAllItsGenres() {
        val mask = MovieGenre.maskOf(listOf(28, 53, 10770))
        assertEquals(listOf(MovieGenre.ACTION, MovieGenre.SUSPENSE), MovieGenre.entries.filter { it.isIn(mask) })
        assertEquals(listOf(MovieGenre.OTHERS), MovieGenre.entries.filter { it.isIn(MovieGenre.maskOf(emptyList())) })
    }

    @Test
    fun aShowIsInItsGenresAndItsKind() {
        fun genres(ids: List<Int>, language: String) = SeriesGenre.entries.filter { it.isIn(SeriesGenre.maskOf(ids, language)) }
        assertEquals(listOf(SeriesGenre.CRIME, SeriesGenre.DRAMA, SeriesGenre.MYSTERY), genres(listOf(80, 18, 9648), "fr"))
        assertEquals(listOf(SeriesGenre.DRAMA, SeriesGenre.SOAPS), genres(listOf(10766, 18), "pt"))
        assertEquals(listOf(SeriesGenre.DRAMA, SeriesGenre.TURKISH), genres(listOf(18), "tr"))
        assertEquals(listOf(SeriesGenre.DRAMA, SeriesGenre.ASIAN_DRAMAS), genres(listOf(18), "ko"))
        assertEquals(listOf(SeriesGenre.REALITY), genres(listOf(10764), "ko"))
        assertEquals("an anime is in the anime categories alone", listOf(SeriesGenre.ANIME), genres(listOf(16, 10759), "ja"))
        assertEquals(listOf(SeriesGenre.OTHERS), genres(emptyList(), "en"))
    }

    @Test
    fun aGenreIsKnownByItsKey() {
        MovieGenre.entries.forEach { assertEquals(it, MovieGenre.of(it.key)) }
        SeriesGenre.shown.forEach { assertEquals(it, SeriesGenre.of(it.key)) }
        assertNull(MovieGenre.of(AnimeGenre.ACTION.key))
        assertNull(SeriesGenre.of(MovieGenre.DRAMA.key))
        assertTrue(AnimeGenre.ACTION.key.isGenre && SeriesGenre.DRAMA.key.isGenre && MovieGrouping.appliesTo(MovieGenre.ACTION.key))
        assertFalse(LiveKey.Custom("mine").isGenre || LiveKey.All.isGenre)
    }

    @Test
    fun theSlicesCoverEveryYearOnce() {
        val films = TitleSlice.movies(2026)
        val shows = TitleSlice.series(2026)
        listOf(films, shows).forEach { slices -> assertEquals(slices.size, slices.map { it.name }.toSet().size) }
        assertEquals((1915..2026).toList(), films.mapNotNull { it.query["primary_release_year"]?.toInt() }.sorted())
        assertEquals((1950..2026).toList(), shows.mapNotNull { it.query["first_air_date_year"]?.toInt() }.sorted())
        assertEquals("1915-01-01", films.mapNotNull { it.query["primary_release_date.gte"] }.min())
        assertEquals("2026-12-31", shows.mapNotNull { it.query["first_air_date.lte"] }.max())
        assertEquals(listOf("pt-2020", "world-2026", "world-2025"), films.filter { it.isRecent }.map { it.name })
        assertEquals(listOf("pt-2020", "tr-2020", "ko-2020", "soap-2020", "world-2026", "world-2025"), shows.filter { it.isRecent }.map { it.name })
    }

    @Test
    fun aSliceOfTheVersionBeforeIsStillRead() {
        val bytes = ByteArrayOutputStream().also { out ->
            java.io.DataOutputStream(out).run { writeInt(1); writeInt(7); writeShort(1994); writeInt(4); writeInt(20616); writeByte(1); writeUTF("o rei leao") }
        }.toByteArray()
        assertFalse(TitleCatalogue.isCurrent(ByteArrayInputStream(bytes)))
        assertEquals(listOf("o rei leao"), TitleCatalogue.read(ByteArrayInputStream(bytes)).single().names)
    }

    private val remade = TitleCatalogue(
        listOf(
            KnownTitle(812, 1992, 1, 12509, listOf("aladdin"), "/cartoon.jpg"), KnownTitle(420817, 2019, 2, 11001, listOf("aladdin"), "/live.jpg"),
            KnownTitle(343693, 1992, 4, 71, listOf("aladdin")), KnownTitle(597, 1997, 8, 26000, listOf("titanic"), "/ship.jpg"), KnownTitle(16535, 1953, 8, 200, listOf("titanic")),
        ),
    ).let { TitleIndex(it, emptyMap()) }

    @Test
    fun aTitleHardlyAnybodyKnowsDoesNotCloudTheOneMeant() {
        assertEquals(812, remade.idOf("Aladdin (1992)", null))
        assertEquals(597, remade.idOf("Titanic", null))
        assertEquals(16535, remade.idOf("Titanic (1953)", null))
        assertTrue(remade.namesakesOf("Titanic", null).isEmpty())
        assertTrue(remade.namesakesOf("Aladdin", 1992).isEmpty())
        assertEquals(listOf(812, 420817, 343693), remade.namesakesOf("Aladdin [L]", null).map { it.id })
    }

    @Test
    fun thePosterTellsWhichOfTwoFilmsItIs() {
        assertEquals(420817, remade.idOf("Aladdin", null, "https://image.tmdb.org/t/p/w600_and_h900_bestv2/live.jpg"))
        assertEquals(0, remade.idOf("Aladdin", null, "http://server/live.jpg"))
        assertEquals(0, remade.idOf("Aladdin", null, "https://image.tmdb.org/t/p/w500/other.jpg"))
        assertEquals("/ship.jpg", remade.posterOf(597))
        assertNull(remade.posterOf(343693))
    }

    @Test
    fun aRemakeAndItsOriginalAreNeverJoinedByACopyWithoutAYear() {
        val names = listOf("Aladdin", "Aladdin [L]", "Aladdin (1992)", "Aladdin (2019)", "Aladdin (2019) [L]")
        fun shown(list: List<String>, isFilm: Boolean) = MovieGrouping(remade, isFilm).let { g -> list.filterIndexed { i, n -> g.shows(i.toLong(), n, null) } }
        assertEquals(listOf("Aladdin", "Aladdin (1992)", "Aladdin (2019)"), shown(names, isFilm = true))
        assertEquals("it is on the pages of the others", listOf("Aladdin (2019)", "Aladdin (1992)"), shown(listOf(names[3], names[0], names[2]), isFilm = true))
        assertEquals("a show's page has nowhere to put it", listOf("Aladdin (2019)", "Aladdin", "Aladdin (1992)"), shown(listOf(names[3], names[0], names[1], names[2]), isFilm = false))
        fun copies(of: String) = MovieGrouping.copiesOf(of, names, { it }, { null }, { remade.idOf(it, null) }, { remade.namesakesOf(it, null).isNotEmpty() })
        assertEquals(listOf("Aladdin (2019)", "Aladdin (2019) [L]"), copies("Aladdin (2019)").same)
        assertEquals(listOf("Aladdin", "Aladdin [L]"), copies("Aladdin (1992)").unsure)
        assertEquals(listOf("Aladdin", "Aladdin [L]"), copies("Aladdin").same)
    }

    @Test
    fun theLengthTellsWhichOfTwoFilmsItIs() {
        val minutes = mapOf(812 to 90, 420817 to 128, 343693 to null)
        assertEquals(812, FilmLengths.pick(88 * 60, minutes))
        assertEquals(420817, FilmLengths.pick(127 * 60 + 40, minutes))
        assertEquals(0, FilmLengths.pick(105 * 60, minutes))
        assertEquals("two of nearly one length", 0, FilmLengths.pick(90 * 60, mapOf(1 to 90, 2 to 93)))
        assertEquals(0, FilmLengths.pick(90 * 60, emptyMap()))
    }

    private fun parts(vararg films: Pair<String, Int>) = films.map { (name, year) -> title(name.substringBefore('|'), year, 1, original = name.substringAfter('|')) }

    @Test
    fun aNumberedFilmIsFoundInItsCollection() {
        val lion = parts("O Rei Leão|The Lion King" to 1994, "O Rei Leão II: O Reino de Simba|The Lion King II: Simba's Pride" to 1998, "O Rei Leão 3: Hakuna Matata|The Lion King 1½" to 2004)
        assertEquals(lion.map { it.id }, (1..3).map { Sequels.pick("O Rei Leao", it, null, lion)?.id })
        assertNull(Sequels.pick("O Rei Leao", 4, null, lion))
        assertNull("the year says otherwise", Sequels.pick("O Rei Leao", 1, 2019, lion))
        val shrek = parts("Shrek" to 2001, "Shrek 2" to 2004, "Shrek Terceiro" to 2007, "Shrek Para Sempre" to 2010, "Shrek 5" to 2027)
        assertEquals(shrek[2].id, Sequels.pick("Shrek", 3, null, shrek)?.id)
        val wars = parts("Guerra nas Estrelas" to 1977, "O Império Contra-Ataca" to 1980, "O Retorno de Jedi" to 1983, "Star Wars: Episódio I - A Ameaça Fantasma" to 1999)
        assertEquals(wars[3].id, Sequels.pick("Star Wars", 1, null, wars)?.id)
        assertNull("they did not come out in the order of their numbers", Sequels.pick("Star Wars", 2, null, wars))
        val potter = parts("Harry Potter e a Pedra Filosofal" to 2001, "Harry Potter e a Câmara Secreta" to 2002, "Harry Potter e as Relíquias da Morte: Parte 1" to 2010)
        assertEquals(potter[0].id, Sequels.pick("Harry Potter", 1, null, potter)?.id)
        val mob = parts("O Poderoso Chefão" to 1972, "O Poderoso Chefão: Parte II" to 1974)
        assertEquals(mob[1].id, Sequels.pick("O Poderoso Chefao", 2, null, mob)?.id)
        val men = parts("X-Men" to 2000, "X-Men 2" to 2003, "X-Men: O Confronto Final" to 2006)
        assertEquals(men.map { it.id }, (1..3).map { Sequels.pick("X-Men", it, null, men)?.id })
    }

    @Test
    fun aNumberedNameAndItsCollection() {
        assertEquals("O Rei Leao" to 1, Sequels.split("O Rei Leao 1"))
        assertEquals("Rocky" to 5, Sequels.split("Rocky V"))
        assertNull(Sequels.split("1917"))
        assertNull(Sequels.split("Blade Runner 2049"))
        assertNull(Sequels.split("Aladdin"))
        assertTrue(Sequels.isCollection("O Rei Leão: Coleção", "O Rei Leao") && Sequels.isCollection("Velozes & Furiosos: Coleção", "Velozes e Furiosos"))
        assertFalse(Sequels.isCollection("O Rei Leão (Reboot): Coleção", "O Rei Leao") || Sequels.isCollection("Lego Star Wars", "Star Wars"))
    }
}
