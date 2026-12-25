package tv.own.owntv.mobile.ui.screens.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamQualityTest {

    @Test
    fun `names lose quality marks and nothing else`() {
        fun shows(raw: String, title: String) = assertEquals(raw, title, channelTitle(raw))
        shows("ESPN FHD H.265", "ESPN")
        shows("ESPN ᴴᴰ", "ESPN")
        shows("ESPN 2 [FHD] (H265)", "ESPN 2")
        shows("ESPN 4K HDR HEVC", "ESPN")
        shows("4K | Canal Exemplo", "Canal Exemplo")
        shows("Canal Exemplo - HD", "Canal Exemplo")
        shows("TV Notícias (720p)", "TV Notícias")
        shows("Esportes 1 FHD (ALT 2)", "Esportes 1")
        shows("Mais+ HD", "Mais+")
        shows("Rede Exemplo SP HD", "Rede Exemplo SP")
        shows("Canal (Nordeste) FHD", "Canal (Nordeste)")
        shows("Canal 24.7", "Canal 24.7")
        shows("HD", "HD")
        shows("Ultra HD 4K", "Ultra")
        shows("- Canal -", "- Canal -")
    }

    @Test
    fun `badges say what the picture is`() {
        assertEquals(listOf("1080p", "H.265"), StreamQuality.of(1920, 1080, 29.97, "hevc", false)!!.badges)
        assertEquals(listOf("1080p"), StreamQuality.of(1440, 1080, null, null, false)!!.badges)
        assertEquals(listOf("1080p", "H.264"), StreamQuality.of(1920, 800, 25.0, "video/avc", false)!!.badges)
        assertEquals(listOf("720p", "60 fps", "H.264"), StreamQuality.of(1280, 720, 59.94, "h264", false)!!.badges)
        assertEquals(listOf("4K", "50 fps", "H.265", "HDR"), StreamQuality.of(3840, 2160, 50.0, "HEVC", true)!!.badges)
        assertEquals(listOf("480p"), StreamQuality.of(854, 480, -1.0, "x", false)!!.badges)
        assertNull(StreamQuality.of(null, null, 25.0, "hevc", false))
        assertNull(StreamQuality.of(-1, -1, 25.0, "hevc", false))
    }

    @Test
    fun `a measured rank sits on the scale names use`() {
        assertEquals(listOf(1, 2, 3, 4, 5), listOf(480, 720, 1080, 2160, 4320).map { StreamQuality(it * 16 / 9, it).rank })
    }

    @Test
    fun `what is stored reads back`() {
        val q = StreamQuality(1920, 1080, 50, "H.265", true)
        assertEquals(77L to q, StreamQuality.decoded(q.encoded(77)))
        assertEquals(5L to StreamQuality(0, 576), StreamQuality.decoded(StreamQuality(0, 576).encoded(5)))
        assertNull(StreamQuality.decoded("rubbish"))
        assertNull(StreamQuality.decoded("1;2;0;0;;0"))
    }

    @Test
    fun `a source that could cut the picture is not read unasked`() {
        val playing = listOf("http://one.example:80/user/pass/1.ts")
        fun at(url: String, limit: Int, direct: Boolean = true) = MeasureRules.of(MeasureCandidate(1, url, limit, direct), playing)
        assertEquals(MeasureWhen.NOW, at("http://two.example/a/b/2.ts", 0))
        assertEquals(MeasureWhen.NOW, at("http://two.example/a/b/2.ts", 1))
        assertEquals(MeasureWhen.ASKED, at("http://one.example/user/pass/2.ts", 0))
        assertEquals(MeasureWhen.WATCHED, at("http://one.example/user/pass/2.ts", 1))
        assertEquals(MeasureWhen.NOW, at("http://one.example/user/pass/2.ts", 2))
        assertEquals(MeasureWhen.WATCHED, at("http://two.example/a/b/2.ts", 0, direct = false))
        // The same account behind another address.
        assertEquals(MeasureWhen.WATCHED, at("http://two.example/live/user/pass/2.m3u8", 1))
    }

    @Test
    fun `accounts are told apart`() {
        assertTrue(MeasureRules.sharesAccount("http://a/live/u/p/1.ts", "http://b/u/p/9"))
        assertFalse(MeasureRules.sharesAccount("http://a/u/p/1.ts", "http://b/x/p/1.ts"))
        assertFalse(MeasureRules.sharesAccount("http://a/1.m3u8", "http://b/1.m3u8"))
    }

    @Test
    fun `the largest link of a master playlist is the one read`() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=9000000,BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d,mp4a.40.2"
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            #EXT-X-NOTE

            high/index.m3u8?t=1
            #EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1920x1080
            mid/index.m3u8
        """.trimIndent()
        assertEquals("high/index.m3u8?t=1", bestVariant(master))
        assertEquals("b.m3u8", bestVariant("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1000\na.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=2000\nb.m3u8"))
        assertNull(bestVariant("#EXTM3U\n#EXTINF:6,\nseg1.ts"))
    }
}
