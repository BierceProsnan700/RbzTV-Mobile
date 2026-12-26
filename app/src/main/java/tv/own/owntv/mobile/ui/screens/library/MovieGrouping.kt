package tv.own.owntv.mobile.ui.screens.library

import android.content.Context
import java.text.Normalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.mobile.movies.isGenre
import tv.own.owntv.mobile.titles.TitleIndex

/** Which copies of a film the lists show. A film with no mark counts as dubbed: only subtitled ones say so. */
enum class MovieLanguage {
    ALL, DUBBED, SUBTITLED;

    internal fun passes(name: String): Boolean = this == ALL || MovieName.isSubtitled(name) == (this == SUBTITLED)

    /** The choice, kept on this phone. */
    companion object {
        private const val PREFS = "rbztv"
        private const val KEY = "movie_language"
        private val state = MutableStateFlow(ALL)
        val chosen: StateFlow<MovieLanguage> = state

        fun start(context: Context) {
            val kept = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            state.value = entries.firstOrNull { it.name == kept } ?: ALL
        }

        fun choose(context: Context, language: MovieLanguage) {
            state.value = language
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, language.name).apply()
        }
    }
}

/** What a playlist's film name says besides the title: "[DUB]", "4K", "(2010)", a catalogue number. */
internal object MovieName {

    /** The name as a title: "A Viagem (2010) (2010) [LEG]" is "A Viagem". */
    fun clean(raw: String): String {
        val bare = raw.replace(MARKS, " ").replace(YEAR, " ").replace(SPACES, " ").trim().replace(TAIL, "").trimEnd('-', '–', '|').trim()
        return bare.ifEmpty { raw.trim() }
    }

    /** [raw] less its marks and year, blank when that is all it was. */
    fun withoutMarks(raw: String): String = raw.replace(MARKS, " ").replace(YEAR, " ").replace(SPACES, " ").trim()

    fun year(raw: String): Int? = YEAR.findAll(raw).lastOrNull()?.groupValues?.get(1)?.toInt()

    fun isSubtitled(raw: String): Boolean = SUBTITLED.containsMatchIn(raw)

    fun isDubbed(raw: String): Boolean = DUBBED.containsMatchIn(raw)

    /** What two copies of one film have in common: their words, without marks, accents or case. */
    fun key(raw: String): String {
        val plain = Normalizer.normalize(Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "")
        val words = plain.replace(MARKS, " ").replace(YEAR, " ").split(NOT_WORD).filter { it.isNotEmpty() }.toMutableList()
        while (words.size > 1 && words.last() in QUALITY) words.removeAt(words.lastIndex)
        return words.joinToString(" ")
    }

    private val ACCENTS = Regex("""\p{Mn}+""")
    private val SPACES = Regex("""\s+""")
    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val YEAR = Regex("""\(((?:19|20)\d{2})\)""")
    private val SUBTITLED = Regex("""[\[(](?:l|leg|legendado|subbed)[\])]""", RegexOption.IGNORE_CASE)
    private val DUBBED = Regex("""[\[(](?:dub|dublado|dual)[\])]""", RegexOption.IGNORE_CASE)
    private val MARKS = Regex(
        """[\[(](?:l|leg|legendado|subbed|dub|dublado|dual|lan[cç]amento|hybrid|cinema|hdr(?:10)?|dv|4k|uhd|fhd|hd|\d{3,4}p)[\])]|\[\d+]""",
        RegexOption.IGNORE_CASE,
    )
    private val TAIL = Regex("""(?<=\S)\s+(?:4k|uhd|fhd|2160p|1080p|720p)$""", RegexOption.IGNORE_CASE)
    private val QUALITY = setOf("4k", "uhd", "fhd", "hd", "hdr", "1080p", "720p", "2160p")
}

