package tv.own.owntv.mobile.movies

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.abs
import tv.own.owntv.mobile.anime.AnimePicker
import tv.own.owntv.mobile.anime.GenreCatalogue

/** One name of a film, as the hash of its letters, with the year it came out (0: not known), its genres and its votes on TMDB. */
class NamedMovie(val name: Long, val year: Int, val mask: Int, val votes: Int)

/** The genres of the films TMDB lists, found by name and year. Of two films equally near, the better known wins. */
class MovieCatalogue(movies: List<NamedMovie>) {
    private val sorted = movies.sortedWith(compareBy<NamedMovie> { it.name }.thenByDescending { it.votes })
    private val names = LongArray(sorted.size) { sorted[it].name }

    /**
     * The genres of the film called [folded]. Its [year] may be a year off, as premieres differ between countries; one
     * further off is another film. Null when none is known.
     */
    fun find(folded: String, year: Int?): Int? {
        if (folded.isEmpty()) return null
        val name = GenreCatalogue.hash(folded)
        val at = names.binarySearch(name)
        if (at < 0) return null
        var first = at
        while (first > 0 && names[first - 1] == name) first--
        val same = generateSequence(first) { it + 1 }.takeWhile { it < names.size && names[it] == name }.map(sorted::get)
        if (year == null) return same.first().mask
        return same.filter { it.year == 0 || abs(it.year - year) <= YEARS_APART }.minByOrNull { if (it.year == 0) YEARS_APART + 1 else abs(it.year - year) }?.mask
    }

    companion object {
        const val YEARS_APART = 1

        /** [title] by its letters alone. "Velozes & Furiosos" is also written "Velozes e Furiosos". */
        fun fold(title: String): String = AnimePicker.fold(if ('&' in title) title.replace("&", " e ") else title)

        fun read(from: InputStream): List<NamedMovie> = DataInputStream(from.buffered()).use { data ->
            List(data.readInt()) { NamedMovie(data.readLong(), data.readShort().toInt(), data.readInt(), data.readInt()) }
        }

        fun write(movies: List<NamedMovie>, to: OutputStream) = DataOutputStream(to.buffered()).use { data ->
            data.writeInt(movies.size)
            movies.forEach { data.writeLong(it.name); data.writeShort(it.year); data.writeInt(it.mask); data.writeInt(it.votes) }
        }
    }
}
