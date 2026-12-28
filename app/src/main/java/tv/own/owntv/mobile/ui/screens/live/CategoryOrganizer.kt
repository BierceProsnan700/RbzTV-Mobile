package tv.own.owntv.mobile.ui.screens.live

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.core.live.LiveKey

/**
 * The categories the user joined to others, kept on this phone: the [CategoryJoin] key of a category and the
 * name of the one it goes to, an existing category's or a new one. By name, so a playlist that is updated or
 * added again finds its categories where they were put.
 */
object CategoryMerges {
    private const val PREFS = "rbztv_categories"
    private val state = MutableStateFlow<Map<String, String>>(emptyMap())
    val rules: StateFlow<Map<String, String>> = state

    fun start(context: Context) {
        state.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
            .mapNotNull { (key, title) -> (title as? String)?.let { key to it } }.toMap()
    }

    /** Each key to its new home, or null to leave it by itself again. */
    fun put(context: Context, changes: Map<String, String?>) {
        val edit = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        val next = HashMap(state.value)
        changes.forEach { (key, title) ->
            // A category joined to its own name is kept by itself: not in "Other channels", its channels not spread.
            if (title.isNullOrBlank()) { next.remove(key); edit.remove(key) } else {
                next[key] = title.trim()
                edit.putString(key, title.trim())
                // Joined the other way round before: the newest choice wins over a circle.
                CategoryJoin.keyOf(title)?.takeIf { back -> back != key && next[back]?.let(CategoryJoin::keyOf) == key }?.let { next.remove(it); edit.remove(it) }
            }
        }
        state.value = next
        edit.apply()
    }
}

/** How many channels a playlist has, and how many of them the playlists before it did not. */
internal data class AddedChannels(val sourceId: Long, val total: Int, val fresh: Int) {
    val joined: Int get() = total - fresh
}

/** A category only the other playlists have: [home] is where the user put it, [suggestion] where it seems to belong. */
internal data class FreshCategory(
    val key: String,
    val title: String,
    val channels: Int,
    val home: String?,
    val suggestion: String?,
    /** What became of its channels: listed elsewhere, a source, or still here. */
    val placed: List<PlacedChannel> = emptyList(),
    /** Another playlist's; the main one's own have nothing to decide unless joined. */
    val added: Boolean = false,
    /** The main playlist has one of this name, which lists what is left. */
    val known: Boolean = false,
) {
    /** Kept by itself because the user said so. */
    val alone: Boolean get() = home != null && CategoryJoin.keyOf(home) == key
    val moved: Int get() = placed.count { it.home != null }
    val sources: Int get() = placed.count { it.into != null }
    val left: Int get() = placed.count { it.home == null && it.into == null }
}

internal data class CategoryPlan(
    val playlists: List<AddedChannels> = emptyList(),
    val categories: List<FreshCategory> = emptyList(),
    /** Names a category can go to, as the strip writes them. */
    val homes: List<String> = emptyList(),
    /** The main playlist's, which a single channel can go to. */
    val own: List<String> = emptyList(),
) {
    val undecided: Int get() = categories.count { it.home == null && !it.known && (it.placed.isEmpty() || it.left > 0) }
}

/** What the other playlists brought, and where each new category could go. */
internal object CategoryOrganizer {

