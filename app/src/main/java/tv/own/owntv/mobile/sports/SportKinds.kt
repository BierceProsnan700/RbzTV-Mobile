package tv.own.owntv.mobile.sports

import java.text.Normalizer
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.SportOnChannels

/**
 * A sport as a Brazilian guide writes it: finer than core's [GuideSport], which has no skate, no surf and one
 * name for every fight. [words] are read on the folded text (lower case, no accents). The first that matches
 * wins, so what contains another's word comes before it: "futebol americano", "tênis de mesa", "vôlei de praia".
 */
enum class SportKind(val sport: GuideSport, private val words: String) {
    ESPORTS(GuideSport.OTHER, """e-?sports|league of legends|cblol|counter[ -]?strike|cs ?2|valorant|vct|free fire|fifae"""),
    AMERICAN_FOOTBALL(GuideSport.AMERICAN_FOOTBALL, """futebol americano|american football|football americain|futbol americano|college football|nfl|ncaaf|super ?bowl|bowl"""),
    FUTSAL(GuideSport.OTHER, """futsal|futebol de salao|lnf"""),
    BEACH_SOCCER(GuideSport.OTHER, """beach soccer|futebol de areia"""),
    FOOTVOLLEY(GuideSport.OTHER, """futevolei"""),
    TABLE_TENNIS(GuideSport.OTHER, """tenis de mesa|table tennis|wtt"""),
    BEACH_TENNIS(GuideSport.OTHER, """beach tennis"""),
    PADEL(GuideSport.OTHER, """padel"""),
    SKATE(GuideSport.OTHER, """skate|skateboard\w*|super crown|street league|sls|stu"""),
    SURF(GuideSport.OTHER, """surfe?|surfing|wsl"""),
    EXTREME(GuideSport.OTHER, """x[ -]?games|bmx|esportes? radica(?:l|is)|wakeboard|parkour"""),
    WRESTLING(GuideSport.COMBAT, """wwe|aew|wrestling|smackdown|wrestlemania|telecatch"""),
    MMA(GuideSport.COMBAT, """ufc|mma|bellator|pfl|lfa|jungle fight|one championship|contender series"""),
    BOXING(GuideSport.COMBAT, """boxe|boxing|boxen|pugilis(?:mo|ta|tas)|espn knock ?-?out|top rank|matchroom"""),
    COMBAT(GuideSport.COMBAT, """kick ?boxing|muay ?thai|judo|jiu ?-?jitsu|karate|taekwondo|esgrima|glory|artes marciais|lutas"""),
    BASKETBALL(GuideSport.BASKETBALL, """basquete\w*|basketball|baloncesto|basketbol|nba|wnba|nbb|lbf|euroliga|euroleague"""),
    HANDBALL(GuideSport.HANDBALL, """handebol|handball|balonmano"""),
    VOLLEYBALL(GuideSport.VOLLEYBALL, """volei|voleibol|volley|volleyball|vnl"""),
    RUGBY(GuideSport.RUGBY, """rugby|rugbi|six nations"""),
    TENNIS(GuideSport.TENNIS, """tenis|tennis|atp|wta|roland garros|wimbledon|copa davis"""),
    GOLF(GuideSport.GOLF, """golfe?|pga|lpga|ryder cup"""),
    BASEBALL(GuideSport.BASEBALL, """beisebol|baseball|beisbol|mlb"""),
    CRICKET(GuideSport.CRICKET, """cricket|criquete"""),
    ICE_HOCKEY(GuideSport.ICE_HOCKEY, """hoquei|hockey|nhl|eishockey"""),
    MOTORSPORT(
        GuideSport.MOTORSPORT,
        """formula (?:1|2|3|4|e|one|truck|indy)|formel 1|f[1-4]|moto ?gp|moto ?[23e]|nascar|indy ?car|indy|stock car|rali|rally|rallye|superbike|wrc|wec|dtm|le mans|automobilismo|motorsport|motociclismo|motocross|supercross|kart|kartismo|copa truck|porsche cup|grande premio|grand prix|gp""",
    ),
    CYCLING(GuideSport.CYCLING, """ciclismo|cycling|cyclisme|radsport|tour de france|giro d.?italia|vuelta|mountain bike|mtb"""),
    ATHLETICS(GuideSport.ATHLETICS, """atletismo|athletics|leichtathletik|marathon|sao silvestre|corrida de rua|diamond league|triathlon|triatlo|ironman"""),
    WINTER(GuideSport.WINTER, """esqui|ski|skiing|snowboard|biathlon|patinacao|figure skating|bobsled|curling|esportes? de inverno"""),
    AQUATICS(GuideSport.OTHER, """natacao|swimming|maratona aquatica|polo aquatico|saltos ornamentais"""),
    GYMNASTICS(GuideSport.OTHER, """ginastica|gymnastics"""),
    EQUESTRIAN(GuideSport.OTHER, """hipismo|equestre|turfe"""),
    DARTS(GuideSport.DARTS, """dardos|darts|pdc"""),
    SNOOKER(GuideSport.SNOOKER, """sinuca|snooker|bilhar"""),
    POKER(GuideSport.OTHER, """poker|poquer|wsop|bsop"""),
    FOOTBALL(
        GuideSport.FOOTBALL,
        """futebol|futbol|football|soccer|fussball|calcio|brasileirao|campeonato (?:brasileiro|paulista|carioca|mineiro|gaucho|baiano|ingles|espanhol|italiano|alemao|frances|portugues|argentino|turco|saudita)|copa do (?:brasil|mundo|nordeste)|copa (?:america|verde|libertadores|sul ?-?americana)|libertadores|sul-?americana|recopa|paulistao|cariocao|gauchao|copinha|champions league|liga dos campeoes|europa league|conference league|premier league|la ?liga|bundesliga|ligue 1|eredivisie|fifa|uefa|conmebol|mundial de clubes|fa cup|copa del rey|coppa italia|mls""",
    ),
    ;

