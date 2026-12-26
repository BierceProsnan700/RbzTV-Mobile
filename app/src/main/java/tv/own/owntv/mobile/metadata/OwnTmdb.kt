package tv.own.owntv.mobile.metadata

import java.net.URLEncoder
import org.json.JSONObject
import tv.own.owntv.core.metadata.MetadataConfig
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.settings.SettingsRepository

/** What core's TMDB client does not ask for: only with the user's own key or server, which have no shared limit. */
class OwnTmdb(private val settings: SettingsRepository, private val http: HttpClient) {

    /** Whether there is a key or a server to ask with, and the user wants online information. */
    suspend fun isAvailable(): Boolean = settings.metadataConfig().let { it.enabled && it.tier != MetadataConfig.Tier.DEFAULT_WORKER }

    /** The answer to [path]; null without a key or a server. */
    suspend fun get(path: String, query: Map<String, String> = emptyMap()): JSONObject? {
        val config = settings.metadataConfig()
        val (base, key) = when (config.tier) {
            MetadataConfig.Tier.OWN_KEY -> TMDB to mapOf("api_key" to config.tmdbApiKey.trim())
            MetadataConfig.Tier.SELF_HOST -> config.customServerUrl.trimEnd('/') to emptyMap()
            MetadataConfig.Tier.DEFAULT_WORKER -> return null
        }
        val asked = (query + key).entries.joinToString("&") { (name, value) -> name + "=" + URLEncoder.encode(value, "UTF-8") }
        val url = "$base/3/$path" + if (asked.isEmpty()) "" else "?$asked"
        return JSONObject(http.get(url, maxAttempts = ATTEMPTS) { it.readBytes().decodeToString() })
    }

    private companion object {
        const val TMDB = "https://api.themoviedb.org"
        const val ATTEMPTS = 3
    }
}
