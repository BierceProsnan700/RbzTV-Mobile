package tv.own.owntv.mobile.series

import androidx.annotation.StringRes
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.titles.TitleGenre

/**
 * TMDB's genres of shows, by [tmdbId], in the order they are listed, then the kinds playlists keep apart: soaps, Turkish
 * and Asian dramas. [ANIME] is no category here but the mark of a show that belongs in the anime ones.
 */
enum class SeriesGenre(@param:StringRes val label: Int, private val tmdbId: Int = 0) : TitleGenre {
    ACTION_ADVENTURE(R.string.rbz_genre_action_adventure, 10759),
    ANIMATION(R.string.rbz_genre_animation, 16),
    COMEDY(R.string.rbz_anime_comedy, 35),
    CRIME(R.string.rbz_genre_crime, 80),
    DOCUMENTARY(R.string.rbz_genre_documentary, 99),
    DRAMA(R.string.rbz_anime_drama, 18),
    FAMILY(R.string.rbz_genre_family, 10751),
    WESTERN(R.string.rbz_genre_western, 37),
    SCI_FI_FANTASY(R.string.rbz_genre_sci_fi_fantasy, 10765),
    WAR_POLITICS(R.string.rbz_genre_war_politics, 10768),
    KIDS(R.string.rbz_genre_kids, 10762),
    MYSTERY(R.string.rbz_anime_mystery, 9648),
    REALITY(R.string.rbz_genre_reality, 10764),
    SOAPS(R.string.rbz_genre_soaps, 10766),
    TURKISH(R.string.rbz_genre_turkish),
    ASIAN_DRAMAS(R.string.rbz_genre_asian_dramas),
    OTHERS(R.string.rbz_genre_other_series),
    ANIME(R.string.rbz_anime_others),
    ;

    /** The category's key: the app's own, never a stored one. */
    val key: LiveKey get() = LiveKey.Custom(PREFIX + name)

    /** Whether the name says by itself that these are shows: "Novelas", but "Séries · Drama". */
    val standsAlone: Boolean get() = this >= SOAPS

    override fun isIn(mask: Int): Boolean = when (this) {
        ANIME -> mask and bit != 0
        OTHERS -> mask == 0
        else -> mask and bit != 0 && !ANIME.isIn(mask)
    }

    private val bit: Int get() = 1 shl ordinal

    companion object {
        private const val PREFIX = "rbztv-series:"
        private val ASIAN = setOf("ko", "ja", "zh", "cn", "th")

        /** News, talk shows and the like are no dramas, whatever their language. */
        private val NO_DRAMA = setOf(16, 99, 10763, 10764, 10767)

        /** The ones with a category. */
        val shown: List<SeriesGenre> = entries - ANIME

        /** The genre [key] stands for; null for every other category. */
        fun of(key: LiveKey): SeriesGenre? =
            (key as? LiveKey.Custom)?.id?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.let { name -> shown.firstOrNull { it.name == name } }

        /** The categories of a show with these genres of TMDB's, made in [language], as one bit each. */
        fun maskOf(tmdbIds: List<Int>, language: String?): Int {
            val drama = tmdbIds.none { it in NO_DRAMA }
            return entries.filter { genre ->
                when (genre) {
                    ANIME -> language == "ja" && ANIMATION.tmdbId in tmdbIds
                    TURKISH -> language == "tr" && drama
                    ASIAN_DRAMAS -> language in ASIAN && drama
                    else -> genre.tmdbId != 0 && genre.tmdbId in tmdbIds
                }
            }.fold(0) { mask, genre -> mask or genre.bit }
        }
    }
}
