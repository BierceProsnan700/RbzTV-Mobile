package tv.own.owntv.mobile.anime

import androidx.annotation.StringRes
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.mobile.R

/** MyAnimeList's genres that get a category, in the order of the bits written by tools/anime/build_genres.py. [OTHERS] is what is left. */
enum class AnimeGenre(@param:StringRes val label: Int) {
    ACTION(R.string.rbz_anime_action),
    ADVENTURE(R.string.rbz_anime_adventure),
    COMEDY(R.string.rbz_anime_comedy),
    DRAMA(R.string.rbz_anime_drama),
    FANTASY(R.string.rbz_anime_fantasy),
    HORROR(R.string.rbz_anime_horror),
    MYSTERY(R.string.rbz_anime_mystery),
    ROMANCE(R.string.rbz_anime_romance),
    SCI_FI(R.string.rbz_anime_sci_fi),
    SLICE_OF_LIFE(R.string.rbz_anime_slice_of_life),
    SPORTS(R.string.rbz_anime_sports),
    SUPERNATURAL(R.string.rbz_anime_supernatural),
    SUSPENSE(R.string.rbz_anime_suspense),
    ISEKAI(R.string.rbz_anime_isekai),
    MECHA(R.string.rbz_anime_mecha),
    OTHERS(R.string.rbz_anime_others),
    ;

    /** The category's key: the app's own, never a stored one. */
    val key: LiveKey get() = LiveKey.Custom(PREFIX + name)

    fun isIn(mask: Int): Boolean = if (this == OTHERS) mask == 0 else mask and (1 shl ordinal) != 0

    companion object {
        private const val PREFIX = "rbztv-anime:"

        /** The genre [key] stands for; null for every other category. */
        fun of(key: LiveKey): AnimeGenre? =
            (key as? LiveKey.Custom)?.id?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.let { name -> entries.firstOrNull { it.name == name } }
    }
}
