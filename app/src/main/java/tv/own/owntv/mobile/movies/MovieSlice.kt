package tv.own.owntv.mobile.movies

/** A part of TMDB's film list that is downloaded and kept on its own: a year of the world's, or some years of those in Portuguese. */
internal data class MovieSlice(val name: String, val query: Map<String, String>, val isRecent: Boolean) {

    companion object {
        /** Every slice, the newest films first. */
        fun all(thisYear: Int): List<MovieSlice> {
            val world = (thisYear downTo FIRST_YEAR).map { year ->
                MovieSlice("world-$year", mapOf("vote_count.gte" to "$WORLD_VOTES", "primary_release_year" to "$year"), isRecent = year >= thisYear - 1)
            }
            val portuguese = (thisYear downTo FIRST_YEAR).groupBy { it / DECADE * DECADE }.map { (decade, years) ->
                MovieSlice(
                    name = "pt-$decade",
                    query = mapOf(
                        "vote_count.gte" to "$PORTUGUESE_VOTES",
                        "with_original_language" to "pt",
                        "primary_release_date.gte" to "${years.min()}-01-01",
                        "primary_release_date.lte" to "${years.max()}-12-31",
                    ),
                    isRecent = decade + DECADE > thisYear,
                )
            }
            return portuguese + world
        }

        private const val FIRST_YEAR = 1915
        private const val DECADE = 10

        /** Films with fewer votes are rare in a playlist, and are searched by name. The Brazilian ones get few votes everywhere. */
        private const val WORLD_VOTES = 60
        private const val PORTUGUESE_VOTES = 3
    }
}
