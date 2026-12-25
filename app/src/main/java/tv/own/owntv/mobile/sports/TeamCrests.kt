package tv.own.owntv.mobile.sports

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import tv.own.owntv.core.sports.TeamNames
import tv.own.owntv.core.sports.model.Sport

/** One page of an encyclopedia search: its title, what it is about, and its main picture. */
data class CrestPage(val title: String, val about: String, val file: String, val url: String)

/**
 * Which page of a search is the club, and so which picture its crest. No crest is better than another
 * club's: the page must name the whole club, be about a club, and be the only one that fits.
 */
object CrestPicker {

    fun pick(name: String, pages: List<CrestPage>, sport: Sport? = null): String? {
        val wanted = TeamNames.tokens(name).toSet()
        if (wanted.isEmpty()) return null
        // A club's page and the page of its basketball section are one club: the same words but for its form.
        val clubs = pages.filter { isClub(it) && sameSide(name, it.title) && TeamNames.tokens(it.title).containsAll(wanted) }
            .groupBy { TeamNames.tokens(it.title).toSet() - FORM - wanted }
        val least = clubs.keys.minOfOrNull { it.size } ?: return null
        // One word ("Estudiantes") names several clubs: then only a search with a single club answers, or
        // with a single one whose page is about the sport.
        val near = if (wanted.count { it !in FORM } <= 1) clubs else clubs.filterKeys { it.size == least }
        val ofSport = SECTION[sport]?.let { word -> near.filterValues { all -> all.any { word.containsMatchIn(it.title) } } }.orEmpty()
        val best = near.entries.singleOrNull() ?: ofSport.entries.singleOrNull() ?: return null
        return best.value.takeIf { best.key.size <= 1 }?.firstOrNull { isPicture(it.file) }?.url
    }

    /** The name without the words of a club's form: "Minas Tênis Clube" and "KTO Minas" → "minas tenis", "minas". */
    fun shortOf(name: String): String = TeamNames.tokens(name).filter { it.length > 1 && it !in FORM && it !in SPONSORS }.joinToString(" ")

    private fun isClub(page: CrestPage): Boolean =
        !NOT_A_CLUB.containsMatchIn(page.title) && !PERSON.containsMatchIn(page.about) &&
            (CLUB.containsMatchIn(page.title) || CLUB.containsMatchIn(page.about))

    /** A women's or youth side has its own page; it answers only for itself. */
    private fun sameSide(name: String, title: String): Boolean = OTHER_SIDE.containsMatchIn(name) == OTHER_SIDE.containsMatchIn(title)

    /** A drawing, not a photograph, a flag, a map or a kit. */
    private fun isPicture(file: String): Boolean = DRAWING.containsMatchIn(file) && !NOT_A_CREST.containsMatchIn(file)

    /** Words of a club's form, folded as [TeamNames.tokens] folds them. */
    private val FORM: Set<String> = TeamNames.tokens(
        "clube club futebol football futbol foot ball esporte esportes esportivo esportiva sport sports sporting desportivo desportiva deportivo " +
            "deportes sociedade associação asociación association atlético atlética atletico athletic regatas recreativo recreativa cultural " +
            "social basquete basquetebol basketball basket vôlei voleibol volleyball futsal handebol rugby team time equipe spor kulübü saf ec se aa ad ae cr gr do da dos das",
    ).toSet()

    /** Put before a club's name by its league: "Sesi Franca". */
    private val SPONSORS: Set<String> = TeamNames.tokens("kto sesi").toSet()

    private val SECTION = mapOf(
        Sport.BASKETBALL to Regex("""basquet|basket""", RegexOption.IGNORE_CASE),
        Sport.VOLLEYBALL to Regex("""v[oô]lei|volley""", RegexOption.IGNORE_CASE),
    )

