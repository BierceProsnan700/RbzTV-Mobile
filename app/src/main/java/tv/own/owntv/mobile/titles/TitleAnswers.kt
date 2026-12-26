package tv.own.owntv.mobile.titles

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/** The answers to the names that had to be searched: which result is the title, and how they are kept. */
internal object TitleAnswers {
    /** Letters that are enough to know a title by the start of its name. */
    private const val MIN_START = 8

    /**
     * The one of [hits] that is the title [folded]. Its genres are used on a fair guess, but its number only when it
     * has the very name, and the year if one is known, and no other result is as likely.
     */
    fun pick(folded: String, year: Int?, hits: List<KnownTitle>): TitleAnswer {
        val inYear = hits.filter { year != null && it.year != 0 && abs(it.year - year) <= TitleCatalogue.YEARS_APART }
        val called = { hit: KnownTitle -> hit.names.any { it.replace(" ", "") == folded } }
        val certain = (if (year != null) inYear else hits).filter(called)
        TitleCatalogue.certainOf(certain)?.let { return answerOf(it) }
        // "Minha Mãe é uma Peça" is "Minha Mãe é uma Peça: O Filme" there.
        val begunBy = { hit: KnownTitle -> folded.length >= MIN_START && hit.names.any { it.replace(" ", "").startsWith(folded) } }
        val guess = certain.firstOrNull() ?: hits.firstOrNull(called)
            ?: if (year != null) inYear.firstOrNull() else hits.firstOrNull(begunBy) ?: hits.singleOrNull()
        return guess?.let { TitleAnswer(TitleMatch(it.mask, 0), emptyList()) } ?: TitleAnswer.MISSING
    }

    fun answerOf(title: KnownTitle) = TitleAnswer(TitleMatch(title.mask, title.id), title.names, title.poster)

    /** [answers] as text: [genres, number, poster, names...] by name, nothing for a title TMDB does not have. */
    fun write(answers: Map<String, TitleAnswer>, since: Long): String {
        val names = JSONObject()
        answers.forEach { (key, a) ->
            names.put(key, JSONArray().also { if (a != TitleAnswer.MISSING) { it.put(a.match.mask).put(a.match.id).put(a.poster); a.names.forEach(it::put) } })
        }
        return JSONObject().put("t", since).put("n", names).toString()
    }

    /** What [write] wrote; without the missing ones when they are too old. */
    fun read(text: String, isOld: (since: Long) -> Boolean): Map<String, TitleAnswer> {
        val saved = runCatching { JSONObject(text) }.getOrNull() ?: return emptyMap()
        val names = saved.optJSONObject("n") ?: return emptyMap()
        val old = isOld(saved.optLong("t"))
        return names.keys().asSequence().mapNotNull { key ->
            val a = names.optJSONArray(key) ?: return@mapNotNull null
            if (a.length() == 0) return@mapNotNull if (old) null else key to TitleAnswer.MISSING
            key to TitleAnswer(TitleMatch(a.optInt(0), a.optInt(1)), (3 until a.length()).map { a.optString(it) }, a.optString(2))
        }.toMap()
    }
}
