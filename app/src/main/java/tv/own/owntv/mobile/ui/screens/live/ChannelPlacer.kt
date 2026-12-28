package tv.own.owntv.mobile.ui.screens.live

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.live.LiveKey

/** Channels never cross from one kind of category to another by themselves. */
internal enum class CategoryKind {
    TV, RADIO, ADULT;

    companion object {
        private val RADIO_WORD = Regex("""r[aá]dio""", RegexOption.IGNORE_CASE)

        fun of(title: String?): CategoryKind = when {
            title == null -> TV
            AdultCategoryClassifier.isAdult(title) -> ADULT
            RADIO_WORD.containsMatchIn(title) -> RADIO
            else -> TV
        }
    }
}

/**
 * Where the user put single channels of the other playlists, kept on this phone: the channel's strict name
 * key, and a category of the main playlist by name or [OWN]. By name, so an updated playlist keeps them.
 */
object ChannelPlaces {
    /** The channel stays in the category its playlist gave it. */
    const val OWN = ""
    private const val PREFS = "rbztv_channel_places"
    private val state = MutableStateFlow<Map<String, String>>(emptyMap())
    val rules: StateFlow<Map<String, String>> = state

    fun start(context: Context) {
        state.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
            .mapNotNull { (key, title) -> (title as? String)?.let { key to it } }.toMap()
    }

    /** [title] null leaves the channel to the app again. */
    fun put(context: Context, key: String, title: String?) {
        state.value = if (title == null) state.value - key else state.value + (key to title)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply { if (title == null) remove(key) else putString(key, title) }.apply()
    }
}

/** A new channel of another playlist: [category] is the one its playlist gave it. */
internal class FreshChannel(val id: Long, val category: Long, val key: String?, val name: String)

/** For the review: where one channel went. [into] is the channel it became a source of, else [home] its category, else neither. */
internal data class PlacedChannel(val key: String, val name: String, val home: String?, val into: String?, val byHand: Boolean)

/** The new channels listed in a category of the main playlist instead of their own. */
internal class Placement(
    /** The category each one is listed in, by its id. */
    val moved: Map<Long, Long> = emptyMap(),
    /** The same by [ChannelGrouping] key, for a copy in yet another playlist. */
    private val homes: Map<String, Long> = emptyMap(),
    /** For a category that received channels, the ones they came from. */
    val origins: Map<Long, Set<Long>> = emptyMap(),
    /** Categories all of whose channels went elsewhere. */
    val vacated: Set<Long> = emptySet(),
    /** What happened to each channel, by the category it came in. */
    val channels: Map<Long, List<PlacedChannel>> = emptyMap(),
    private val union: Union = Union(),
) {
    fun homeOf(channel: tv.own.owntv.core.database.entity.ChannelEntity): Long? =
        moved[channel.id] ?: union.keyOf(channel)?.let(homes::get) ?: union.folderOf(channel)

    /** The category [id], one of [category], is listed in. */
    fun listedIn(id: Long, category: Long?): Long? = moved[id] ?: category

    /** The folders to read for the rows of [folders]: themselves, and where their guests come from. */
    fun toRead(folders: List<Long>): List<Long> = (folders + folders.flatMap { origins[it].orEmpty() }).distinct()

    fun lists(folders: Collection<Long>, id: Long, category: Long?): Boolean = listedIn(id, category) in folders

    /** [Union.counts] with the moved channels where they are listed. */
    val counts: ChannelCounts? by lazy {
        if (moved.isEmpty()) union.counts else union.counts?.copy()?.also { c ->
            union.fresh.forEach { f -> moved[f.id]?.let { home -> f.key?.let { c.move(it, f.category, home) } } }
        }
    }
}

/**
 * Finds a category of the main playlist for each new channel of the others, in this order: the one the user
 * chose, the one its network is in (SBT, Band), the one the known channels of its own category are in. A
 * channel none of them settles stays where its playlist put it.
 */
internal object ChannelPlacer {
    private class Network(val home: Long, val prefix: List<String>)

