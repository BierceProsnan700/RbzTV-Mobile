package tv.own.owntv.mobile.sports

import tv.own.owntv.core.sports.model.League
import tv.own.owntv.core.sports.model.Sport

/**
 * The Brazilian competitions core's catalogue leaves out, for Settings › Sports and the hub. Core arrives
 * compiled, so the build itself passes its two lists through here as `SportsCatalog` starts (see
 * `BrazilLeaguesTransform` in app/build.gradle.kts). Every slug was checked against ESPN on 2026-12-24;
 * ESPN has no other state championship.
 */
object BrazilLeagues {

    internal val leagues: List<League> = listOf(
        league("bra.1", "Brasileirão Série A", "Brasileirão", "Campeonato Brasileiro", "Campeonato Brasileiro Série A"),
        league("bra.2", "Brasileirão Série B", "Campeonato Brasileiro Série B"),
        league("bra.3", "Brasileirão Série C", "Campeonato Brasileiro Série C"),
        league("bra.4", "Brasileirão Série D", "Campeonato Brasileiro Série D"),
        league("bra.copa_do_brazil", "Copa do Brasil", table = false),
        league("bra.supercopa_do_brazil", "Supercopa do Brasil", "Supercopa Rei", table = false),
        league("bra.copa_do_nordeste", "Copa do Nordeste", "Nordestão"),
        league("bra.camp.paulista", "Campeonato Paulista", "Paulistão"),
        league("bra.camp.carioca", "Campeonato Carioca", "Cariocão"),
        league("bra.camp.mineiro", "Campeonato Mineiro"),
        league("bra.camp.gaucho", "Campeonato Gaúcho", "Gauchão"),
    )

    /** Every one of them, for "Follow the Brazilian competitions". */
    val keys: List<String> get() = leagues.map { it.key }

    /** Names that contain one of the above and are something else: a match there is not a match here. */
    private val others = listOf(
        "Brasileirão Feminino", "Campeonato Brasileiro Feminino", "Brasileirão Sub-20", "Campeonato Brasileiro Sub-20",
        "Copa do Brasil Feminina", "Copa do Brasil Sub-20", "Copa do Brasil Sub-17", "Supercopa do Brasil Feminina",
        "Campeonato Paulista Feminino", "Paulistão Feminino", "Campeonato Paulista Série A2", "Paulistão A2",
        "Campeonato Carioca Feminino", "Campeonato Carioca Série A2", "Campeonato Mineiro Feminino", "Campeonato Gaúcho Feminino",
    )

    /** Core's catalogue with Brazil first, each competition once. */
    @JvmStatic
    fun extendLeagues(core: List<League>): List<League> = (leagues + core).distinctBy { it.key }

    @JvmStatic
    fun extendOtherCompetitions(core: List<String>): List<String> {
        val followed = leagues.flatMapTo(HashSet()) { it.searchNames }
        return (core + others).filter { it !in followed }.distinct()
    }

    private fun league(slug: String, name: String, vararg aliases: String, table: Boolean = true) =
        League(Sport.SOCCER, slug, name, country = "BR", hasTable = table, aliases = aliases.toList())
}
