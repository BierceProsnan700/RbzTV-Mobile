package tv.own.owntv.mobile.playlist

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class GithubKeyTest {
    private val sent = mutableListOf<String?>()

    /** Answers as GitHub does for a private file: 404 without the key, 200 with it. */
    private fun codeOf(url: String, key: String, isPrivate: Boolean = true): Int {
        sent.clear()
        val client = OkHttpClient.Builder()
            .addInterceptor(GithubKey.interceptor { key })
            .addInterceptor { chain ->
                val authorization = chain.request().header("Authorization")
                sent += authorization
                val code = if (!isPrivate || authorization == "token abc") 200 else 404
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body("".toResponseBody()).build()
            }.build()
        return client.newCall(Request.Builder().url(url).build()).execute().use { it.code }
    }

    @Test
    fun `a private list opens with the key`() {
        assertEquals(200, codeOf("https://raw.githubusercontent.com/a/b/main/c.m3u8", "abc"))
        assertEquals(listOf(null, "token abc"), sent)
    }

    @Test
    fun `a public list never sees the key`() {
        assertEquals(200, codeOf("https://raw.githubusercontent.com/a/b/main/c.m3u8", "abc", isPrivate = false))
        assertEquals(listOf<String?>(null), sent)
    }

    @Test
    fun `no other server sees the key`() {
        for (url in listOf("https://example.com/c.m3u8", "http://raw.githubusercontent.com/a/b/main/c.m3u8", "https://raw.githubusercontent.com.example.com/c")) {
            assertEquals(404, codeOf(url, "abc"))
            assertEquals(listOf<String?>(null), sent)
        }
    }

    @Test
    fun `without a key the answer stays as it is`() {
        assertEquals(404, codeOf("https://raw.githubusercontent.com/a/b/main/c.m3u8", ""))
        assertEquals(listOf<String?>(null), sent)
    }
}