    /** [strip] as the user sees it, nothing joined: hidden and locked categories neither give nor receive. */
    fun place(
        strip: List<LiveCategory>,
        main: Long?,
        union: Union,
        categoryRules: Map<String, String>,
        channelRules: Map<String, String>,
    ): Placement {
        if (union.fresh.isEmpty() && union.aliased.isEmpty()) return Placement(union = union)
        val open = strip.filter { it.key is LiveKey.Folder && !it.locked && !it.sealed }.associateBy { (it.key as LiveKey.Folder).id }
        val own = open.filterValues { it.sourceId == main }
        val kinds = open.mapValues { CategoryKind.of(it.value.title) }
        val keys = open.mapValues { CategoryJoin.keyOf(it.value.title.orEmpty()) }
        val byKey = own.keys.reversed().associateBy { keys[it] }
        // "Canais 4K" and the like say nothing about a channel.
        val telling = own.filterValues { CategoryOrganizer.wordsOf(it.title.orEmpty()).isNotEmpty() }.keys
        val networks = networks(union, own.filterKeys { it in telling && kinds[it] == CategoryKind.TV })

        val moved = HashMap<Long, Long>()
        val homes = HashMap<String, Long>()
        val origins = HashMap<Long, MutableSet<Long>>()
        val vacated = HashSet<Long>()
        val said = HashMap<Long, MutableList<PlacedChannel>>()
        union.fresh.groupBy { it.category }.forEach { (category, channels) ->
            if (category !in open || category in own) return@forEach
            val key = keys[category]
            val whole = key in categoryRules
            val company = if (whole || (key != null && key in byKey)) null else companyOf(union, category, networks, telling, kinds)
            val told = HashSet<String>()
            channels.forEach { ch ->
                val name = ch.key ?: return@forEach
                val rule = channelRules[name]
                val chosen = rule?.takeIf { it != ChannelPlaces.OWN }?.let { byKey[CategoryJoin.keyOf(it)] }
                val home = when {
                    chosen != null -> chosen
                    rule == ChannelPlaces.OWN || whole -> null
                    else -> (if (kinds[category] == CategoryKind.TV) networkOf(ch.name, networks) else null) ?: company
                }
                if (home != null) {
                    moved[ch.id] = home
                    homes[name] = home
                    origins.getOrPut(home) { LinkedHashSet() } += category
                }
                if (told.add(name)) {
                    said.getOrPut(category) { ArrayList() } +=
                        PlacedChannel(name, channelTitle(ch.name), home?.let { own[it]?.title }, null, byHand = chosen != null || rule == ChannelPlaces.OWN)
                }
            }
            if (channels.all { it.id in moved }) vacated += category
        }
        union.aliased.forEach { a -> said.getOrPut(a.category) { ArrayList() } += PlacedChannel(a.key, channelTitle(a.name), null, channelTitle(a.into), byHand = false) }
        return Placement(moved, homes, origins, vacated, said, union)
    }

    /** The category of each network the main playlist has: the one named after it, else the one most of it is in. */
    private fun networks(union: Union, own: Map<Long, LiveCategory>): Map<String, Network> =
        union.lead.filter { it.first in own }.groupBy { it.second.brand }.mapNotNull { (brand, all) ->
            if (brand == null || all.size < MIN_NETWORK) return@mapNotNull null
            val word = brand.substringAfter('|').let { if (it.length > 4) it.removeSuffix("s") else it }
            val shares = all.groupingBy { it.first }.eachCount()
            val named = shares.keys.filter { word in CategoryOrganizer.wordsOf(own.getValue(it).title.orEmpty()) }
            val home = named.singleOrNull() ?: shares.maxBy { it.value }.takeIf { it.value * 3 >= all.size * 2 }?.key ?: return@mapNotNull null
            val there = all.filter { it.first == home }.map { it.second.words }
            if (there.size < 2) return@mapNotNull null
            // "Prime Video 1" to "5" share two words, so "Prime Box Brazil" is not one of them.
            brand to Network(home, there.reduce { a, b -> a.zip(b).takeWhile { (x, y) -> x == y }.map { it.first } })
        }.toMap()

    private fun networkOf(name: String, networks: Map<String, Network>): Long? {
        val parts = NameParts.of(name)
        val network = networks[parts.brand] ?: return null
        return network.home.takeIf { parts.words.take(network.prefix.size) == network.prefix }
    }

    /** Where most of [category]'s known channels are. Those of a network are there for its sake and prove nothing. */
    private fun companyOf(union: Union, category: Long, networks: Map<String, Network>, telling: Set<Long>, kinds: Map<Long, CategoryKind>): Long? {
        val homes = HashMap<Long, Int>()
        union.company[category]?.forEach { (known, n) -> if (known.brand !in networks) homes.merge(known.home, n, Int::plus) }
        val (home, n) = homes.maxByOrNull { it.value } ?: return null
        return home.takeIf { n >= 2 && n * 2 >= homes.values.sum() && it in telling && kinds[it] == kinds[category] }
    }

    private const val MIN_NETWORK = 3

    /**
     * [joined], the strip after [CategoryJoin], with what is only the other playlists' [LiveCategory.tucked]
     * and last, unless the user gave it a name or a place of its own.
     */
    fun tuck(joined: List<LiveCategory>, own: Set<Long>, categoryRules: Map<String, String>): List<LiveCategory> {
        if (own.isEmpty()) return joined
        val named = categoryRules.values.mapNotNullTo(HashSet(), CategoryJoin::keyOf)
        val (tucked, open) = joined.partition { c ->
            val id = (c.key as? LiveKey.Folder)?.id
            id != null && !c.locked && !c.sealed && id !in own && c.also.none(own::contains) && CategoryJoin.keyOf(c.title.orEmpty()) !in named
        }
        return open + tucked.map { it.copy(tucked = true) }
    }

    /** The strip as the list shows it: emptied categories gone, one name once, the rest of the other playlists tucked. */
    fun arrange(strip: List<LiveCategory>, main: Long?, placement: Placement, categoryRules: Map<String, String>): List<LiveCategory> {
        val own = strip.filter { it.key is LiveKey.Folder && it.sourceId == main }.mapTo(HashSet()) { (it.key as LiveKey.Folder).id }
        val left = strip.filter { (it.key as? LiveKey.Folder)?.id !in placement.vacated }
        return tuck(CategoryJoin.join(left, categoryRules), own, categoryRules)
    }
}
