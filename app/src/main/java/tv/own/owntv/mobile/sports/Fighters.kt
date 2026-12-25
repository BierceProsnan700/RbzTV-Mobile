package tv.own.owntv.mobile.sports

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import tv.own.owntv.core.sports.TeamNames

/** One answer to a search by name: who, in what sport, from where, and the picture, if any. */
data class FighterEntry(val name: String, val sport: String, val nationality: String, val photo: String)

/** How a fighter is drawn: a [photo], or the [flag] of the country where there is none. */
data class FighterFace(val photo: String?, val flag: String?)

/** Which answer is the fighter the guide names; no face is better than another person's. */
object FighterPicker {

    /** A surname alone fits too many people to be looked up. */
    fun isFullName(name: String): Boolean = TeamNames.tokens(name).size >= 2

    fun pick(name: String, entries: List<FighterEntry>): FighterFace? {
        val wanted = TeamNames.tokens(name).toSet()
        val one = entries.filter { it.sport.equals(FIGHTING, ignoreCase = true) && TeamNames.tokens(it.name).toSet() == wanted }.singleOrNull() ?: return null
        val face = FighterFace(one.photo.ifBlank { null }, codeOf(one.nationality)?.let(::flagOf))
        return face.takeIf { it.photo != null || it.flag != null }
    }

    /** "Mexico" → "MX". */
    fun codeOf(country: String): String? = OTHER_NAMES[country.trim().lowercase()] ?: COUNTRIES[country.trim().lowercase()]

    /** "MX" → 🇲🇽, the two letters as regional indicators. */
    private fun flagOf(code: String): String = code.map { String(Character.toChars(REGIONAL_A + (it - 'A'))) }.joinToString("")

    private const val FIGHTING = "Fighting"
    private const val REGIONAL_A = 0x1F1E6
    private val COUNTRIES: Map<String, String> by lazy {
        Locale.getISOCountries().associateBy { Locale.Builder().setRegion(it).build().getDisplayCountry(Locale.ENGLISH).lowercase() }
    }
    private val OTHER_NAMES: Map<String, String> =
        listOf("GB" to "england|scotland|wales|northern ireland|great britain", "US" to "usa", "CZ" to "czech republic", "TR" to "turkey", "KR" to "south korea")
            .flatMap { (code, names) -> names.split('|').map { it to code } }.toMap()
}

/**
 * Faces for the two sides of a fight, which ESPN's team lists do not have: TheSportsDB's search by name.
 * Asked for when a fighter is first drawn, and remembered, found or not.
 */
object Fighters {
    private const val PREFS = "rbztv_fighters"
    private const val SEARCH = "https://www.thesportsdb.com/api/v1/json/123/searchplayers.php?p="

    /** The host's own 250 px copy of a picture. */
    const val SMALL = "/small"
    private const val MISS_MS = 7 * 24 * 60 * 60_000L

    /** A face without a photo is asked for again: a fighter gets one sooner or later. */
    private const val FOUND_MS = 30L * 24 * 60 * 60_000
    private const val PAUSE_MS = 2 * 60_000L

    private val found = mutableStateMapOf<String, FighterFace>()
    private val asked = ConcurrentHashMap.newKeySet<String>()
    private val gate = Semaphore(1)
    @Volatile private var pausedUntil = 0L

    fun face(name: String): FighterFace? = found[keyOf(name)]

    /** Looks [name] up once; the answer comes through [face]. */
    suspend fun find(context: Context, client: OkHttpClient, name: String) {
        val key = keyOf(name)
        if (!FighterPicker.isFullName(name) || found.containsKey(key)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val kept = withContext(Dispatchers.IO) { prefs.getString(key, null) }?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (kept != null) {
            val face = FighterFace(kept.optString("p").ifEmpty { null }, kept.optString("f").ifEmpty { null })
            val any = face.photo != null || face.flag != null
            if (any) found[key] = face
            if (now - kept.optLong("t") < (if (face.photo != null) FOUND_MS else MISS_MS)) return
        }
        if (now < pausedUntil || !asked.add(key)) return
        try {
            val face = gate.withPermit { FighterPicker.pick(name, search(client, name)) }
            prefs.edit().putString(key, JSONObject().put("p", face?.photo.orEmpty()).put("f", face?.flag.orEmpty()).put("t", now).toString()).apply()
            if (face != null) found[key] = face
        } catch (e: CancellationException) {
            asked.remove(key)
            throw e
        } catch (_: Exception) {
            // Out of reach: asked again the next time the fighter is drawn.
            asked.remove(key)
        }
    }

    private suspend fun search(client: OkHttpClient, name: String): List<FighterEntry> = withContext(Dispatchers.IO) {
        val url = SEARCH + URLEncoder.encode(name.trim().replace(' ', '_'), "UTF-8")
        client.newCall(Request.Builder().url(url).header("User-Agent", TeamCrests.USER_AGENT).build()).execute().use { response ->
            if (response.code == 429) pausedUntil = System.currentTimeMillis() + PAUSE_MS
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val list = JSONObject(response.body?.string().orEmpty()).optJSONArray("player")
            (0 until (list?.length() ?: 0)).mapNotNull { list?.optJSONObject(it) }.map { p ->
                fun text(field: String) = if (p.isNull(field)) "" else p.optString(field)
                val photo = text("strCutout").ifEmpty { text("strThumb") }
                FighterEntry(text("strPlayer"), text("strSport"), text("strNationality"), photo)
            }
        }
    }

    private fun keyOf(name: String): String = name.trim().lowercase()
}