    private val NOT_A_CLUB = Regex(
        """\d{4}|^(?:campeonato|copa|ta[cç]a|supercopa|lista|list of|temporada|est[aá]dio|stadium|gin[aá]sio|arena|sele[cç][aã]o|torneio|liga|s[eé]rie|final|hist[oó]ria|history|torcida|rivalidade|categoria)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val CLUB = Regex(
        """\b(?:clube|club|fc|ec|sc|ac|cf|futebol|football|f[uú]tbol|esporte|esportiv[oa]|desportiv[oa]|deportivo|associa[cç][aã]o|time|equipe|equipa|team|basquete(?:bol)?|basketball|v[oô]lei|voleibol|volleyball|futsal|handebol|handball|rugby|franchise|franquia)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val PERSON = Regex("""futebolista|jogador|treinador|t[eé]cnic[oa]|dirigente|footballer|player|coach|manager|atleta\b|[aá]rbitr""", RegexOption.IGNORE_CASE)
    private val OTHER_SIDE = Regex("""feminin[oa]|women|\bsub[- ]?\d|\bu-?\d\d\b|\bfem\b|\(f\)""", RegexOption.IGNORE_CASE)
    private val DRAWING = Regex("""\.(?:svg|png|gif|webp)$""", RegexOption.IGNORE_CASE)
    private val NOT_A_CREST = Regex("""(?<!\p{L})(?:kit|map|mapa|flag|bandeira|stadium|est[aá]dio|wordmark|uniforme|locator)(?!\p{L})""", RegexOption.IGNORE_CASE)
}

/**
 * The clubs of Brazil's basketball league by the short names guides use, and their Wikipedia pages. A search
 * for "Corinthians" or "Minas" finds several clubs; the page's own title finds one.
 */
object BasketballClubs {
    private val PAGES: Map<String, String> = """
        minas|minas tenis|minas storm=Basquetebol do Minas Tênis Clube
        corinthians|corinthians paulista=Basquetebol do Sport Club Corinthians Paulista
        flamengo=Basquetebol do Clube de Regatas do Flamengo
        pinheiros=Basquetebol do Esporte Clube Pinheiros
        paulistano=Basquetebol do Club Athletico Paulistano
        botafogo=Basquetebol do Botafogo de Futebol e Regatas
        vasco|vasco da gama=Basquetebol do Club de Regatas Vasco da Gama
        são paulo=Basquetebol do São Paulo Futebol Clube
        franca=Franca Basquetebol Clube
        são josé=São José Basketball
        bauru=Associação Bauru Basketball Team
        mogi|mogi das cruzes=Mogi das Cruzes Basquete
        cearense|fortaleza=Associação de Basquete Cearense
        unifacisa=Unifacisa Basquete
        brasília=Brasília Basquete
        caxias|caxias do sul=Caxias do Sul Basquete
        pato|pato branco=Associação Basquetebol Arte de Pato Branco
        osasco=Basket Osasco
        cruzeiro=Cruzeiro Basquete
        rio claro=Rio Claro Basquete
    """.trim().lines().flatMap { line ->
        val (names, page) = line.trim().split('=')
        names.split('|').map { CrestPicker.shortOf(it) to page }
    }.toMap()

    val titles: List<String> = PAGES.values.distinct()

    fun pageOf(name: String): String? = PAGES[CrestPicker.shortOf(name)]
}

/**
 * Crests for the clubs ESPN has no picture of (most of the Copa do Brasil's first rounds, state clubs,
 * Brazilian basketball and volleyball): the main picture of the club's Wikipedia page, in Portuguese,
 * else in English. Asked for when such a club is first drawn, and remembered, found or not.
 */
object TeamCrests {
    private const val PREFS = "rbztv_crests2"
    private const val AGENT = "RbzTV/1.0 (https://github.com/BierceProsnan700/RbzTV-Mobile)"
    private const val MISS_MS = 14 * 24 * 60 * 60_000L
    private const val PAUSE_MS = 10 * 60_000L

    /** What Wikimedia asks of every app: a name and a contact. Sent with its pictures too. */
    const val USER_AGENT: String = AGENT

    /** Compose state: a crest appears where its club is drawn as soon as it is found. */
    private val found = mutableStateMapOf<String, String>()
    private val asked = ConcurrentHashMap.newKeySet<String>()
    private val gate = Semaphore(2)
    private val leagueLock = Mutex()
    private var league: Map<String, String>? = null
    @Volatile private var pausedUntil = 0L

    fun url(sport: Sport?, name: String): String? = found[keyOf(sport, name)]

    fun isWikimedia(url: String): Boolean = "wikimedia.org/" in url

