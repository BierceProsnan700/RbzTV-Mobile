package tv.own.owntv.mobile.series

import android.content.Context
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.database.entity.EpisodeEntity

/** The shows whose episodes are shown in the order they aired, kept on this phone once their page has been opened. */
object AiredOrders {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val state = MutableStateFlow<Map<Long, AiredOrder>>(emptyMap())
    private var file: File? = null

    /** By the id of the show in the playlist. */
    val known: StateFlow<Map<Long, AiredOrder>> = state

    fun start(context: Context) {
        val kept = File(File(context.filesDir, "seasons"), "aired.json").also { file = it }
        scope.launch {
            val read = runCatching { JSONObject(kept.readText()) }.getOrNull() ?: return@launch
            val shows = HashMap<Long, AiredOrder>()
            runCatching {
                read.keys().forEach { key ->
                    val one = read.getJSONObject(key)
                    val n = one.getJSONArray("n")
                    val order = AiredOrder(
                        (0 until n.length() step 4).associate { i -> EpisodePlace(n.getInt(i), n.getInt(i + 1)) to EpisodePlace(n.getInt(i + 2), n.getInt(i + 3)) },
                    )
                    val ids = one.getJSONArray("s")
                    (0 until ids.length()).forEach { shows[ids.getLong(it)] = order }
                }
            }
            state.update { shows + it }
        }
    }

    /** [order] for the shows [seriesIds], null for their own seasons. Whether that changes what is shown. */
    fun learn(seriesIds: List<Long>, order: AiredOrder?): Boolean {
        if (seriesIds.all { state.value[it]?.places == order?.places }) return false
        state.update { all -> if (order == null) all - seriesIds.toSet() else all + seriesIds.associateWith { order } }
        val now = state.value
        scope.launch { write(now) }
        return true
    }

    /** [episode] with the season and number it is shown under. Never written to the database or asked of TMDB. */
    fun shown(episode: EpisodeEntity, all: Map<Long, AiredOrder> = state.value): EpisodeEntity {
        val stored = EpisodePlace(episode.seasonNumber, episode.episodeNumber)
        val own = EpisodeNumbers.asListed(stored)
        val place = all[episode.seriesId]?.placeOf(own) ?: own
        return if (place == stored) episode else episode.copy(seasonNumber = place.season, episodeNumber = place.number)
    }

    private fun write(all: Map<Long, AiredOrder>) {
        val to = file ?: return
        runCatching {
            val json = JSONObject()
            all.entries.groupBy({ it.value.places }, { it.key }).entries.forEachIndexed { i, (places, ids) ->
                val numbers = JSONArray()
                places.forEach { (own, shown) -> numbers.put(own.season).put(own.number).put(shown.season).put(shown.number) }
                json.put(i.toString(), JSONObject().put("s", JSONArray(ids)).put("n", numbers))
            }
            to.parentFile?.mkdirs()
            to.writeText(json.toString())
        }
    }
}
