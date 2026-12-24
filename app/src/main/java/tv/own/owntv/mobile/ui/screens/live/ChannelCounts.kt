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

    val all: Int get() = alone + everywhere.size

    fun of(categoryId: Long): Int = (aloneIn[categoryId] ?: 0) + (keysIn[categoryId]?.size ?: 0)

    companion object {
        /** A larger playlist keeps the plain count: reading every name for a number is not worth the wait. */
        const val MAX_ROWS = 20_000
    }
}
