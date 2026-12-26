package tv.own.owntv.mobile.movies

import androidx.annotation.StringRes
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.anime.AnimeGenre
import tv.own.owntv.mobile.series.SeriesGenre
import tv.own.owntv.mobile.titles.TitleGenre

/** TMDB's film genres, by [tmdbId], in the order they are listed. [OTHERS] is what TMDB does not know or gives no genre. */
enum class MovieGenre(@param:StringRes val label: Int, private val tmdbId: Int) : TitleGenre {
    ACTION(R.string.rbz_anime_action, 28),
    ADVENTURE(R.string.rbz_anime_adventure, 12),
    ANIMATION(R.string.rbz_genre_animation, 16),
    COMEDY(R.string.rbz_anime_comedy, 35),
    CRIME(R.string.rbz_genre_crime, 80),
    DOCUMENTARY(R.string.rbz_genre_documentary, 99),
    DRAMA(R.string.rbz_anime_drama, 18),
    FAMILY(R.string.rbz_genre_family, 10751),
    FANTASY(R.string.rbz_anime_fantasy, 14),
    HISTORY(R.string.rbz_genre_history, 36),
    HORROR(R.string.rbz_anime_horror, 27),
    MUSIC(R.string.rbz_genre_music, 10402),
    MYSTERY(R.string.rbz_anime_mystery, 9648),
    ROMANCE(R.string.rbz_anime_romance, 10749),
    SCI_FI(R.string.rbz_anime_sci_fi, 878),
    SUSPENSE(R.string.rbz_anime_suspense, 53),
    WAR(R.string.rbz_genre_war, 10752),
    WESTERN(R.string.rbz_genre_western, 37),
    OTHERS(R.string.rbz_genre_other_movies, 0),
    ;

    /** The category's key: the app's own, never a stored one. */
    val key: LiveKey get() = LiveKey.Custom(PREFIX + name)

    override fun isIn(mask: Int): Boolean = if (this == OTHERS) mask == 0 else mask and bit != 0

    private val bit: Int get() = 1 shl ordinal

    companion object {
        private const val PREFIX = "rbztv-movie:"

        /** The genre [key] stands for; null for every other category. */
        fun of(key: LiveKey): MovieGenre? =
            (key as? LiveKey.Custom)?.id?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.let { name -> entries.firstOrNull { it.name == name } }

        /** TMDB's genre numbers as one bit each. A number without a category, such as "TV movie", adds none. */
        fun maskOf(tmdbIds: List<Int>): Int = entries.filter { it != OTHERS && it.tmdbId in tmdbIds }.fold(0) { mask, genre -> mask or genre.bit }
    }
}

/** Whether this category is one the app makes itself: there is nothing in it to move, hide or lock. */
internal val LiveKey.isGenre: Boolean get() = AnimeGenre.of(this) != null || MovieGenre.of(this) != null || SeriesGenre.of(this) != null
