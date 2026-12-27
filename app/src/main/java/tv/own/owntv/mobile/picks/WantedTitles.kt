package tv.own.owntv.mobile.picks

import kotlin.math.abs
import tv.own.owntv.mobile.titles.TitleCatalogue
import tv.own.owntv.mobile.titles.TitleIndex
import tv.own.owntv.mobile.ui.screens.library.MovieName

/** A title a row of Home would like to show: its number on TMDB, the year it came out and its names. [family]: fit for a kids profile. */
data class WantedTitle(val id: Int, val year: Int, val names: List<String>, val family: Boolean)

/** A film nominated for an Oscar: at which [ceremony], the year that was [held], and whether it [won] any. */
data class OscarFilm(val title: WantedTitle, val ceremony: Int, val held: Int, val won: Boolean) {
    companion object {
        /** The films of assets/oscars.tsv, in its order: the latest ceremony first. */
        fun read(lines: Sequence<String>): List<OscarFilm> = lines.filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
            val (id, ceremony, held, won, family) = line.split('\t')
            val (year, title, original) = line.split('\t').drop(5)
            OscarFilm(WantedTitle(id.toInt(), year.toInt(), listOf(title, original).distinct(), family == "1"), ceremony.toInt(), held.toInt(), won == "1")
        }.toList()
    }
}

/** Finds which wanted title an entry of a playlist is. */
internal class WantedTitles(titles: List<WantedTitle>, private val isFilm: Boolean) {
    private val named: Map<String, List<WantedTitle>> = titles
        .flatMap { t -> t.names.map { TitleCatalogue.fold(it) }.filter { it.isNotEmpty() }.distinct().map { it to t } }
        .groupBy({ it.first }, { it.second })

    /**
     * The wanted title the entry [name] is, null when it is none or may be another of that name. TMDB's number decides
     * when [index] knows it; else the year does. A film without one is left out: it may be a remake.
     */
    fun match(name: String, year: Int?, poster: String?, index: TitleIndex): WantedTitle? {
        val called = named[TitleCatalogue.fold(MovieName.clean(name))] ?: return null
        val id = index.idOf(name, year, poster)
        if (id != 0) return called.firstOrNull { it.id == id }
        val own = TitleIndex.yearOf(name, year)
        if (own == null) return called.singleOrNull()?.takeIf { !isFilm && index.namesakesOf(name, year).isEmpty() }
        val near = called.filter { abs(it.year - own) <= TitleCatalogue.YEARS_APART }
        return near.firstOrNull { it.year == own } ?: near.singleOrNull()
            // Playlists date a show by its newest season.
            ?: called.filter { !isFilm && it.year < own }.singleOrNull()
    }
}

/** The titles of a row as kept on the phone, one on a line. */
internal object WantedFile {
    fun write(titles: List<WantedTitle>): String =
        titles.joinToString("\n") { t -> (listOf(t.id, t.year, if (t.family) 1 else 0) + t.names.map { it.replace(SPACE, " ") }).joinToString("\t") }

    fun read(text: String): List<WantedTitle> = text.lines().filter { it.isNotEmpty() }.map { line ->
        val parts = line.split('\t')
        WantedTitle(parts[0].toInt(), parts[1].toInt(), parts.drop(3), parts[2] == "1")
    }

    private val SPACE = Regex("""\s+""")
}
