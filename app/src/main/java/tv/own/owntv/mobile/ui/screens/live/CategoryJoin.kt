package tv.own.owntv.mobile.ui.screens.live

import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags

/**
 * Live TV's folders of the same name, from however many playlists, as one: "CANAIS: ESPN ⚽" of one list and
 * "Canais | ESPN FHD" of another. [ChannelGrouping] then shows each channel once, and the copies of all the
 * playlists stand behind it as sources.
 */
internal object CategoryJoin {

    /**
     * The strip with each name once, in its first folder's place. A locked folder stays by itself, so its lock
     * covers what it says. [rules] are the user's own ([CategoryMerges]): those folders stand under the category
     * they were put in, or together under the new name given to them.
     */
    fun join(categories: List<LiveCategory>, rules: Map<String, String> = emptyMap()): List<LiveCategory> {
        val own = categories.map { c -> if (c.key !is LiveKey.Folder || c.locked || c.sealed) null else keyOf(c.title.orEmpty()) }
        val homes = own.map { key -> key?.let { homeOf(it, rules) } }
        val keys = homes.map { it?.first }
        val byKey = categories.indices.filter { keys[it] != null }.groupBy { keys[it] }
        return categories.mapIndexedNotNull { i, c ->
            val same = keys[i]?.let(byKey::getValue) ?: return@mapIndexedNotNull c
            // The category that has the name already keeps its place; the ones put in it follow.
            val lead = same.firstOrNull { own[it] == keys[it] } ?: same.first()
            val title = if (own[i] == keys[i]) c.title else homes[i]?.second ?: c.title
            when {
                lead != i -> null
                same.size == 1 -> if (title == c.title) c else c.copy(title = title)
                else -> c.copy(
                    title = title,
                    also = (same - lead).map { (categories[it].key as LiveKey.Folder).id },
                    sourceId = c.sourceId.takeIf { s -> same.all { categories[it].sourceId == s } },
                )
            }
        }
    }

    /** The key and name [key] ends under, following the rules one after another. A circle leaves it where it is. */
    private fun homeOf(key: String, rules: Map<String, String>): Pair<String, String?> {
        val passed = HashSet<String>()
        var at = key
        var title: String? = null
        while (passed.add(at)) {
            title = rules[at] ?: return at to title
            at = keyOf(title) ?: return key to null
        }
        return key to null
    }

    /** What two folders of one name share: words without section, quality, accents, symbols or a plural "s". */
    fun keyOf(title: String): String? {
        val parsed = ProviderTags.parse(title)
        val bare = parsed.name.replace(LEADING, "").replace(SECTION, "")
        val name = ChannelGrouping.wordsOf(bare).joinToString(" ") { if (it.length > 4) it.removeSuffix("s") else it }
            // Nothing but a quality ("4K", "Canais H265"): that is the folder's name.
            .takeUnless { it == "canai" || it == "canal" }.orEmpty()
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
