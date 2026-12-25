package tv.own.owntv.mobile.ui.screens.live

import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags

/**
 * Live TV's folders of the same name, from however many playlists, as one: "CANAIS: ESPN ⚽" of one list and
 * "Canais | ESPN FHD" of another. [ChannelGrouping] then shows each channel once, and the copies of all the
 * playlists stand behind it as sources.
 */
internal object CategoryJoin {

    /** The strip with each name once, in its first folder's place. A locked folder stays by itself, so its lock covers what it says. */
    fun join(categories: List<LiveCategory>): List<LiveCategory> {
        val keys = categories.map { c -> if (c.key !is LiveKey.Folder || c.locked || c.sealed) null else keyOf(c.title.orEmpty()) }
        val byKey = categories.indices.filter { keys[it] != null }.groupBy { keys[it] }
        return categories.mapIndexedNotNull { i, c ->
            val same = keys[i]?.let(byKey::getValue) ?: return@mapIndexedNotNull c
            when {
                same.first() != i -> null
                same.size == 1 -> c
                else -> c.copy(
                    also = same.drop(1).map { (categories[it].key as LiveKey.Folder).id },
                    sourceId = c.sourceId.takeIf { s -> same.all { categories[it].sourceId == s } },
                )
            }
        }
    }

    /** What two folders of one name share: words without section, quality, accents, symbols or a plural "s". */
    fun keyOf(title: String): String? {
        val parsed = ProviderTags.parse(title)
        val bare = parsed.name.replace(LEADING, "").replace(SECTION, "")
        val name = ChannelGrouping.wordsOf(bare).joinToString(" ") { if (it.length > 4) it.removeSuffix("s") else it }
            // Nothing but a quality ("4K"): that is the folder's name.
            .ifEmpty { bare.trim().lowercase() }
        if (name.isEmpty()) return null
        return parsed.country.orEmpty().uppercase().takeUnless { it == "BR" }.orEmpty() + "|" + name
    }

    private val LEADING = Regex("""^[^\p{L}\p{N}]+""")
    private val SECTION = Regex("""^(?:canais|canal|channels?|tv ao vivo|ao vivo|live tv|live|tv|iptv)\s*[|:»•/\-–—]+\s*""", RegexOption.IGNORE_CASE)
}

/** The entry of the strip that shows [key]: itself, or the folder it was joined to. */
internal fun List<LiveCategory>.showing(key: LiveKey): LiveCategory? =
    firstOrNull { it.key == key } ?: (key as? LiveKey.Folder)?.let { f -> firstOrNull { f.id in it.also } }
