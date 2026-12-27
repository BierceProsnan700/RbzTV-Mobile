package tv.own.owntv.mobile.playlist

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.Interceptor
import okhttp3.Response

/**
 * The key that opens playlists kept in a private GitHub repository, typed in Settings. GitHub answers 404 for a
 * private file, so the key goes out only then, and only to the host that serves raw files: a public list, and
 * every other server, never sees it. It stays on this phone, out of the backup.
 */
object GithubKey {
    private const val PREFS = "rbztv"
    private const val KEY = "github_key"
    private const val RAW_HOST = "raw.githubusercontent.com"
    private const val NOT_FOUND = 404
    private val state = MutableStateFlow("")
    val stored: StateFlow<String> = state

    fun start(context: Context) {
        state.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null).orEmpty()
    }

    fun save(context: Context, key: String) {
        // A header takes only visible ASCII; a pasted key often brings a line break with it.
        state.value = key.filter { it in '!'..'~' }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, state.value) }
    }

    val interceptor: Interceptor = interceptor { state.value }

    internal fun interceptor(key: () -> String) = Interceptor { chain -> answer(chain, key()) }

    private fun answer(chain: Interceptor.Chain, key: String): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.code != NOT_FOUND || key.isEmpty() || !request.url.isHttps || request.url.host != RAW_HOST) return response
        response.close()
        return chain.proceed(request.newBuilder().header("Authorization", "token $key").build())
    }
}
