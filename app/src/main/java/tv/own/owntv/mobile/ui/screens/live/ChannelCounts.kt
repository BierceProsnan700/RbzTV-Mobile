package tv.own.owntv.mobile.ui.screens.live

/**
 * How many channels a list shows once [ChannelGrouping] has left the copies out, so the number beside a
 * category is the number of rows in it.
 */
internal class ChannelCounts {
    private var alone = 0
    private val everywhere = HashSet<String>()
    private val aloneIn = HashMap<Long, Int>()
    private val keysIn = HashMap<Long, HashSet<String>>()

    /** [key] is [ChannelGrouping.keyOf]; null, a name that says nothing, always counts as a row of its own. */
    fun add(categoryId: Long?, key: String?) {
        if (key == null) {
            alone++
            if (categoryId != null) aloneIn[categoryId] = (aloneIn[categoryId] ?: 0) + 1
        } else {
            everywhere += key
            if (categoryId != null) keysIn.getOrPut(categoryId) { HashSet() } += key
        }
    }

    /** The channel [key] is listed in [to] instead of [from]. */
    fun move(key: String, from: Long, to: Long) {
        if (keysIn[from]?.remove(key) == true) keysIn.getOrPut(to) { HashSet() } += key
    }

    fun copy(): ChannelCounts = ChannelCounts().also { c ->
        c.alone = alone
        c.everywhere += everywhere
        c.aloneIn += aloneIn
        keysIn.forEach { (id, keys) -> c.keysIn[id] = HashSet(keys) }
    }

    val all: Int get() = alone + everywhere.size

    /** The rows of these categories shown as one: a channel two of them carry is one row. */
    fun of(categoryIds: List<Long>): Int = categoryIds.sumOf { aloneIn[it] ?: 0 } +
        (categoryIds.singleOrNull()?.let { keysIn[it]?.size ?: 0 } ?: categoryIds.flatMapTo(HashSet()) { keysIn[it].orEmpty() }.size)

    fun of(categoryId: Long): Int = of(listOf(categoryId))

    companion object {
        /** A larger playlist keeps the plain count: reading every name for a number is not worth the wait. */
        const val MAX_ROWS = 20_000
    }
}
