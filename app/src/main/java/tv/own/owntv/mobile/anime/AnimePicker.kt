package tv.own.owntv.mobile.anime

import java.text.Normalizer
import java.time.LocalDate
import kotlin.math.abs

/** One MyAnimeList entry, which is usually one season: its names in every language, when it aired, how it is rated. */
data class MalAnime(
    val id: Int,
    val titles: List<String>,
    val type: String,
    /** First and last day, as epoch days; [to] is null while it airs. */
    val from: Long?,
    val to: Long?,
    val airing: Boolean,
    val episodes: Int?,
    val score: Double?,
    val rank: Int?,
)

/** One episode as MyAnimeList numbers it. */
data class MalEpisode(val number: Int, val day: Long?, val filler: Boolean, val recap: Boolean)

/** An episode of the open show; [day] is TMDB's air date. */
data class ListedEpisode(val id: Long, val season: Int, val number: Int, val day: Long?)

enum class AnimeMark { FILLER, RECAP }

/**
 * Which MyAnimeList entry a show of the playlist is, and which of its episodes are filler. Playlists, TMDB
 * and MyAnimeList split the same show into seasons differently, so episodes are joined by the day they first
 * aired and by number only where no date is known. No mark is better than a wrong one.
 */
object AnimePicker {

    /** Japanese animation, or whatever the playlist itself files under anime. */
    fun isAnime(originalLanguage: String?, genres: List<String>, category: String?): Boolean =
        isAnimeCategory(category) ||
            (originalLanguage == "ja" && genres.any { it.contains("anim", ignoreCase = true) })

    fun isAnimeCategory(name: String?): Boolean = name?.let(ANIME_CATEGORY::containsMatchIn) == true

    /** The entry named by one of [names] that started in [year]. */
    fun base(names: List<String>, year: Int?, pool: List<MalAnime>): MalAnime? {
        val wanted = names.flatMap(::spellings).toSet()
        val series = pool.filter { it.type in TYPES }
        val named = series.filter { a -> a.titles.any { title -> spellings(title).any { it in wanted } } }
        if (year == null) return best(named)
        best(named.filter { it.from != null && yearOf(it.from) == year })?.let { return it }
        best(named.filter { it.from != null && abs(yearOf(it.from) - year) <= 1 })?.let { return it }
        // "Demon Slayer" for "Demon Slayer: Kimetsu no Yaiba": only of the same year, and only one.
        val words = names.map(::words).filter { it.size >= 2 }
        return best(
            series.filter { a ->
                a.from != null && yearOf(a.from) == year &&
                    a.titles.map(::words).any { t -> t.size >= 2 && words.any { w -> startsWith(t, w) || startsWith(w, t) } }
            },
        )
    }

    /** The entries of [base]'s franchise that aired on [days], the one with most of them first. */
    fun seasons(base: MalAnime, pool: List<MalAnime>, days: List<Long>): List<MalAnime> {
        val family = pool.filter { it.id == base.id || (it.type in SEASON_TYPES && isFamily(base, it)) }.distinctBy { it.id }
        return family.map { it to days.count { day -> it.airedOn(day) } }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<MalAnime, Int>> { it.second }.thenBy { it.first.id != base.id })
            .map { it.first }
            .take(MAX_SEASONS)
    }

    /** The marks of [listed] by episode id. [byNumber] allows an episode without a date to go by its number. */
    fun marks(listed: List<ListedEpisode>, episodes: List<MalEpisode>, byNumber: Boolean): Map<Long, AnimeMark> {
        val byDay = episodes.filter { it.day != null }.groupBy { it.day }
        val listedByDay = listed.filter { it.day != null }.groupBy { it.day!! }
        val pairs = ArrayList<Pair<ListedEpisode, MalEpisode>>()
        listedByDay.forEach { (day, mine) ->
            val same = byDay[day].orEmpty()
            if (same.size == mine.size) {
                pairs += mine.sortedBy { it.number }.zip(same.sortedBy { it.number })
            } else if (same.isEmpty() && mine.size == 1) {
                // After midnight in Japan is the day before elsewhere.
                listOf(day - 1, day + 1).filter { it !in listedByDay }.flatMap { byDay[it].orEmpty() }.singleOrNull()
                    ?.let { pairs += mine.first() to it }
            }
        }
        if (byNumber) {
            val numbers = episodes.associateBy { it.number }
            listed.filter { it.day == null }.forEach { mine -> numbers[mine.number]?.let { pairs += mine to it } }
        }
        return pairs.mapNotNull { (mine, its) ->
            when {
                its.filler -> mine.id to AnimeMark.FILLER
                its.recap -> mine.id to AnimeMark.RECAP
                else -> null
            }
        }.toMap()
    }

    /** Whether the show counts its episodes as [base] does: no number twice across seasons, and none past its last. */
    fun sameNumbers(all: List<ListedEpisode>, base: MalAnime): Boolean {
        val numbers = all.filter { it.season > 0 }.map { it.number }
        return numbers.isNotEmpty() && numbers.size == numbers.toSet().size && (base.episodes == null || numbers.max() <= base.episodes)
    }

    /** "聖闘士星矢(セイントセイヤ)" is also the name without its reading. */
    private fun spellings(title: String): List<String> = listOf(fold(title), fold(title.replace(IN_BRACKETS, " "))).filter { it.isNotEmpty() }

    fun fold(title: String): String = words(title).joinToString("")

    /** [fold] with the words still apart. */
    fun spaced(title: String): String = words(title).joinToString(" ")

    private fun words(title: String): List<String> =
        MARKS.replace(Normalizer.normalize(title, Normalizer.Form.NFKD), "").lowercase().split(NOT_A_WORD).filter { it.isNotEmpty() }

    private fun startsWith(whole: List<String>, start: List<String>) = whole.size >= start.size && whole.subList(0, start.size) == start

    private fun isFamily(base: MalAnime, other: MalAnime): Boolean {
        val stems = base.titles.map(::words).filter { it.sumOf(String::length) >= MIN_STEM }
        return other.titles.map(::words).any { t -> stems.any { startsWith(t, it) } }
    }

    /** One entry, the TV series before the web or video one; two of a kind are nobody's. */
    private fun best(found: List<MalAnime>): MalAnime? =
        TYPES.firstNotNullOfOrNull { type -> found.filter { it.type == type }.takeIf { it.isNotEmpty() } }?.singleOrNull()

    private fun MalAnime.airedOn(day: Long): Boolean {
        val first = from ?: return false
        val last = to ?: if (airing) Long.MAX_VALUE - SLACK_DAYS else first
        return day >= first - SLACK_DAYS && day <= last + SLACK_DAYS
    }

    private fun yearOf(day: Long): Int = LocalDate.ofEpochDay(day).year

    private val TYPES = listOf("TV", "ONA", "OVA")
    private val SEASON_TYPES = setOf("TV", "ONA")
    private const val MAX_SEASONS = 3
    private const val SLACK_DAYS = 1L
    private const val MIN_STEM = 3
    private val ANIME_CATEGORY = Regex("""(?<!\p{L})(?:animes?|animês?|donghuas?)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val IN_BRACKETS = Regex("""[(（][^()（）]*[)）]""")
    private val MARKS = Regex("""\p{M}+""")
    private val NOT_A_WORD = Regex("""[^\p{L}\p{N}]+""")
}
