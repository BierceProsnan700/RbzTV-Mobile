package tv.own.owntv.mobile.titles

import kotlin.math.abs

/**
 * The films a playlist numbers although TMDB does not: "O Rei Leão 1" is "O Rei Leão" there, and the second one
 * "O Rei Leão II: O Reino de Simba". They are found in the collection of the name without its number.
 */
internal object Sequels {
    private val ENDS_IN_NUMBER = Regex("""^(.*\S)\s+(\d{1,2}|[IVX]{1,4})$""")
    private val COLLECTION = Regex("""[\s:\-–(\[]*\b(?:cole[cç][aã]o|collection|saga|trilogia|trilogy)\b.*$""", RegexOption.IGNORE_CASE)
    private val ROMAN = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")
    private val PART = setOf("parte", "part")
    private const val MOST = 30

    /** "Rocky II" as "Rocky" and 2; null for a name without a number at its end. */
    fun split(name: String): Pair<String, Int>? {
        val (base, number) = ENDS_IN_NUMBER.find(name.trim())?.destructured ?: return null
        return valueOf(number.lowercase())?.let { base.trimEnd('-', '–', ':', ' ') to it }
    }

    /** Whether TMDB's collection [name] is the one of [base]: "Shrek: Coleção" of "Shrek", but not "Lego Star Wars" of "Star Wars". */
    fun isCollection(name: String, base: String): Boolean = TitleCatalogue.fold(name.replace(COLLECTION, "")) == TitleCatalogue.fold(base)

    /**
     * Number [number] of the collection [parts], in the order they came out: the one that says so, else the one in that
     * place, as long as the others that have a number are in theirs: "Star Wars 4" is not the fourth to come out. The
     * first of all is number 1 even so.
     */
    fun pick(base: String, number: Int, year: Int?, parts: List<KnownTitle>): KnownTitle? {
        val own = parts.mapIndexed { i, it -> numberOf(it, base, place = i + 1) }
        val said = parts.filterIndexed { i, _ -> own[i] == number }
        val picked = when {
            said.isNotEmpty() -> said.singleOrNull()
            number == 1 && own.firstOrNull() == null -> parts.firstOrNull()
            own.withIndex().all { (i, n) -> n == null || n == i + 1 } -> parts.getOrNull(number - 1)
            else -> null
        }
        return picked?.takeIf { year == null || abs(it.year - year) <= TitleCatalogue.YEARS_APART }
    }

    /**
     * The number in the title's own name, else in its original one. What it shares with [base] is no number: "X-Men".
     * "Parte 2" counts the films in "O Poderoso Chefão", in its [place], but not in the last "Harry Potter".
     */
    private fun numberOf(title: KnownTitle, base: String, place: Int): Int? {
        val shared = TitleCatalogue.spaced(base)
        return title.names.firstNotNullOfOrNull { name ->
            val words = name.removePrefix(shared).split(' ')
            words.withIndex().firstNotNullOfOrNull { (i, word) -> valueOf(word)?.takeIf { it == place || words.getOrNull(i - 1) !in PART } }
        }
    }

    private fun valueOf(word: String): Int? = (word.toIntOrNull() ?: (ROMAN.indexOf(word) + 1)).takeIf { it in 1..MOST }
}
