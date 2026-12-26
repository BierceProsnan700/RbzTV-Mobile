package tv.own.owntv.mobile.titles

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.abs
import tv.own.owntv.mobile.anime.AnimePicker
import tv.own.owntv.mobile.anime.GenreCatalogue
import tv.own.owntv.mobile.ui.screens.library.MovieName

/** A film or a show as TMDB lists it: its number there, the year it came out (0: not known), its genres as bits, its votes, its [names] as [TitleCatalogue.spaced] writes them and the path of its [poster], empty without one. */
class KnownTitle(val id: Int, val year: Int, val mask: Int, val votes: Int, val names: List<String>, val poster: String = "")

/** What a playlist's title is: its genres and its number on TMDB, 0 when only the genres are certain enough to use. */
data class TitleMatch(val mask: Int, val id: Int)

/** The titles TMDB lists, found by name and year. Of two equally near, the better known wins. */
class TitleCatalogue(listed: List<KnownTitle>) {
    private class Named(val hash: Long, val title: KnownTitle)

    private val titles = listed.distinctBy { it.id }.sortedBy { it.id }
    private val named = titles.flatMap { t -> t.names.map { Named(GenreCatalogue.hash(it.replace(" ", "")), t) } }
        .sortedWith(compareBy<Named> { it.hash }.thenByDescending { it.title.votes })
    private val hashes = LongArray(named.size) { named[it].hash }

    /**
     * The title called [folded]. Its [year] may be a year off, as premieres differ between countries; one further off
     * is another title, unless [laterYears]: playlists date a show by its newest season. Two titles it may be equally
     * well give no number, so their copies are never taken for one another's; one hardly anybody knows does not count.
     */
    fun find(folded: String, year: Int?, laterYears: Boolean = false): TitleMatch? {
        val fitting = fitting(folded, year)
        if (fitting.isNotEmpty()) return TitleMatch(fitting.first().mask, certainOf(fitting)?.id ?: 0)
        return if (laterYears && year != null) called(folded).firstOrNull { it.year < year }?.let { TitleMatch(it.mask, 0) } else null
    }

    /** Every title [folded] and its [year] may stand for, the best known first. */
    fun fitting(folded: String, year: Int?): List<KnownTitle> {
        val same = called(folded)
        if (year == null) return same
        val near = same.filter { it.year != 0 && abs(it.year - year) <= YEARS_APART }
        return near.filter { it.year == year }.ifEmpty { near }.ifEmpty { same.filter { it.year == 0 } }
    }

    /** The names of the title with this number. */
    fun namesOf(id: Int): List<String> = titleOf(id)?.names.orEmpty()

    /** The path of its poster; null without one, or when the catalogue does not have the title. */
    fun posterOf(id: Int): String? = titleOf(id)?.poster?.ifEmpty { null }

    private fun titleOf(id: Int): KnownTitle? = titles.binarySearchBy(id) { it.id }.takeIf { it >= 0 }?.let(titles::get)

    private fun called(folded: String): List<KnownTitle> {
        if (folded.isEmpty()) return emptyList()
        val hash = GenreCatalogue.hash(folded)
        var first = hashes.binarySearch(hash)
        if (first < 0) return emptyList()
        while (first > 0 && hashes[first - 1] == hash) first--
        return generateSequence(first) { it + 1 }.takeWhile { it < hashes.size && hashes[it] == hash }.map { named[it].title }.toList()
    }

