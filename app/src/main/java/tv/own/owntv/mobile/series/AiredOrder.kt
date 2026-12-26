package tv.own.owntv.mobile.series

/** One part of a TMDB episode group: a season as it aired, with its episodes in order, each by TMDB's own numbers. */
data class AiredPart(val name: String, val episodes: List<EpisodePlace>)

/** A group TMDB lists for a show, before its parts are asked for. */
data class AiredGroup(val id: String, val name: String, val episodes: Int)

/**
 * A show in another division than TMDB's own seasons, which hold a whole anime in one or cut it by arc. The database
 * keeps TMDB's own numbers, which titles, subtitles and progress are found by; this only says where an episode is shown.
 */
class AiredOrder(val places: Map<EpisodePlace, EpisodePlace>) {

    /** How many seasons it shows, specials aside. */
    val seasons: Int = places.values.map { it.season }.filter { it > 0 }.toSet().size

    private val ownLast = places.keys.filter { it.season > 0 }.groupBy { it.season }.mapValues { (_, all) -> all.maxOf { it.number } }
    private val lastOwnSeason = ownLast.keys.maxOrNull() ?: 0
    private val lastSeason = places.values.maxOfOrNull { it.season } ?: 0
    private val lastNumber = places.values.filter { it.season == lastSeason }.maxOfOrNull { it.number } ?: 0
    private val specials = places.values.filter { it.season == 0 }.maxOfOrNull { it.number } ?: 0

    /** Where the episode [own], by TMDB's numbers, is shown. One the group does not have yet goes after its last. */
    fun placeOf(own: EpisodePlace): EpisodePlace {
        places[own]?.let { return it }
        if (own.number <= 0 || EpisodeNumbers.isSetAside(own.season, own.number)) return own
        if (own.season == 0) return EpisodePlace(0, specials + own.number)
        if (own.season > lastOwnSeason) return EpisodePlace(lastSeason + own.season - lastOwnSeason, own.number)
        val last = ownLast[own.season] ?: return own
        return if (own.number > last) EpisodePlace(lastSeason, lastNumber + own.number - last) else own
    }

    companion object {
        /**
         * The division [parts] makes of a show whose own seasons are [right]; null when it leaves out too much of it.
         * What it does leave out follows the episode before it, so nothing disappears. A group nobody has kept up ends
         * early (Boruto's at 205 of 293): the rest goes on in its last season, or in the next where TMDB begins one or
         * the broadcast stopped, by the day each episode [aired].
         */
        fun of(parts: List<AiredPart>, right: Map<Int, List<Int>>, aired: Map<EpisodePlace, Long> = emptyMap()): AiredOrder? {
            val run = right.filterKeys { it > 0 }.toSortedMap().flatMap { (s, numbers) -> numbers.sorted().map { EpisodePlace(s, it) } }
            val (special, regular) = parts.filter { it.episodes.isNotEmpty() }.partition { SPECIAL.containsMatchIn(it.name) }
            if (run.isEmpty() || regular.isEmpty()) return null
            // "Temporada 2" is 2; where the names do not say, the order does.
            val named = regular.map { SEASON.find(it.name)?.groupValues?.get(1)?.toInt() }
            val numbers = if (named.all { it != null && it > 0 } && named.toSet().size == named.size) named.map { it!! } else regular.indices.map { it + 1 }
            val places = LinkedHashMap<EpisodePlace, EpisodePlace>()
            (regular.zip(numbers) + special.map { it to 0 }).forEach { (part, season) ->
                var number = places.values.count { it.season == season }
                // A recap that aired between two episodes is a special all the same, and takes no number.
                part.episodes.filter { season == 0 || it.season > 0 }.forEach { own -> if (own !in places) places[own] = EpisodePlace(season, ++number) }
            }
            val missing = run.filter { it !in places }
            val rest = run.takeLastWhile { it !in places }
            if (rest.size > run.size / 2 || missing.size - rest.size > run.size * MOST_MISSING) return null
            // Shown beside the episode before it; the numbers after it move up.
            val shown = places.entries.filter { it.value.season > 0 }.groupBy({ it.value.season }, { it.key }).mapValuesTo(HashMap()) { it.value.toMutableList() }
            missing.dropLast(rest.size).forEach { own ->
                val before = run.getOrNull(run.indexOf(own) - 1)
                val season = shown.values.firstOrNull { before in it }
                if (season != null) season.add(season.indexOf(before) + 1, own) else shown.getValue(numbers.min()).add(0, own)
            }
            var last = numbers.max()
            var before = run.getOrNull(run.size - rest.size - 1)
            rest.forEach { own ->
                val stopped = aired[own]?.let { day -> before?.let(aired::get)?.let { day - it >= BREAK_DAYS } } ?: false
                if (own.season != before?.season || stopped) last++
                shown.getOrPut(last) { ArrayList() } += own
                before = own
            }
            shown.forEach { (season, own) -> own.forEachIndexed { i, it -> places[it] = EpisodePlace(season, i + 1) } }
            return AiredOrder(places)
        }

        /**
         * Which of the groups in the order of the broadcast says the seasons: anyone can add one, and some divide by
         * opening, year or only hold the specials. "Wikipedia Seasons" is the one Naruto goes by.
         */
        fun pick(groups: List<AiredGroup>): AiredGroup? =
            groups.filterNot { NOT_SEASONS.containsMatchIn(it.name) }.ifEmpty { groups }
                .maxWithOrNull(compareBy({ "wikipedia" in it.name.lowercase() }, { SEASONS.containsMatchIn(it.name) }, { it.episodes }))

        /**
         * A show that TMDB has in one season, cut where the broadcast stopped for [BREAK_DAYS] or more; null when it never
         * did. [aired] has the day each episode aired. For a show without a group: the original run tells the seasons too.
         */
        fun ofBreaks(right: Map<Int, List<Int>>, aired: Map<EpisodePlace, Long>): AiredOrder? {
            val (own, numbers) = right.entries.singleOrNull { it.key > 0 } ?: return null
            val places = LinkedHashMap<EpisodePlace, EpisodePlace>()
            var season = 1
            var number = 0
            var last: Long? = null
            numbers.sorted().map { EpisodePlace(own, it) }.forEach { episode ->
                val day = aired[episode]
                val before = last
                if (day != null && before != null && day - before >= BREAK_DAYS) {
                    season++
                    number = 0
                }
                if (day != null) last = day
                places[episode] = EpisodePlace(season, ++number)
            }
            // Videos sold one by one, years apart, are no seasons; only the last may just have begun.
            val sizes = places.values.groupingBy { it.season }.eachCount()
            return if (season > 1 && sizes.all { (s, size) -> s == season || size >= SHORT_SEASON }) AiredOrder(places) else null
        }

        private val SPECIAL = Regex("""speciais|specials?|especia(?:l|is)|extras?|\bovas?\b""", RegexOption.IGNORE_CASE)
        private val SEASON = Regex("""(?:season|temporada|part|parte)\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE)
        private val SEASONS = Regex("season|temporada", RegexOption.IGNORE_CASE)
        private val NOT_SEASONS = Regex("opening|year|special|especia", RegexOption.IGNORE_CASE)
        private const val MOST_MISSING = 0.1

        /** Longer than a stop within a season: Boruto's was 70 days in 2020. Jujutsu Kaisen's seasons lie 2 years apart. */
        private const val BREAK_DAYS = 150
        private const val SHORT_SEASON = 6
    }
}
