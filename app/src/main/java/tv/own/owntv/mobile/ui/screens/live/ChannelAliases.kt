package tv.own.owntv.mobile.ui.screens.live

import java.util.concurrent.ConcurrentHashMap
import tv.own.owntv.core.live.ProviderTags

/**
 * A channel's name read more loosely than [ChannelGrouping] does: "GLOBO REDE AMAZÔNICA MACAPÁ" and "GLOBO
 * AMAZÔNICA MACAPÁ" have the same [words]. What was left out is in [loose], because "TV Brasil" and "Canal
 * Brasil" are two channels all the same.
 */
internal class NameParts(val country: String, val words: List<String>, val loose: Set<String>) {
    /** The first word, which names the network: Globo, SBT, Band. Null for a number. */
    val brand: String? get() = words.firstOrNull()?.takeIf { w -> w.length > 1 && w.any(Char::isLetter) }?.let { "$country|$it" }

    /** Null for a name with nothing telling in it. */
    val key: String? get() = if (words.none { w -> w.length > 1 && w.any(Char::isLetter) }) null else "$country|" + words.joinToString("")

    /** One name may say more than the other, never something else in its place. */
    fun agrees(other: NameParts): Boolean = loose.containsAll(other.loose) || other.loose.containsAll(loose)

    companion object {
        fun of(raw: String): NameParts = read[raw] ?: parse(raw).also {
            if (read.size >= MAX_READ) read.clear()
            read[raw] = it
        }

        private val read = ConcurrentHashMap<String, NameParts>()
        private const val MAX_READ = 40_000

        private fun parse(raw: String): NameParts {
            val parsed = ProviderTags.parse(raw)
            val loose = HashSet<String>()
            val words = ArrayList<String>()
            ChannelGrouping.wordsOf(parsed.name.replace(ADULT_MARK, "").replace(HOME_HEALTH, "home health")).forEach { w ->
                when {
                    w in LOOSE -> loose += w
                    w in LINKING -> Unit
                    w.all { it in '0'..'9' } -> words += w.trimStart('0').ifEmpty { "0" }
                    else -> words += WRITTEN_OUT[w] ?: listOf(w)
                }
            }
            return NameParts(parsed.country.orEmpty().uppercase().takeUnless { it == "BR" }.orEmpty(), words, loose)
        }

        private val ADULT_MARK = Regex("""^\s*xxx\s*:""", RegexOption.IGNORE_CASE)
        private val HOME_HEALTH = Regex("""\bh\s*&\s*h\b""", RegexOption.IGNORE_CASE)
        private val LOOSE = setOf("tv", "canal", "channel", "rede")
        private val LINKING = setOf("de", "da", "do", "dos", "das", "udh")
        private val WRITTEN_OUT = mapOf("sp" to listOf("sao", "paulo"), "brazil" to listOf("brasil"))
    }
}

/** A channel of another playlist that is one the user had already, under another name. */
internal data class AliasedChannel(val category: Long, val key: String, val name: String, val into: String)

/** What the names of the playlists in use say about each other: which new name is a channel already there. */
internal object ChannelAliases {
    private class Named(val key: String, val name: String, val parts: NameParts, val kind: CategoryKind)

    class Found(
        /** The strict key of a new name, and the key of the channel it is. */
        val same: Map<String, String> = emptyMap(),
        /** How the channels of [same] are written, by the key they share: a search by name needs each one. */
        val spellings: Map<String, Set<String>> = emptyMap(),
        val channels: List<AliasedChannel> = emptyList(),
    )

    @Volatile private var found = Found()

    fun use(next: Found) {
        found = next
    }

    fun of(key: String): String = found.same[key] ?: key

    /** The other ways the channel [key] is written in the playlists in use. */
    fun spellings(key: String): Set<String> = found.spellings[key].orEmpty()

    /**
     * [playlists] with the main one first. A name is taken for a channel of an earlier playlist only when
     * exactly one there reads the same, of the same kind; [apart] are the names the user placed by hand.
     */
    fun find(playlists: List<Union.Rows>, kindOf: (Long) -> CategoryKind, apart: Set<String>): Found {
        val seen = HashSet<String>()
        val known = HashMap<String, MutableList<Named>>()
        val same = HashMap<String, String>()
        val spellings = HashMap<String, MutableSet<String>>()
        val channels = ArrayList<AliasedChannel>()
        playlists.forEachIndexed { p, rows ->
            val fresh = ArrayList<Named>()
            for (i in rows.names.indices) {
                val key = rows.keys[i] ?: continue
                if (key in seen) continue
                val category = rows.categories[i]
                // Judged once by playlist: the same name again reads the same.
                seen += key
                val named = Named(key, rows.names[i], NameParts.of(rows.names[i]), kindOf(category))
                val loose = named.parts.key ?: continue
                val twin = if (p == 0 || key in apart) null else {
                    known[loose]?.filter { it.kind == named.kind }?.singleOrNull()?.takeIf { it.parts.agrees(named.parts) }
                }
                if (twin == null) { fresh += named; continue }
                same[key] = twin.key
                spellings.getOrPut(twin.key) { linkedSetOf(twin.name) } += named.name
                channels += AliasedChannel(category, key, named.name, twin.name)
            }
            fresh.forEach { known.getOrPut(it.parts.key!!) { ArrayList() } += it }
        }
        return Found(same, spellings, channels)
    }
}