    companion object {
        const val YEARS_APART = 1

        /** How many times the votes of its namesakes a title needs to be the one meant. */
        private const val FAR_BETTER_KNOWN = 50

        /** Starts a file that has the posters; the ones before started with their number of titles. */
        private const val WITH_POSTERS = -2

        /** The one of [fitting] that is meant for certain: the only one, or by far the best known. */
        fun certainOf(fitting: List<KnownTitle>): KnownTitle? {
            val best = fitting.maxByOrNull { it.votes } ?: return null
            return best.takeIf { fitting.all { it === best || best.votes >= it.votes.coerceAtLeast(1) * FAR_BETTER_KNOWN } }
        }

        /** [title] by its letters alone. "Velozes & Furiosos" is also written "Velozes e Furiosos". */
        fun fold(title: String): String = AnimePicker.fold(spelledOut(title))

        /** [fold] with the words still apart, as the playlists can be searched for them. */
        fun spaced(title: String): String = AnimePicker.spaced(spelledOut(title))

        private fun spelledOut(title: String) = if ('&' in title) title.replace("&", " e ") else title

        fun read(from: InputStream): List<KnownTitle> = DataInputStream(from.buffered()).use { data ->
            val first = data.readInt()
            val posters = first == WITH_POSTERS
            List(if (posters) data.readInt() else first) {
                KnownTitle(
                    data.readInt(), data.readShort().toInt(), data.readInt(), data.readInt(), List(data.readByte().toInt()) { data.readUTF() },
                    if (posters) data.readUTF() else "",
                )
            }
        }

        /** Whether what [write] wrote has all that is kept today. */
        fun isCurrent(from: InputStream): Boolean = DataInputStream(from).use { it.readInt() == WITH_POSTERS }

        fun write(titles: List<KnownTitle>, to: OutputStream) = DataOutputStream(to.buffered()).use { data ->
            data.writeInt(WITH_POSTERS); data.writeInt(titles.size)
            titles.forEach { t ->
                data.writeInt(t.id); data.writeShort(t.year); data.writeInt(t.mask); data.writeInt(t.votes)
                data.writeByte(t.names.size); t.names.forEach(data::writeUTF); data.writeUTF(t.poster)
            }
        }
    }
}

/** What TMDB answered to the search of a name the catalogue does not have; [MISSING] when it has no such title. */
data class TitleAnswer(val match: TitleMatch, val names: List<String>, val poster: String = "") {
    companion object {
        val MISSING = TitleAnswer(TitleMatch(0, 0), emptyList())
    }
}

/** All this phone knows of TMDB's films, or of its shows: the [catalogue] and the [answers] to what was searched. */
class TitleIndex(val catalogue: TitleCatalogue, val answers: Map<String, TitleAnswer>, private val laterYears: Boolean = false) {
    private val searched by lazy { answers.values.filter { it.match.id != 0 }.associateBy { it.match.id } }

    /** What the title written [folded] is; null when it was not looked for yet. */
    fun match(folded: String, year: Int?): TitleMatch? = catalogue.find(folded, year, laterYears) ?: answers[keyOf(folded, year)]?.match

    /**
     * The TMDB number of a playlist's entry; 0 when it is not certain. Of several titles of its name, it is the one
     * whose poster the playlist shows ([poster], a link).
     */
    fun idOf(name: String, year: Int?, poster: String? = null): Int {
        val folded = TitleCatalogue.fold(MovieName.clean(name))
        val own = yearOf(name, year)
        val match = match(folded, own) ?: return 0
        if (match.id != 0) return match.id
        val picture = poster?.takeIf { TMDB_IMAGES in it }?.substringAfterLast('/')?.ifEmpty { null } ?: return 0
        return catalogue.fitting(folded, own).filter { it.poster.endsWith(picture) }.singleOrNull()?.id ?: 0
    }

    /** The titles an entry without a year may be, when nothing tells which: a film and its remakes. */
    fun namesakesOf(name: String, year: Int?): List<KnownTitle> =
        if (yearOf(name, year) != null) emptyList()
        else catalogue.fitting(TitleCatalogue.fold(MovieName.clean(name)), null).takeIf { it.size > 1 && TitleCatalogue.certainOf(it) == null }.orEmpty()

    /** The path of the poster of the title with this number. */
    fun posterOf(id: Int): String? = if (id == 0) null else catalogue.posterOf(id) ?: searched[id]?.poster?.ifEmpty { null }

    /** The words to search the playlists for, to find the title with this number under each of its names. */
    fun searchesFor(id: Int): List<String> = if (id == 0) emptyList() else catalogue.namesOf(id).ifEmpty { searched[id]?.names.orEmpty() }
        // "Velozes & Furiosos" has no word "e".
        .map { name -> name.split(' ').filter { it != "e" }.joinToString(" ") }.filter { it.isNotEmpty() }.distinct()

    companion object {
        /** What a link to a picture of TMDB has. */
        const val TMDB_IMAGES = "tmdb.org/"

        val EMPTY = TitleIndex(TitleCatalogue(emptyList()), emptyMap())

        /** What the answer of a search is kept under. */
        fun keyOf(folded: String, year: Int?): String = folded + "|" + (year ?: "")

        /** The year in the entry's name, else the [listed] one. */
        fun yearOf(name: String, listed: Int?): Int? = MovieName.year(name) ?: listed?.takeIf { it > 0 }
    }
}
