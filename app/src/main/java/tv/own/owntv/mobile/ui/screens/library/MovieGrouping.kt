package tv.own.owntv.mobile.ui.screens.library

import java.text.Normalizer
import tv.own.owntv.core.live.LiveKey

/**
 * Shows a film once per list when a playlist carries it several times. The film page's versions button finds
 * the others. A subtitled copy keeps its own place beside the dubbed one: they are different choices.
 *
 * Copies share the title without its marks ("[DUB]", "4K", "(2010)"), and their years must not disagree, so a
 * remake stays apart. As in the channel list, the first in order stands for the group, and an answer once
 * given is kept.
 */
internal class MovieGrouping {
    private class Group(var year: Int?)

    private val groups = HashMap<String, MutableList<Group>>()
    private val answers = HashMap<Long, Boolean>()

    @Synchronized
    fun shows(id: Long, name: String, year: Int?): Boolean = answers.getOrPut(id) {
        val title = Title.of(name)
        if (title.key.isEmpty()) return@getOrPut true
        val own = title.year ?: year?.takeIf { it > 0 }
        val list = groups.getOrPut(title.key + if (title.subtitled) "|s" else "|d") { mutableListOf() }
        val group = list.firstOrNull { it.year == own } ?: list.firstOrNull { it.year == null || own == null }
        if (group == null) list += Group(own) else if (group.year == null) group.year = own
        group == null
    }

    internal class Title(val key: String, val year: Int?, val subtitled: Boolean) {
        companion object {
            fun of(raw: String): Title {
                val plain = Normalizer.normalize(Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase(), Normalizer.Form.NFD)
                    .replace(ACCENTS, "")
                val year = YEAR.findAll(plain).lastOrNull()?.groupValues?.get(1)?.toInt()
                val bare = plain.replace(YEAR, " ").replace(MARKS, " ")
                val words = bare.split(NOT_WORD).filter { it.isNotEmpty() }.toMutableList()
                while (words.size > 1 && words.last() in QUALITY) words.removeAt(words.lastIndex)
                return Title(words.joinToString(" "), year, SUBTITLED.containsMatchIn(plain))
            }
        }
    }

    companion object {
        fun appliesTo(key: LiveKey, query: String): Boolean =
            query.isBlank() && (key is LiveKey.All || key is LiveKey.Folder)

        private val ACCENTS = Regex("""\p{Mn}+""")
        private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
        private val YEAR = Regex("""\(((?:19|20)\d{2})\)""")
        private val SUBTITLED = Regex("""[\[(](?:l|leg|legendado|subbed)[\])]""")
        private val MARKS = Regex("""[\[(](?:l|leg|legendado|subbed|dub|dublado|dual|lancamento|hybrid|cinema|hdr10?|dv|4k|uhd|fhd|hd|\d{3,4}p)[\])]""")
        private val QUALITY = setOf("4k", "uhd", "fhd", "hd", "hdr", "1080p", "720p", "2160p")
    }
}
