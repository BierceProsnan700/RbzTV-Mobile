package tv.own.owntv.mobile.titles

/** A part of TMDB's list of films or shows that is downloaded and kept on its own: a year of the world's, or a decade of a country's. */
internal data class TitleSlice(val name: String, val query: Map<String, String>, val isRecent: Boolean) {

    companion object {
        /** Every slice of the films, the newest first. */
        fun movies(thisYear: Int): List<TitleSlice> =
            decades("pt", mapOf("vote_count.gte" to "3", "with_original_language" to "pt"), thisYear, FIRST_FILMS, "primary_release_date") +
                years(60, thisYear, FIRST_FILMS, "primary_release_year")

        /** Every slice of the shows. The languages and the soaps have categories of their own, and few votes. */
        fun series(thisYear: Int): List<TitleSlice> =
            listOf("pt" to 1, "tr" to 1, "ko" to 3).flatMap { (language, votes) ->
                decades(language, mapOf("vote_count.gte" to "$votes", "with_original_language" to language), thisYear, FIRST_SHOWS, "first_air_date")
            } +
                decades("soap", mapOf("vote_count.gte" to "1", "with_genres" to "10766"), thisYear, FIRST_SHOWS, "first_air_date") +
                years(10, thisYear, FIRST_SHOWS, "first_air_date_year")

        /** The world's, year by year. Titles with fewer votes are rare in a playlist, and are searched by name. */
        private fun years(votes: Int, thisYear: Int, first: Int, parameter: String): List<TitleSlice> = (thisYear downTo first).map { year ->
            TitleSlice("world-$year", mapOf("vote_count.gte" to "$votes", parameter to "$year"), isRecent = year >= thisYear - 1)
        }

        private fun decades(name: String, query: Map<String, String>, thisYear: Int, first: Int, date: String): List<TitleSlice> =
            (thisYear downTo first).groupBy { it / DECADE * DECADE }.map { (decade, years) ->
                TitleSlice(
                    name = "$name-$decade",
                    query = query + mapOf("$date.gte" to "${years.min()}-01-01", "$date.lte" to "${years.max()}-12-31"),
                    isRecent = decade + DECADE > thisYear,
                )
            }

        private const val FIRST_FILMS = 1915
        private const val FIRST_SHOWS = 1950
        private const val DECADE = 10
    }
}