/**
 * Shows a film once per list, however many copies the playlists carry: dubbed, subtitled, 4K. The film's page
 * offers them all ([copiesOf]).
 *
 * Copies share their number on TMDB, whatever each playlist calls them, as far as [index] is certain of it. Without
 * one they share the title without its marks, and their years must not disagree, so a remake stays apart. As in the
 * channel list, the first in order stands for the group, and an answer once given is kept.
 */
internal class MovieGrouping(private val index: TitleIndex? = null) {
    private class Group(var year: Int?, var tmdbId: Int)

    private val groups = HashMap<String, MutableList<Group>>()
    private val byNumber = HashMap<Int, Group>()
    private val answers = HashMap<Long, Boolean>()

    fun shows(id: Long, name: String, year: Int?): Boolean = shows(id, MovieName.key(name), TitleIndex.yearOf(name, year), index?.idOf(name, year) ?: 0)

    /** The same of a name whose [key], own year and number are known. */
    @Synchronized
    fun shows(id: Long, key: String, own: Int?, tmdbId: Int): Boolean = answers.getOrPut(id) {
        val numbered = byNumber[tmdbId]
        if (key.isEmpty()) return@getOrPut numbered == null
        val list = groups.getOrPut(key) { mutableListOf() }
        if (numbered != null) {
            // This name leads to the group as well, for copies without a number.
            if (numbered !in list) list += numbered
            return@getOrPut false
        }
        val open = list.filter { it.tmdbId == 0 || tmdbId == 0 }
        val group = open.firstOrNull { it.year == own } ?: open.firstOrNull { it.year == null || own == null }
        val shown = group ?: Group(own, tmdbId).also { list += it }
        if (shown.year == null) shown.year = own
        if (tmdbId != 0) {
            shown.tmdbId = tmdbId
            byNumber[tmdbId] = shown
        }
        group == null
    }

    companion object {
        /** Everywhere but the user's own lists, which hold the very copies they picked or played. */
        fun appliesTo(key: LiveKey): Boolean = key is LiveKey.All || key is LiveKey.Folder || key.isGenre

        /** The copies of [name] among [found], itself included: those of its number on TMDB, else of its name and year. */
        fun <T> copiesOf(name: String, year: Int?, found: List<T>, nameOf: (T) -> String, listedYear: (T) -> Int?, index: TitleIndex? = null): List<T> {
            val key = MovieName.key(name)
            val own = TitleIndex.yearOf(name, year)
            val number = index?.idOf(name, year) ?: 0
            return found.filter { c ->
                val other = index?.idOf(nameOf(c), listedYear(c)) ?: 0
                if (number != 0 && other != 0) number == other
                else MovieName.key(nameOf(c)) == key && TitleIndex.yearOf(nameOf(c), listedYear(c)).let { it == null || own == null || it == own }
            }
        }
    }
}

/** A provider's category by what tells it apart on this screen: "Filmes | Ação" is "Ação", "Animes | Ação" is "Animes · Ação". */
internal fun shortCategoryName(name: String): String =
    name.replace(SECTION_PREFIX, "").replace(BAR, " · ").trim().ifEmpty { name }

/** What two categories of one name share: "Ação" and "ACAO", "Lançamento 🎬" and "Lançamentos". */
internal fun categoryNameKey(name: String): String =
    java.text.Normalizer.normalize(java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC).lowercase(), java.text.Normalizer.Form.NFD)
        .replace(NAME_ACCENTS, "").split(NAME_BREAK).filter { it.isNotEmpty() }
        .joinToString(" ") { if (it.length > 4) it.removeSuffix("s") else it }
        .ifEmpty { name.trim().lowercase() }

private val NAME_ACCENTS = Regex("""\p{Mn}+""")
private val NAME_BREAK = Regex("""[^\p{L}\p{N}]+""")
private val BAR = Regex("""\s*\|\s*""")
private val SECTION_PREFIX = Regex("""^\s*(?:filmes?|movies?|vod|s[eé]ries?|tv shows?)\s*[|:»•/\-–—]+\s*""", RegexOption.IGNORE_CASE)
