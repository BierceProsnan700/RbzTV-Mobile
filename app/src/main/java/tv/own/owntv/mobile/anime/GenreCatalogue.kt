package tv.own.owntv.mobile.anime

import java.io.DataInputStream
import java.io.InputStream

/** The genres of every anime name MyAnimeList knows, one bit each: names as sorted hashes, with a mask beside each. */
class GenreCatalogue(private val names: LongArray, private val masks: IntArray) {

    /** The genres of the first of [spellings] that is an anime's name; null when none is. */
    fun find(spellings: List<String>): Int? = spellings.firstNotNullOfOrNull { name ->
        AnimePicker.fold(name).takeIf { it.isNotEmpty() }?.let { names.binarySearch(hash(it)) }?.takeIf { it >= 0 }?.let(masks::get)
    }

    companion object {
        fun read(from: InputStream): GenreCatalogue = DataInputStream(from.buffered()).use { data ->
            val size = data.readInt()
            GenreCatalogue(LongArray(size) { data.readLong() }, IntArray(size) { data.readInt() })
        }

        /** FNV-1a, 64 bits. */
        fun hash(text: String): Long = text.encodeToByteArray().fold(-0x340d631b7bdddcdbL) { h, b -> (h xor (b.toLong() and 0xff)) * 0x100000001b3L }

        /** How a playlist's name may be written on MyAnimeList: as it is, then without what follows a dash or a colon. */
        fun spellings(name: String): List<String> {
            val start = SUBTITLE.split(name, 2).first()
            return if (AnimePicker.fold(start).length >= MIN_START) listOf(name, start).distinct() else listOf(name)
        }

        private val SUBTITLE = Regex("""\s*:\s+|\s+[-–—|]\s+""")
        private const val MIN_START = 6
    }
}
