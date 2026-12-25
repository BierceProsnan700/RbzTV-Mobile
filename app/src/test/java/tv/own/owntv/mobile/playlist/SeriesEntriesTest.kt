package tv.own.owntv.mobile.playlist

import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesEntriesTest {
    private val file = "http://host:80/x/1.mp4"

    private fun resolved(name: String, group: String? = null, url: String = file, type: String? = null, tvgType: String? = null) =
        SeriesEntries.resolve(name, url, group, type, tvgType).toList()

    private fun assertEpisode(expected: String, name: String, group: String? = null, url: String = file) =
        assertEquals(name, listOf(expected, "series"), resolved(name, group, url))

    private fun assertOwn(name: String, group: String? = null, url: String = file, tvgType: String? = null) =
        assertEquals(name, listOf(name, tvgType), resolved(name, group, url, tvgType = tvgType))

    @Test
    fun `a name core splits only gains the type`() {
        listOf("Dark S01E02", "Dark (2017) S01 E02 [LEG]", "Dark 1x02 - Segredos", "Dark Season 1 Episode 2", "Eu, a Patroa S01E01").forEach { assertEpisode(it, it) }
        assertEpisode("Dark S01E02", "Dark S01E02", url = "http://host/x/1.m3u8")
    }

    @Test
    fun `other ways of writing an episode become core's`() {
        assertEpisode("Dark S01E02 [L]", "Dark T1 EP2 [L]")
        assertEpisode("Dark S01E02", "Dark T01|EP02")
        assertEpisode("La Casa S02E07", "La Casa Temporada 2 Episódio 7")
        assertEpisode("La Casa S02E08", "La Casa - 2ª Temporada - Ep. 8")
        assertEpisode("Show 24 S02E03", "Show 24 - S02 EP03")
        assertEpisode("Eu, a Patroa S01E01 E02", "Eu, a Patroa S01E01E02")
    }

    @Test
    fun `a show missing from the name comes from the group or from what follows`() {
        assertEpisode("Lost S01E01", "S01E01", "Lost")
        assertEpisode("Lost S01E02 Pilot", "S01E02 Pilot", "Séries | Lost".removePrefix("Séries | "))
        assertEpisode("Friends S03E01", "S03E01 - Friends", "Séries | Comédia")
    }

    @Test
    fun `an episode number alone needs a series group or address`() {
        assertEpisode("Naruto S01E15", "Naruto EP 15", "Animes | Ação")
        assertEpisode("One Piece S01E1050", "One Piece E1050", "Animes")
        assertEpisode("Bleach S01E07", "Bleach 07", "Outros", "http://host/series/u/p/1.mp4")
        assertEpisode("Naruto S02E03", "Naruto Episódio 3", "Animes - Temporada 2")
        assertOwn("Star Wars: Episódio 4", "Ficção")
        assertOwn("Bleach 07", "Animes")
    }

    @Test
    fun `films and channels stay as they are`() {
        listOf("Rocky 2", "Blade Runner 2049", "12 Homens", "Apollo 13", "Ocean's 11 (2001) 1080p").forEach { assertOwn(it, "Filmes") }
        assertOwn("Rocky 2", "Filmes", tvgType = "movie")
        assertOwn("SporTV 2 HD", "Canais", "http://host/live/u/p/1.ts")
        assertOwn("Canal Dark S01E02", "24h", "http://host/live/u/p/1.ts")
        assertOwn("Canal Dark S01E02", "24h", tvgType = "live")
    }

    @Test
    fun `the playlist's own series tag stands`() {
        assertEquals(listOf("Dark S01E02", null), resolved("Dark S01E02", type = "series"))
        assertEquals(listOf("Dark S01E02", "series"), resolved("Dark T1 EP2", tvgType = "series"))
        assertEquals(listOf("Making of", "series"), resolved("Making of", tvgType = "series"))
        assertEquals(listOf("Dark S01E02", "series"), resolved("Dark S01E02", tvgType = "movie"))
    }

    @Test
    fun `resolving twice changes nothing`() {
        listOf("Dark T1 EP2 [L]", "Eu, a Patroa S01E01E02", "La Casa Temporada 2 Episódio 7").forEach {
            val once = resolved(it)
            assertEquals(once, resolved(once[0]!!, tvgType = once[1]))
        }
    }
}
