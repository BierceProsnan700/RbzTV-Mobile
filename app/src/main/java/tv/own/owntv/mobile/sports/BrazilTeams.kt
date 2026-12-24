package tv.own.owntv.mobile.sports

import tv.own.owntv.core.sports.CompetitionNames
import tv.own.owntv.core.sports.TeamNames
import tv.own.owntv.core.sports.model.Broadcast
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.Team

/**
 * How a Brazilian guide names the clubs ESPN lists. Core compares a guide's title with ESPN's own names,
 * so "Athletico x Coritiba" was not found: ESPN writes "Athletico-PR". Its three-letter codes are left out
 * for these clubs, since "sao", "cor" and "cap" are words of the language.
 *
 * Core's `TeamNames.variantsOf` passes its answer through [variants] (see `BrazilLeaguesTransform` in
 * app/build.gradle.kts). ESPN's spellings were read from its team lists on 2026-12-24.
 */
object BrazilTeams {

    /** ESPN's name, then every other way a guide may write the club. */
    private val clubs = listOf(
        "Athletico-PR|Athletico Paranaense|Athletico|Atlético-PR|Atlético Paranaense",
        "Atlético-MG|Atlético Mineiro|Atlético",
        "Atlético Goianiense|Atlético-GO",
        "América Mineiro|América-MG|América",
        "América-RN|América de Natal",
        "Botafogo-SP|Botafogo Ribeirão",
        "Botafogo PB|Botafogo da Paraíba",
        "Fluminense PI|Fluminense do Piauí",
        "Red Bull Bragantino|Bragantino",
        "Vasco da Gama|Vasco",
        "Internacional|Inter",
        "Operário PR|Operário",
        "Sport|Sport Recife",
        "AE Velo Clube|Velo Clube",
        "EC Noroeste|Noroeste",
        "Primavera SP|Primavera",
        "Betim FC|Betim",
        "North EC|North",
        "Democrata GV|Democrata",
        "Portuguesa-RJ|Portuguesa RJ|Portuguesa",
        "Sampaio Correa RJ|Sampaio RJ|Sampaio Corrêa",
        "Inter Santa Maria|Inter SM|Inter de Santa Maria",
        "Caxias do Sul|Caxias",
        "Guarany de Bagé|Guarany",
        "São José-RS|São José",
        "São Luiz-RS|São Luiz",
        "Piauí Teresina|Piauí",
        "Sociedade Imperatriz de Desportos|Imperatriz",
        "Sousa EC|Sousa",
    ) + (
        "Bahia|Botafogo|Chapecoense|Corinthians|Coritiba|Cruzeiro|Flamengo|Fluminense|Grêmio|Mirassol|Palmeiras|Remo|" +
            "Santos|São Paulo|Vitória|Athletic|Avaí|CRB|Ceará|Criciúma|Cuiabá|Fortaleza|Goiás|Juventude|Londrina|Novorizontino|" +
            "Náutico|Ponte Preta|São Bernardo|Vila Nova|Capivariano|Guarani|Portuguesa|Avenida|Monsoon|Novo Hamburgo|Ypiranga|" +
            "Itabirito|Pouso Alegre|Tombense|URT|Uberlândia|Bangu|Boavista|Madureira|Maricá|Nova Iguaçu|Volta Redonda|ABC|ASA|" +
            "Confiança|Ferroviário|Itabaiana|Jacuipense|Juazeirense|Maranhão|Retró"
        ).split('|')

    private val byName: Map<String, List<Set<String>>> by lazy {
        buildMap {
            clubs.forEach { line ->
                val names = line.split('|')
                val variants = names.map { TeamNames.tokens(it).toSet() }.filter { it.isNotEmpty() }.distinct()
                putIfAbsent(keyOf(names.first()), variants)
            }
        }
    }

    private fun keyOf(name: String): String = CompetitionNames.words(name).joinToString(" ")

    /** The names to look for: the club's own from the list above, else [core]'s. */
    @JvmStatic
    fun variants(core: List<Set<String>>, team: Team): List<Set<String>> =
        if (team.isAthlete) core else byName[keyOf(team.name)] ?: core
}

/**
 * Who shows each Brazilian competition, for the matches ESPN names no broadcaster for: their channels are
 * then offered as likely ones, below what the guide confirms. The rights of 2027, checked on 2026-12-24.
 */
object BrazilBroadcasters {
    private val globo = listOf("Globo", "TV Globo", "Globo SP", "Globo RJ", "SporTV", "Premiere", "Premiere Clubes", "GE TV")

    private val byLeague: Map<String, List<String>> = mapOf(
        "bra.1" to globo + listOf("Record", "RecordTV", "Record TV", "CazéTV", "Prime Video"),
        "bra.2" to listOf("ESPN", "SporTV", "Premiere", "Premiere Clubes", "RedeTV!", "Xsports", "SportyNet"),
        "bra.copa_do_brazil" to globo + listOf("ESPN", "Prime Video"),
        "bra.supercopa_do_brazil" to globo,
        "bra.copa_do_nordeste" to listOf("SBT Nordeste", "SportyNet"),
        "bra.camp.paulista" to listOf("Record", "RecordTV", "Record TV", "Record SP", "RecordTV SP", "TNT", "HBO Max", "CazéTV"),
        "bra.camp.carioca" to globo,
        "bra.camp.mineiro" to globo + listOf("Globo Minas", "Globo MG"),
        "bra.camp.gaucho" to globo + listOf("RBS TV", "Globo RS"),
    )

    /** [match] with the competition's broadcasters when ESPN gave none. */
    fun fill(match: Match): Match {
        if (match.broadcasts.isNotEmpty()) return match
        val names = byLeague[match.leagueSlug] ?: return match
        return match.copy(broadcasts = names.map { Broadcast(it) })
    }
}
