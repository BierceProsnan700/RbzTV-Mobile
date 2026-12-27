package tv.own.owntv.mobile.picks

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.core.content.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.model.HomeRow
import tv.own.owntv.mobile.R

/** RbzTV's own rows on Home. [needsKey]: asked of TMDB, so only with the user's own key. In their order at first. */
enum class PickRow(@param:StringRes val title: Int, @param:StringRes val description: Int, val needsKey: Boolean) {
    OSCARS(R.string.rbz_oscars, R.string.rbz_oscars_line, needsKey = false),
    TOP_SHOWS(R.string.rbz_top_shows, R.string.rbz_top_shows_line, needsKey = true),
    TOP_FILMS(R.string.rbz_top_films, R.string.rbz_top_films_line, needsKey = true),
}

/** A row of Home: one of core's, or one of RbzTV's. */
sealed interface HomeSection {
    val key: String

    data class Core(val row: HomeRow) : HomeSection {
        override val key: String get() = row.name
    }

    data class Pick(val row: PickRow) : HomeSection {
        override val key: String get() = PREFIX + row.name
    }

    companion object {
        private const val PREFIX = "rbztv:"

        /**
         * The rows in the user's order. Core keeps the order of its own, and its list of rows is closed; [stored] is
         * the last order of all, by key, and says where RbzTV's stand among them. A row it lacks goes to the end.
         */
        fun arrange(core: List<HomeRow>, stored: List<String>): List<HomeSection> {
            val left = ArrayDeque(core)
            val cores = core.mapTo(HashSet()) { it.name }
            val picks = PickRow.entries.map(::Pick)
            val placed = stored.distinct().mapNotNull { key ->
                if (key in cores) left.removeFirstOrNull()?.let(::Core) else picks.firstOrNull { it.key == key }
            }
            return placed + left.map(::Core) + picks.filter { it !in placed }
        }
    }
}

/** Which of RbzTV's rows a profile has hidden, and the [order] of all its rows by key. */
data class PickRowsConfig(val hidden: Set<PickRow> = emptySet(), val order: List<String> = emptyList())

/** Where [PickRowsConfig] is kept, one for each profile. */
object PickRows {
    private const val PREFS = "rbztv"
    private lateinit var prefs: SharedPreferences
    private val changes = MutableStateFlow(0)

    fun start(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    fun config(profileId: Long): Flow<PickRowsConfig> = changes.map { read(profileId) }.distinctUntilChanged()

    fun update(profileId: Long, transform: (PickRowsConfig) -> PickRowsConfig) {
        val config = transform(read(profileId))
        prefs.edit {
            putStringSet(hiddenKey(profileId), config.hidden.mapTo(HashSet()) { it.name })
            putString(orderKey(profileId), config.order.joinToString(","))
        }
        changes.value++
    }

    private fun read(profileId: Long): PickRowsConfig {
        val hidden = prefs.getStringSet(hiddenKey(profileId), null).orEmpty()
        return PickRowsConfig(
            hidden = PickRow.entries.filterTo(HashSet()) { it.name in hidden },
            order = prefs.getString(orderKey(profileId), null).orEmpty().split(',').filter { it.isNotEmpty() },
        )
    }

    private fun hiddenKey(profileId: Long) = "home_picks_hidden_$profileId"
    private fun orderKey(profileId: Long) = "home_picks_order_$profileId"
}
