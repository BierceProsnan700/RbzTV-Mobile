package tv.own.owntv.mobile.ui.screens.live

import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags

/**
 * Shows a channel once per list when a playlist carries it several times (another server, another quality).
 * The others are not lost: the player's Sources button lists them.
 *
 * The first one in the list's order stands for the group. One instance serves one paged list; asking twice
 * about the same channel gives the same answer, so a page read again keeps its rows.
 */
internal class ChannelGrouping {
    private val shown = HashMap<String, Long>()

    @Synchronized
    fun shows(channel: ChannelEntity): Boolean {
        val key = keyOf(channel.matchName) ?: return true
        return shown.getOrPut(key) { channel.id } == channel.id
    }

    companion object {
        /** Favourites, History and the user's own categories hold what the user chose: nothing is left out there. */
        fun appliesTo(key: LiveKey): Boolean = key is LiveKey.All || key is LiveKey.Folder

        /** [channels] with each one once, the copy [playing] standing for its own, so Channel +/− starts from it. */
        fun once(channels: List<ChannelEntity>, playing: ChannelEntity?): List<ChannelEntity> {
            val grouping = ChannelGrouping()
            val own = playing?.let { keyOf(it.matchName) }
            return channels.filter(grouping::shows).map { if (own != null && keyOf(it.matchName) == own) playing else it }
        }

        /**
         * What two copies of one channel share, or null for a name that says nothing. Case, accents, spacing,
         * quality ("HD", "(720p)"), a mark of the home country in brackets or after a bar, and "ALT 2" are left
         * out. Anything else counts — a state ("PE", "ES"), a number, a "+" — because it names another
         * channel. Core's own key is made for guides and drops such words.
         */
        fun keyOf(raw: String): String? = nameKeyOf(raw)?.let(ChannelAliases::of)

        /** [keyOf] by the name alone, before what the playlists say about each other. */
        internal fun nameKeyOf(raw: String): String? {
            val key = keys[raw] ?: readKey(raw).orEmpty().also {
                if (keys.size >= MAX_KEYS) keys.clear()
                keys[raw] = it
            }
            return key.ifEmpty { null }
        }

        /** The keys already read, "" for none: every count, page and search asks for the same names again. */
        private val keys = ConcurrentHashMap<String, String>()
        private const val MAX_KEYS = 40_000

        private fun readKey(raw: String): String? {
            val parsed = ProviderTags.parse(raw)
            val name = wordsOf(parsed.name).joinToString("") { w -> if (w.all { it in '0'..'9' }) w.trimStart('0').ifEmpty { "0" } else w }
            if (name.isEmpty()) return null
            return parsed.country.orEmpty().uppercase().takeUnless { it == "BR" }.orEmpty() + "|" + name
        }

        /** The words of [name] that tell channels apart: no accents, quality or alternative marks. */
        internal fun wordsOf(name: String): List<String> {
            val plain = Normalizer.normalize(Normalizer.normalize(name, Normalizer.Form.NFKC).lowercase(), Normalizer.Form.NFD)
                .replace(ACCENTS, "")
                .replace(STATUS, " ")
                .replace(HOME_COUNTRY, " ")
                .replace(ALTERNATIVE, " ")
                .replace(CODEC, " ")
                .replace("+", " plus ")
            val words = plain.split(NOT_WORD).filter { it.isNotEmpty() && it !in QUALITY && !RESOLUTION.matches(it) }.toMutableList()
            if (words.size > 1 && words.last() == "alt") words.removeAt(words.lastIndex)
            return words
        }

        /** What a search found, one row for the copies of a channel: they would read the same. The first stands for them. */
        fun withoutCopies(found: SearchResults): SearchResults {
            val grouping = ChannelGrouping()
            return found.copy(channels = found.channels.filter { grouping.shows(it.channel) })
        }

        /** [name] as it is written, without its quality and alternative marks; empty when it had nothing else. */
        internal fun withoutQuality(name: String): String {
            val bare = name.replace(SHOWN_ALTERNATIVE, " ").replace(SHOWN_CODEC, " ")
                .replace(WORD) { w -> if (w.value.lowercase().let { it in QUALITY || RESOLUTION.matches(it) }) "" else w.value }
            if (bare == name) return name
            return bare.replace(EMPTY_BRACKETS, " ").replace(SPACES, " ").trim(*LOOSE)
        }

        private val WORD = Regex("""[\p{L}\p{N}]+""")
        private val EMPTY_BRACKETS = Regex("""\(\W*\)|\[\W*\]""")
        private val SPACES = Regex("""\s+""")
        private val LOOSE = charArrayOf(' ', '|', '-', '–', ':', '/', '·', '.', ',', '_')

        private val ACCENTS = Regex("""\p{Mn}+""")
        private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
        private val STATUS = Regex("""\[(?:not 24/7|geo-?blocked)\]""")
        private val HOME_COUNTRY = Regex("""[\[(|]\s*(?:br|brazil|brasil)\s*(?:[\])]|$)""")
        private val ALTERNATIVE = Regex("""[\[(|]\s*(?:alt|link|opcao|fonte|backup|servidor|server)\s*\d*\s*(?:[\])]|$)""")

        /** "H.265", "H 264", "X-265": written apart, it would leave an "h" and a number in the name. */
        private val CODEC = Regex("""\b[hx][\s.\-_]?26[45]\b""")
        private val SHOWN_CODEC = Regex(CODEC.pattern, RegexOption.IGNORE_CASE)
        private val SHOWN_ALTERNATIVE = Regex(ALTERNATIVE.pattern, RegexOption.IGNORE_CASE)
        private val RESOLUTION = Regex("""\d{3,4}[pi]|\d{2}fps""")
        private val QUALITY = setOf("hd", "fhd", "uhd", "qhd", "sd", "4k", "8k", "hq", "fullhd", "hevc", "avc", "hdr", "hdr10")
    }
}
