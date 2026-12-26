package tv.own.owntv.mobile.series

/** An episode as the playlist numbers it. */
data class NumberedEpisode(val id: Long, val season: Int, val number: Int)

/** Where an episode belongs. */
data class EpisodePlace(val season: Int, val number: Int)

/**
 * Puts the episodes of a show in TMDB's seasons. Playlists join sources that count differently: one restarts at 1
 * every season, another counts from the first episode of the show ("S26E287"), a third has it all in season 1. Joined,
 * the show gets seasons that never existed. An episode only moves where its number can mean one thing, and none is
 * hidden: one that says nothing stays where the playlist has it.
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
     * numbers in order. [aired] is another division of the show, which some playlists number by. Empty when [right] does not look like the same show.
     */
    fun moves(episodes: List<NumberedEpisode>, right: Map<Int, List<Int>>, aired: AiredOrder? = null): Map<Long, EpisodePlace> {
        // One an earlier version set aside is listed again.
        val now = episodes.associate { it.id to EpisodePlace(it.season, it.number) }
        val listed = episodes.map(::asListed).filter { it.season > 0 && it.number > 0 }
        val run = right.filterKeys { it > 0 }.toSortedMap().flatMap { (s, numbers) -> numbers.sorted().map { EpisodePlace(s, it) } }
        if (listed.isEmpty() || run.isEmpty()) return emptyMap()
        val numbers = listed.groupBy({ it.season }, { it.number }).mapValues { it.value.toSortedSet() }.toSortedMap()
        // A season only the other division has is counted by it.
        val other = aired?.places.orEmpty().entries.filter { it.key.season > 0 }.associate { (own, shown) -> shown to own }
        val all = numbers.flatMap { (s, own) -> own.map { EpisodePlace(s, it) } }
        // A playlist that fits one way of counting from end to end is read by it, before any number on its own.
        val own = all.all { it.number in right[it.season].orEmpty() }
        val restarted = !own && all.all { it.number <= right[it.season].orEmpty().size }
        val places = when {
            restarted -> all.associateWith { EpisodePlace(it.season, right.getValue(it.season).sorted()[it.number - 1]) }
            !own && all.all { it in other } -> all.associateWith { other[it] }
            else -> places(numbers, right, run).mapValues { (from, to) -> to ?: other[from].takeIf { from.season !in right } }
        }
        val placed = places.values.count { it != null }
        // The whole show sits in one season: it is this show, whatever else was joined to it.
        val whole = run.size > LONG_SEASON && numbers.values.any { it.size >= run.size * NEARLY_ALL }
        // Not the same show: only what was set aside goes back.
        val sure = whole || placed >= places.size * MOST
        return listed.mapNotNull { e ->
            val from = EpisodePlace(e.season, e.number)
            val to = places[from].takeIf { sure } ?: from
            if (to == now[e.id]) null else e.id to to
        }.toMap()
    }

    /** A copy that dev 9920360 hid because its number said nothing. It is listed again once its show opens. */
    fun isSetAside(season: Int, number: Int): Boolean = season == 0 && number > SET_ASIDE

    /** [episode] as the playlist numbers it, when it was set aside. */
    fun asListed(episode: NumberedEpisode): NumberedEpisode =
        if (!isSetAside(episode.season, episode.number)) episode
        else episode.copy(season = episode.number / SET_ASIDE, number = episode.number % SET_ASIDE)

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
