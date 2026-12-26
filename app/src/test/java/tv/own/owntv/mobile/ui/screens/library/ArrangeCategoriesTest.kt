package tv.own.owntv.mobile.ui.screens.library

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.mobile.anime.AnimeGenre
import tv.own.owntv.mobile.series.SeriesGenre

class ArrangeCategoriesTest {
    private val all = VodCategory(LiveKey.All, builtIn = VodCategory.BuiltIn.ALL)
    private val season = VodCategory(LiveKey.Folder(1), "DOM S01")
    private val anime = VodCategory(LiveKey.Folder(2), "Animes | Ação")
    private val provider = VodCategory(LiveKey.Folder(3), "MAX", locked = true)
    private val adult = VodCategory(LiveKey.Folder(4), "ADULTOS ⛔")
    private val mine = VodCategory(LiveKey.Custom("mine"), "Para ver")
    private val list = listOf(all, season, anime, provider, adult, mine)

    @Test
    fun `the playlists' folders go last, the user's own and the adult one stay`() {
        val drama = SeriesGenre.DRAMA.key
        val action = AnimeGenre.ACTION.key
        val arranged = arrangeCategories(list, listOf(drama), listOf(action))
        assertEquals(listOf(LiveKey.All, drama, action, adult.key, mine.key, season.key, anime.key, provider.key), arranged.map { it.key })
        assertEquals(listOf(season.key, anime.key, provider.key), arranged.filter { it.tucked }.map { it.key })
    }

    @Test
    fun `without genres the folders stay as they are`() {
        assertEquals(list, arrangeCategories(list, emptyList(), emptyList()))
        val action = AnimeGenre.ACTION.key
        assertEquals(listOf(LiveKey.All, season.key, anime.key, action, provider.key, adult.key, mine.key), arrangeCategories(list, emptyList(), listOf(action)).map { it.key })
    }
}
