package tv.own.owntv.mobile.anime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reads the very file the app carries, so the script that writes it and the code that reads it cannot part. */
class GenreCatalogueTest {

    private val catalogue = GenreCatalogue.read(File("src/main/assets/anime_genres.bin").inputStream())

    private fun mask(name: String) = catalogue.find(GenreCatalogue.spellings(name))

    private fun has(name: String, bit: Int) = mask(name)!! and (1 shl bit) != 0

    @Test
    fun `finds an anime by any of its names`() {
        listOf("Naruto", "Naruto Shippuden", "Boruto: Naruto Next Generations", "One Piece", "Attack on Titan", "進撃の巨人", "Shingeki no Kyojin", "POKÉMON")
            .forEach { assertTrue(it, has(it, ACTION)) }
        assertEquals(mask("Attack on Titan"), mask("進撃の巨人"))
        assertTrue(has("Re:Zero kara Hajimeru Isekai Seikatsu", ISEKAI))
        assertTrue(has("Haikyuu!!", SPORTS))
    }

    @Test
    fun `without what follows the name`() {
        assertEquals(mask("Bleach"), mask("Bleach - Dublado em casa"))
        assertEquals(listOf("Re: X"), GenreCatalogue.spellings("Re: X"))
    }

    @Test
    fun `a cartoon is not an anime`() {
        assertNull(mask("Avatar: A Lenda de Aang"))
        assertNull(mask("Os Simpsons"))
    }

    private companion object {
        const val ACTION = 0
        const val SPORTS = 10
        const val ISEKAI = 13
    }
}