    private val pattern = wholeWords(words)

    internal fun isIn(folded: String): Boolean = pattern.containsMatchIn(folded)

    companion object {
        internal fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

        /** The sport [text] names, or null. */
        fun of(text: String): SportKind? = fold(text).let { folded ->
            // A guide holds thousands of titles and most name no sport: one look settles those.
            if (ANY.containsMatchIn(folded)) entries.firstOrNull { it.isIn(folded) } else null
        }

        /** The one sport a longer text speaks of; null when it speaks of several, since any could be an aside. */
        fun onlyOneIn(text: String): SportKind? = fold(text).let { folded -> entries.filter { it.isIn(folded) }.singleOrNull() }

        private val ANY by lazy { wholeWords(entries.joinToString("|") { it.words }) }
        private val MARKS = Regex("""\p{Mn}+""")
    }
}

private fun wholeWords(words: String) = Regex("""(?<![\p{L}\p{N}])(?:$words)(?![\p{L}\p{N}])""")

/** What a programme was read as. [kind] is null when it is sport and nothing says which. */
data class SportRead(val sport: GuideSport, val kind: SportKind?)

/**
 * Whether a programme is sport, and which. The title is believed first, then the guide's category, then the
 * channel, where it shows one sport only. A category alone makes nothing sport on a channel of another kind:
 * guides file films about fighters under fights.
 */
object SportGuide {

    fun read(title: String, categories: String?, channels: List<String>): SportRead? {
        val named = SportKind.of(title)
        // Core's words too, for the guides of other countries.
        val foreign = if (named == null) SportOnChannels.sportOf(title, null) else null
        val filed = categories?.let(SportKind::of)
        val match = GuideMatches.pairOf(title) != null
        val accepted = if (channels.any(::isSportsChannel)) {
            named != null || foreign != null || filed != null || match || SportOnChannels.isFixture(title)
        } else {
            val folded = categories?.let(SportKind::fold).orEmpty()
            val event = match || LIVE.containsMatchIn(title) || GRAND_PRIX.containsMatchIn(title)
            val sport = named != null || foreign != null || (match && (filed != null || SPORT.containsMatchIn(folded)))
            event && sport && !FICTION.containsMatchIn(folded)
        }
        if (!accepted) return null
        if (named != null) return SportRead(named.sport, named)
        if (foreign != null) return SportRead(foreign, null)
        val kind = filed ?: channels.firstNotNullOfOrNull(::sportOfChannel)
        return SportRead(kind?.sport ?: GuideSport.OTHER, kind)
    }

    fun isSportsChannel(name: String): Boolean = SportOnChannels.isSportsChannel(name) || BRAZILIAN.containsMatchIn(name)

    /** A channel of one sport; ESPN, SporTV and the like show them all. */
    private fun sportOfChannel(name: String): SportKind? = SportKind.fold(name).let { n -> ONE_SPORT.firstOrNull { it.first.containsMatchIn(n) }?.second }

    private val BRAZILIAN = Regex("""premiere|combate|\bfifa\b|\bge ?tv\b|caz[eé] ?tv|\bgoat\b|nosso futebol|golf|\bufc\b""", RegexOption.IGNORE_CASE)
    private val ONE_SPORT = listOf(
        Regex("""\bpremiere\b|nosso futebol|\bfifa\b""") to SportKind.FOOTBALL,
        Regex("""\bcombate\b""") to SportKind.COMBAT,
        Regex("""\bufc\b""") to SportKind.MMA,
        Regex("""\bnba\b""") to SportKind.BASKETBALL,
        Regex("""\bnfl\b""") to SportKind.AMERICAN_FOOTBALL,
        Regex("""\bgolf""") to SportKind.GOLF,
        Regex("""\btennis\b""") to SportKind.TENNIS,
    )
    private val LIVE = Regex("""ao vivo|\blive\b""", RegexOption.IGNORE_CASE)
    private val GRAND_PRIX = Regex("""\bgp\b|grande pr[eê]mio|grand prix|f[oó]rmula|motogp|stock car""", RegexOption.IGNORE_CASE)
    private val SPORT = Regex("""\b(?:e?sportes?|sports?|deportes?|sportivo|esportivo)\b""")
    private val FICTION = Regex("""\b(?:filmes?|films?|movies?|cinema|seriado|series|novelas?|anime|animacao|desenhos?|infantil|kids|comedia|drama|documentarios?|documentary|reality)\b""")
}