    /** Looks [name]'s crest up once; the answer comes through [url]. */
    suspend fun find(context: Context, client: OkHttpClient, sport: Sport?, name: String) {
        val key = keyOf(sport, name)
        if (key.endsWith("#") || UNKNOWN.containsMatchIn(name) || found.containsKey(key)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val kept = withContext(Dispatchers.IO) { prefs.getString(key, null) }
        val now = System.currentTimeMillis()
        when {
            kept == null -> Unit
            kept.startsWith("http") -> { found[key] = kept; return }
            now - (kept.toLongOrNull() ?: 0L) < MISS_MS -> return
        }
        if (now < pausedUntil || !asked.add(key)) return
        try {
            val page = if (sport == Sport.BASKETBALL) BasketballClubs.pageOf(name) else null
            val known = page?.let { title -> gate.withPermit { leagueCrests(client)[title] } }
            val url = known ?: gate.withPermit {
                CrestPicker.pick(name, search(client, "pt", "$name ${wordPt(sport)}"), sport)
                    ?: CrestPicker.pick(name, search(client, "en", "$name ${wordEn(sport)}"), sport)
            }
            prefs.edit().putString(key, url ?: now.toString()).apply()
            if (url != null) found[key] = url
        } catch (e: CancellationException) {
            asked.remove(key)
            throw e
        } catch (_: Exception) {
            // Out of reach: asked again the next time the club is drawn.
            asked.remove(key)
        }
    }

    /** The whole league's crests by page title: one request, once. */
    private suspend fun leagueCrests(client: OkHttpClient): Map<String, String> = leagueLock.withLock {
        league ?: ask(client, "pt", "&titles=" + URLEncoder.encode(BasketballClubs.titles.joinToString("|"), "UTF-8"))
            .filter { it.url.isNotEmpty() }.associate { it.title to it.url }.also { league = it }
    }

    private suspend fun search(client: OkHttpClient, language: String, text: String): List<CrestPage> =
        ask(client, language, "&generator=search&gsrlimit=6&gsrsearch=" + URLEncoder.encode(text, "UTF-8"))

    private suspend fun ask(client: OkHttpClient, language: String, what: String): List<CrestPage> = withContext(Dispatchers.IO) {
        val url = "https://$language.wikipedia.org/w/api.php?action=query&format=json&formatversion=2" + what +
            "&prop=pageimages%7Cdescription&piprop=thumbnail%7Cname&pilimit=50&pithumbsize=120&pilicense=any"
        client.newCall(Request.Builder().url(url).header("User-Agent", AGENT).build()).execute().use { response ->
            if (response.code == 429 || response.code == 403) pausedUntil = System.currentTimeMillis() + PAUSE_MS
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            pages(response.body?.string().orEmpty().ifEmpty { "{}" })
        }
    }

    private fun pages(body: String): List<CrestPage> {
        val list = JSONObject(body).optJSONObject("query")?.optJSONArray("pages") ?: return emptyList()
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }.sortedBy { it.optInt("index") }.map { p ->
            CrestPage(p.optString("title"), p.optString("description"), p.optString("pageimage"), p.optJSONObject("thumbnail")?.optString("source").orEmpty())
        }
    }

    private fun keyOf(sport: Sport?, name: String): String = "${sport?.path.orEmpty()}#${name.trim().lowercase()}"

    private fun wordPt(sport: Sport?): String = when (sport) {
        Sport.SOCCER -> "futebol clube"
        Sport.BASKETBALL -> "basquete"
        Sport.VOLLEYBALL -> "voleibol"
        Sport.FOOTBALL -> "futebol americano"
        Sport.HOCKEY -> "hóquei"
        Sport.BASEBALL -> "beisebol"
        Sport.RUGBY, Sport.RUGBY_LEAGUE -> "rugby"
        else -> "clube"
    }

    private fun wordEn(sport: Sport?): String = when (sport) {
        Sport.SOCCER -> "football club"
        Sport.FOOTBALL -> "american football team"
        null -> "sports club"
        else -> sport.path.replace('-', ' ') + " team"
    }

    /** Places in a bracket, not clubs. */
    private val UNKNOWN = Regex("""\b(?:tbd|tba|winner|loser|vencedor|perdedor|a definir)\b""", RegexOption.IGNORE_CASE)
}
