package tv.own.owntv.mobile.series

/** An episode as the playlist numbers it. */
data class NumberedEpisode(val id: Long, val season: Int, val number: Int)

/** Where an episode belongs. */
data class EpisodePlace(val season: Int, val number: Int)

/**
 * Puts the episodes of a show in TMDB's seasons. Playlists join sources that count differently: one restarts at 1
 * every season, another counts from the first episode of the show ("S26E287"), a third has it all in season 1. Joined,
 * the show gets seasons that never existed. An episode only moves where its number can mean one thing.
 */
object EpisodeNumbers {

    /** Whether the seasons look mixed up: a gap, one that does not start at 1, or one too long. Only these are asked about. */
    fun isStrange(numbers: Map<Int, Set<Int>>): Boolean {
        val seasons = numbers.keys.filter { it > 0 }.sorted()
        if (seasons.isEmpty()) return false
        if (seasons != (1..seasons.size).toList()) return true
        return seasons.any { s ->
            val own = numbers.getValue(s)
            own.min() > 1 || own.max() > LONG_SEASON || own.max() > own.size * 1.2 + 1
        }
    }

    /**
     * The new place of each of [episodes] that has to move, by id, given TMDB's seasons [right] with their episode
     * numbers in order. Empty when [right] does not look like the same show.
     */
    fun moves(episodes: List<NumberedEpisode>, right: Map<Int, List<Int>>): Map<Long, EpisodePlace> {
        val listed = episodes.filter { it.season > 0 && it.number > 0 }
        val run = right.filterKeys { it > 0 }.toSortedMap().flatMap { (s, numbers) -> numbers.sorted().map { EpisodePlace(s, it) } }
        if (listed.isEmpty() || run.isEmpty()) return emptyMap()
        val numbers = listed.groupBy({ it.season }, { it.number }).mapValues { it.value.toSortedSet() }.toSortedMap()
        val places = places(numbers, right, run)
        val placed = places.values.count { it != null }
        // The whole show sits in one season, so whatever else has no place is one of its episodes again.
        val whole = run.size > LONG_SEASON && numbers.values.any { it.size >= run.size * NEARLY_ALL }
        if (!whole && placed < places.size * MOST) return emptyMap()
        // Complete in TMDB's own seasons: a season TMDB does not have holds copies again, unless it can be a new one.
        val complete = run.size > LONG_SEASON && places.values.filterNotNull().toSet().size >= run.size * NEARLY_ALL
        val coming = comingSeasons(numbers, right.keys.max())
        return listed.mapNotNull { e ->
            val from = EpisodePlace(e.season, e.number)
            val again = whole || (complete && e.season !in right && e.season !in coming)
            val to = places[from] ?: if (again) EpisodePlace(0, e.season * SET_ASIDE + e.number) else from
            if (to == from) null else e.id to to
        }.toMap()
    }

    /** A copy whose number said nothing, of a show that is complete without it: kept, and not listed. */
    fun isSetAside(season: Int, number: Int): Boolean = season == 0 && number > SET_ASIDE

    /** The seasons after TMDB's [last] that TMDB may only not have yet: right after it, from episode 1 and without a gap. */
    private fun comingSeasons(numbers: Map<Int, Set<Int>>, last: Int): Set<Int> =
        generateSequence(last + 1) { it + 1 }.takeWhile { s -> numbers[s]?.let { own -> own.min() == 1 && own.max() == own.size } == true }.toSet()

    private fun places(numbers: Map<Int, Set<Int>>, right: Map<Int, List<Int>>, run: List<EpisodePlace>): Map<EpisodePlace, EpisodePlace?> {
        val all = numbers.values.flatten()
        val seasons = numbers.keys.toList()
        // Never the same number twice: it counts from the first episode of the show.
        val counted = seasons.size > 1 && all.size == all.toSet().size
        // And without a gap where a season ends, even a number the season does have means the count.
        val unbroken = counted && numbers.getValue(seasons.first()).min() == 1 &&
            seasons.zipWithNext().all { (a, b) -> numbers.getValue(b).min() == numbers.getValue(a).max() + 1 }
        // The whole show, cut elsewhere and restarting at 1: the same episodes in the same order.
        val queue = HashMap<EpisodePlace, EpisodePlace>()
        if (all.size == run.size && seasons == (1..seasons.size).toList() && numbers.values.all { it.toList() == (1..it.size).toList() }) {
            numbers.flatMap { (s, own) -> own.map { EpisodePlace(s, it) } }.zip(run).toMap(queue)
        }
        return numbers.flatMap { (s, own) -> own.map { EpisodePlace(s, it) } }.associateWith { from ->
            val season = right[from.season].orEmpty().sorted()
            when {
                unbroken && from.number <= run.size -> run[from.number - 1]
                from in queue -> queue[from]
                from.number in season -> from
                // "S03E01" where TMDB's season 3 starts at 54.
                season.isNotEmpty() && season.first() > 1 && from.number <= season.size -> EpisodePlace(from.season, season[from.number - 1])
                from.number <= run.size && (counted || from.number > LONG_NUMBER || from.season == 1) -> run[from.number - 1]
                else -> null
            }
        }
    }

    private const val LONG_SEASON = 30
    private const val LONG_NUMBER = 60
    private const val NEARLY_ALL = 0.9
    private const val MOST = 0.8
    private const val SET_ASIDE = 1_000
}
