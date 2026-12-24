package tv.own.owntv.mobile.ui.components

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.ConcurrentHashMap
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.epg.EpgLogoStore
import tv.own.owntv.mobile.ui.screens.live.ChannelGrouping

/**
 * Logos drawn for a dark page, for the channels seen in Brazil, from the tv-logos collection
 * (https://github.com/tv-logo/tv-logos). Only the names are here: a picture is read from the collection when
 * its channel is first shown, and kept by the image cache. Off, or for any other channel, the playlist's own
 * logo stands.
 */
object ChannelLogos {
    private const val BASE = "https://raw.githubusercontent.com/tv-logo/tv-logos/main/countries/"
    private const val PREFS = "rbztv"
    private const val KEY = "channel_logos"

    /** Compose state: the switch changes every logo on screen. */
    var enabled by mutableStateOf(true)
        private set

    fun start(context: Context) {
        enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
    }

    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }

    /** The collection's logo for a channel [name], or null when it has none. */
    fun urlFor(name: String): String? = found.getOrPut(name) { pathFor(name).orEmpty() }.takeIf { it.isNotEmpty() }?.let { "$BASE$it.png" }

    private val found = ConcurrentHashMap<String, String>()

    internal fun pathFor(name: String): String? {
        val key = ChannelGrouping.keyOf(name) ?: return null
        return byKey[key] ?: networkOf(name)?.let(byKey::get)
    }

    /** "Globo RJ", "Globo Brasília" and "SBT SP" are the network's own stations; "Premiere 4" is one more Premiere. */
    private fun networkOf(name: String): String? {
        STATION.find(name.trim())?.let { m -> return ChannelGrouping.keyOf(m.groupValues.drop(1).first { it.isNotEmpty() }) }
        PREMIERE.find(name.trim())?.let { return ChannelGrouping.keyOf(it.groupValues[1]) }
        return null
    }

    private val STATION = Regex(
        "^(?:(Globo|TV Globo|SBT|Record|Record TV|RecordTV)\\s+(?!(?:news|esportes?|sports?|play|internacional|international|rural|clube|kids|games|novelas|fm|r[aá]dio|filmes|series|séries)\\b)\\p{L}.*" +
            "|(Band|RedeTV!?)\\s+(?:AC|AL|AP|AM|BA|CE|DF|ES|GO|MA|MT|MS|MG|PA|PB|PR|PE|PI|RJ|RN|RS|RO|RR|SC|SP|SE|TO)\\b.*)",
        RegexOption.IGNORE_CASE,
    )
    private val PREMIERE = Regex("^(Premiere)\\s*\\d+\\b", RegexOption.IGNORE_CASE)

    /** A file of the collection, and the names playlists use for its channel. */
    private val files = listOf(
        "brazil/a-and-e-br" to "A&E|A and E|AE",
        "brazil/agro-mais-br" to "AgroMais|Agro+|Agro Mais",
        "brazil/arte1-br" to "Arte 1",
        "brazil/axn-br" to "Axn",
        "brazil/band-br" to "Band|TV Band|Band TV|Rede Bandeirantes|Bandeirantes",
        "brazil/band-news-br" to "BandNews|BandNews TV|Band News TV",
        "brazil/band-sports-br" to "BandSports",
        "brazil/bis-br" to "Bis|Canal Bis",
        "brazil/box-kids-tv-br" to "Box Kids TV|Box Kids",
        "brazil/canal-brasil-br" to "Canal Brasil",
        "brazil/canal-empreender-br" to "Canal Empreender",
        "brazil/canal-gov-br" to "Canal Gov|CanalGov",
        "brazil/canal-off-br" to "Canal Off|Off",
        "brazil/canal-rural-br" to "Canal Rural",
        "brazil/cancao-nova-tv-br" to "Canção Nova|TV Canção Nova",
        "brazil/cartoon-network-br" to "Cartoon Network",
        "brazil/cartoonito-br" to "Cartoonito",
        "brazil/cine-canal-br" to "Cinecanal",
        "brazil/cinemax-br" to "Cinemax",
        "brazil/cnn-brasil-br" to "CNN Brasil",
        "brazil/cnn-brasil-money-br" to "CNN Money|CNN Brasil Money",
        "brazil/difusora-br" to "Difusora",
        "brazil/discovery-kids-br" to "Discovery Kids",
        "brazil/discovery-turbo-br" to "Discovery Turbo",
        "brazil/dreamworks-channel-br" to "DreamWorks|DreamWorks Channel",
        "brazil/dumdum-br" to "Dum Dum|DumDum",
        "brazil/espn-4-br" to "Espn 4",
        "brazil/espn-5-br" to "Espn 5",
        "brazil/espn-extra-br" to "Espn Extra",
        "brazil/fish-tv-br" to "Fish TV",
        "brazil/fox-sports-2-br" to "Fox Sports 2",
        "brazil/futura-br" to "Futura|Canal Futura",
        "brazil/ge-tv-br" to "GE TV|getv",
        "brazil/globo-br" to "Globo|TV Globo|Rede Globo",
        "brazil/globo-news-br" to "GloboNews",
        "brazil/globoplay-novelas-br" to "Globoplay Novelas|Viva|Canal Viva",
        "brazil/gloob-br" to "Gloob",
        "brazil/gloobinho-br" to "Gloobinho",
        "brazil/gnt-br" to "Gnt",
        "brazil/hbo-2-br" to "Hbo 2",
        "brazil/hbo-br" to "Hbo",
        "brazil/hbo-family-br" to "Hbo Family",
        "brazil/hbo-mundi-br" to "Hbo Mundi",
        "brazil/hbo-plus-br" to "HBO Plus|HBO+",
        "brazil/hbo-pop-br" to "Hbo Pop",
        "brazil/hbo-signature-br" to "Hbo Signature",
        "brazil/hbo-xtreme-br" to "Hbo Xtreme",
        "brazil/ideal-tv-br" to "Ideal TV",
        "brazil/jovem-pan-news-br" to "Jovem Pan News|TV Jovem Pan News|JP News",
        "brazil/jovem-pan-tv-br" to "Jovem Pan|Jovem Pan TV",
        "brazil/megapix-br" to "Megapix",
        "brazil/modo-viagem-br" to "Modo Viagem|Mais na Tela",
        "brazil/multishow-br" to "Multishow",
        "brazil/novo-tempo-br" to "Novo Tempo|TV Novo Tempo",
        "brazil/paramount-network-br" to "Paramount Network|Paramount|Paramount Channel",
        "brazil/play-tv-br" to "Play Tv",
        "brazil/premiere-br" to "Premiere|Premiere Clubes|Premiere FC",
        "brazil/prime-box-brazil-br" to "Prime Box Brazil",
        "brazil/rbi-br" to "Rbi",
        "brazil/rbtv-br" to "RBTV|Rede Brasil|Rede Brasil de Televisão",
        "brazil/record-br" to "Record|Record TV|TV Record",
        "brazil/record-news-br" to "Record News",
        "brazil/rede-21-br" to "Rede 21|Canal 21",
        "brazil/rede-cnt-br" to "CNT|Rede CNT",
        "brazil/rede-gospel-br" to "Rede Gospel",
        "brazil/rede-inter-tv-br" to "Inter TV",
        "brazil/rede-record-br" to "Rede Record",
        "brazil/rede-tv-br" to "RedeTV|RedeTV!",
        "brazil/rede-vida-br" to "Rede Vida",
        "brazil/ric-record-br" to "RIC Record|RIC TV|RIC",
        "brazil/rit-br" to "RIT|RIT TV",
        "brazil/sabor-and-arte-br" to "Sabor e Arte|Sabor & Arte",
        "brazil/sbt-br" to "SBT|SBT Nacional|TV SBT",
        "brazil/sbt-news-br" to "Sbt News",
        "brazil/shoptime-br" to "Shoptime",
        "brazil/sony-channel-br" to "Sony Channel|Sony|Canal Sony",
        "brazil/sony-movies-br" to "Sony Movies",
        "brazil/space-br" to "Space",
        "brazil/sportv-br" to "Sportv",
        "brazil/sportv2-br" to "Sportv2",
        "brazil/sportv3-br" to "Sportv3",
        "brazil/star-channel-br" to "Star Channel",
        "brazil/studio-universal-br" to "Studio Universal",
        "brazil/tcm-br" to "Tcm",
        "brazil/tele-cine-action-br" to "Telecine Action",
        "brazil/tele-cine-cult-br" to "Telecine Cult",
        "brazil/tele-cine-fun-br" to "Telecine Fun",
        "brazil/tele-cine-pipoca-br" to "Telecine Pipoca",
        "brazil/tele-cine-premium-br" to "Telecine Premium",
        "brazil/tele-cine-touch-br" to "Telecine Touch",
        "brazil/terraviva-br" to "Terra Viva|TerraViva",
        "brazil/times-brasil-cnbc-br" to "Times Brasil|Times Brasil CNBC",
        "brazil/tnt-br" to "Tnt",
        "brazil/tnt-series-br" to "TNT Séries",
        "brazil/tooncast-br" to "Tooncast|Tooncast Brasil",
        "brazil/trace-brasil-br" to "Trace Brazuca|Trace Brasil",
        "brazil/tv-aparecida-br" to "Tv Aparecida",
        "brazil/tv-bahia-br" to "Tv Bahia",
        "brazil/tv-brasil-br" to "Tv Brasil",
        "brazil/tv-camara-br" to "TV Câmara",
        "brazil/tv-cultura-br" to "TV Cultura|Cultura",
        "brazil/tv-escola-br" to "TV Escola",
        "brazil/tv-gazeta-br" to "TV Gazeta|Gazeta",
        "brazil/tv-meio-br" to "Tv Meio",
        "brazil/tv-pai-eterno-br" to "Tv Pai Eterno",
        "brazil/tv-ra-tim-bum-br" to "TV Rá Tim Bum",
        "brazil/tv-senado-br" to "Tv Senado",
        "brazil/universal-tv-br" to "Universal TV|Universal Channel|Universal",
        "brazil/usa-br" to "USA|USA Network",
        "brazil/warner-channel-br" to "Warner Channel|Warner|Warner TV",
        "brazil/woohoo-br" to "Woohoo",
        "brazil/x-sports-br" to "XSports|X Sports",
        "brazil/zoomoo-br" to "Zoomoo",
        "world-latin-america/espn-lam" to "ESPN|ESPN 1|ESPN Brasil",
        "world-latin-america/espn-2-lam" to "ESPN 2",
        "world-latin-america/espn-3-lam" to "ESPN 3",
        "world-latin-america/espn-6-lam" to "ESPN 6",
        "world-latin-america/animal-planet-lam" to "Animal Planet",
        "world-latin-america/discovery-home-and-health-lam" to "Discovery Home & Health|Discovery H&H|Discovery Home and Health",
        "world-latin-america/disney-channel-lam" to "Disney Channel",
        "world-latin-america/disney-jr-lam" to "Disney Jr|Disney Junior",
        "world-latin-america/history-channel-lam" to "History|History Channel|The History Channel",
        "world-latin-america/history-channel-2-lam" to "H2|History 2|History Channel 2",
        "world-latin-america/national-geographic-lam" to "National Geographic|Nat Geo",
        "world-latin-america/national-geographic-wild-lam" to "Nat Geo Wild|National Geographic Wild",
        "world-latin-america/nat-geo-kids-lam" to "Nat Geo Kids",
        "world-latin-america/nickelodeon-lam" to "Nickelodeon|Nick",
        "world-latin-america/film-and-arts-lam" to "Film & Arts|Film and Arts",
        "world-latin-america/fx-lam" to "Fx",
        "argentina/golf-channel-ar" to "Golf Channel|The Golf Channel",
        "argentina/discovery-channel-ar" to "Discovery|Discovery Channel",
        "argentina/discovery-science-ar" to "Discovery Science",
        "argentina/discovery-world-hd-ar" to "Discovery World",
        "argentina/discovery-theater-hd-ar" to "Discovery Theater|Discovery HD Theater",
        "argentina/tlc-ar" to "TLC|Discovery TLC",
        "argentina/nick-jr-ar" to "Nick Jr|Nick Junior",
        "argentina/mtv-ar" to "Mtv",
        "argentina/comedy-central-ar" to "Comedy Central",
        "argentina/amc-ar" to "Amc",
        "argentina/lifetime-ar" to "Lifetime",
        "argentina/food-network-ar" to "Food Network",
        "argentina/hgtv-ar" to "Hgtv",
        "argentina/baby-tv-ar" to "BabyTV",
        "united-states/e-entertainment-us" to "E!|E! Entertainment|E Entertainment",
        "united-states/adult-swim-us" to "Adult Swim",
        "international/dazn-int" to "DAZN",
        "international/investigation-discovery-int" to "ID|Investigation Discovery|Investigação Discovery",
    )

    private val byKey: Map<String, String> by lazy {
        buildMap {
            files.forEach { (path, names) ->
                names.split('|').forEach { name -> ChannelGrouping.keyOf(name)?.let { putIfAbsent(it, path) } }
            }
        }
    }
}

/**
 * The logo to show for this channel: the guide's when "Use this guide's channel logos" is on, else the
 * collection's ([ChannelLogos]), else the playlist's. A drawn logo passes the playlist's as the one to fall
 * back on, for a collection out of reach.
 */
val ChannelEntity.shownLogoUrl: String?
    get() = EpgLogoStore.iconFor(this) ?: (if (ChannelLogos.enabled) ChannelLogos.urlFor(matchName) else null) ?: logoUrl