    /** [folders] is the strip before anything is joined, [main] the playlist that leads. */
    fun plan(folders: List<LiveCategory>, main: Long?, rules: Map<String, String>, union: Union, placement: Placement = Placement()): CategoryPlan {
        val open = folders.filter { it.key is LiveKey.Folder && !it.locked && !it.sealed }
        val byKey = open.mapNotNull { c -> CategoryJoin.keyOf(c.title.orEmpty())?.let { it to c } }.groupBy({ it.first }, { it.second })
        val own = byKey.filterValues { same -> same.any { it.sourceId == main } }
        val homes = own.filterKeys { it !in rules }.values.map { it.first { c -> c.sourceId == main } }
        val homeOf = own.values.flatten().associate { c -> (c.key as LiveKey.Folder).id to c }
        fun of(ids: List<Long>) = ids.flatMap { placement.channels[it].orEmpty() }.distinctBy { it.key }
        val listed = byKey.filter { (key, same) -> key !in own || key in rules || of(same.map { (it.key as LiveKey.Folder).id }).any { it.home != null || it.into != null } }.map { (key, same) ->
            val ids = same.map { (it.key as LiveKey.Folder).id }
            val title = same.first().title.orEmpty()
            // Where the channels of this category that were already known are listed.
            val company = HashMap<Long, Int>()
            ids.forEach { id -> union.company[id]?.forEach { (home, n) -> company.merge(home.home, n, Int::plus) } }
            FreshCategory(
                key = key,
                title = title,
                channels = union.counts?.of(ids) ?: 0,
                home = rules[key],
                suggestion = suggest(title, homes, company.mapNotNull { (id, n) -> homeOf[id]?.let { it to n } })?.title?.takeIf { key !in own },
                placed = of(ids),
                added = key !in own || of(ids).isNotEmpty(),
                known = key in own,
            )
        }
        // Categories with nothing left to list, for what their channels became.
        val shown = listed.mapTo(HashSet()) { it.key }
        val gone = union.emptied.filter { CategoryKind.of(union.titles[it]) != CategoryKind.ADULT }
            .mapNotNull { id -> CategoryJoin.keyOf(union.titles[id].orEmpty())?.let { it to id } }.groupBy({ it.first }, { it.second })
            .filter { (key, ids) -> key !in shown && of(ids).isNotEmpty() }
            .map { (key, ids) -> FreshCategory(key, union.titles[ids.first()].orEmpty(), 0, rules[key], null, of(ids), added = true, known = key in own) }
        val categories = listed + gone
        val named = categories.mapNotNull { it.home }.filter { CategoryJoin.keyOf(it) !in own }
        return CategoryPlan(union.added, categories, (homes.map { it.title.orEmpty() } + named + categories.filter { it.home == null }.map { it.title }).distinct(), homes.map { it.title.orEmpty() })
    }

    /**
     * The category of [homes] that [title] belongs in, or null: the same name but for filler ("RECORD TV" and
     * "CANAIS: RECORD"), else the one most of its known channels are in already ([company]), else one that
     * holds or is held by its name, else one on the same subject.
     */
    fun suggest(title: String, homes: List<LiveCategory>, company: List<Pair<LiveCategory, Int>>): LiveCategory? {
        val words = wordsOf(title)
        val named = homes.map { it to wordsOf(it.title.orEmpty()) }.filter { it.second.isNotEmpty() }
        if (words.isNotEmpty()) named.firstOrNull { it.second == words }?.let { return it.first }
        val all = company.sumOf { it.second }
        company.maxByOrNull { it.second }?.takeIf { (home, n) -> n >= 2 && n * 2 >= all && home in homes }?.let { return it.first }
        if (words.isEmpty()) return null
        named.filter { it.second.containsAll(words) || words.containsAll(it.second) }.minByOrNull { it.second.size }?.let { return it.first }
        val subject = SUBJECTS.firstOrNull { s -> words.any(s::contains) } ?: return null
        return named.firstOrNull { (_, w) -> w.any(subject::contains) }?.first
    }

    fun wordsOf(title: String): Set<String> =
        CategoryJoin.keyOf(title)?.substringAfter('|')?.split(' ').orEmpty().filterTo(LinkedHashSet()) { it.isNotEmpty() && it !in FILLER }

    private fun words(all: String): Set<String> = all.split(' ').toSet()

    private val FILLER = words("tv canal canai canais rede de da do das dos e a o os as z live 24h 4k uhd fhd hd h265 hevc")

    /** Words as [CategoryJoin.keyOf] leaves them: no accents, no plural "s" after four letters. */
    private val SUBJECTS = listOf(
        words("luta lutas ufc fight combate boxe mma"),
        words("esporte esportivo sport sports futebol"),
        words("filme movie cinema telecine hbo"),
        words("serie series"),
        words("noticia new news jornalismo jornai"),
        words("infantil infantis infanti kid kids desenho crianca"),
        words("documentario docs cultura"),
        words("musica musicai musicais music clipe"),
        words("religioso religiao gospel catolico evangelico"),
        words("adulto adult xxx 18"),
        words("reality realities bbb fazenda"),
        words("variedade entretenimento"),
        words("aberto abertos aberta"),
    )
}
