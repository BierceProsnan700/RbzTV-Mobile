package tv.own.owntv.mobile.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.sports.SportsCatalog

class BrazilLeaguesTest {
    @Test
    fun `Brazil comes first and nothing is lost or doubled`() {
        val all = BrazilLeagues.extendLeagues(SportsCatalog.leagues)
        assertEquals(BrazilLeagues.leagues.map { it.key }, all.take(BrazilLeagues.leagues.size).map { it.key })
        assertEquals(all.size, all.map { it.key }.distinct().size)
        assertTrue(all.map { it.key }.containsAll(SportsCatalog.leagues.map { it.key }))
    }

    @Test
    fun `a competition that can be followed is not also one that cannot`() {
        val others = BrazilLeagues.extendOtherCompetitions(SportsCatalog.otherCompetitions)
        assertFalse("Brasileirão Série B" in others)
        assertTrue("Campeonato Paulista Feminino" in others)
    }
}
