package tv.own.owntv.mobile.ui.screens.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.content.EpisodeTitles
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.mobile.series.EpisodeNumbers

/** Which copy of an episode a tap plays when a show has both, kept on this phone. */
object EpisodeLanguage {
    private const val PREFS = "rbztv"
    private const val KEY = "episodes_subtitled"
    private val state = MutableStateFlow(false)
    val subtitled: StateFlow<Boolean> = state

    fun start(context: Context) {
        state.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
    }

    fun choose(context: Context, subtitled: Boolean) {
        state.value = subtitled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, subtitled).apply()
    }
}

/**
 * One episode, whatever number of copies the playlists carry. [episode] is the copy a tap plays, completed
 * with what only another copy knows (plot, picture, length, air date); [copies] are all of them, that one first.
 */
data class EpisodeGroup(val episode: EpisodeEntity, val copies: List<EpisodeEntity>) {
    val ids: Set<Long> = copies.mapTo(LinkedHashSet()) { it.id }
}

/** Joins the copies of a show's episodes: dubbed, subtitled, 4K, or simply listed twice. */
internal object EpisodeGrouping {

    /** One group per episode, in watching order. [showName] is the show a copy is filed under, which may carry the mark. */
    fun group(episodes: List<EpisodeEntity>, subtitled: Boolean, showName: (Long) -> String = { "" }): List<EpisodeGroup> =
        episodes.filterNot { EpisodeNumbers.isSetAside(it.seasonNumber, it.episodeNumber) }.groupBy { keyOf(it) }.values.map { copies ->
            // Stable: within a language the playlist's own order stands.
            val ordered = copies.sortedBy { isSubtitled(it, showName) != subtitled }
            EpisodeGroup(completed(ordered), ordered)
        }.sortedWith(compareBy(EpisodeOrder.episodes) { it.episode })

    /** Season and number; an episode without a number is only itself. */
    private fun keyOf(e: EpisodeEntity): String =
        if (e.episodeNumber > 0) "${e.seasonNumber}x${e.episodeNumber}" else "${e.seasonNumber}#${e.name.trim().lowercase()}"

    fun isSubtitled(e: EpisodeEntity, showName: (Long) -> String): Boolean =
        MovieName.isSubtitled(e.name) || (!MovieName.isDubbed(e.name) && MovieName.isSubtitled(showName(e.seriesId)))

    private fun completed(copies: List<EpisodeEntity>): EpisodeEntity = copies.first().let { first ->
        first.copy(
            plot = copies.firstNotNullOfOrNull { c -> c.plot?.takeIf { it.isNotBlank() } },
            imageUrl = copies.firstNotNullOfOrNull { c -> c.imageUrl?.takeIf { it.isNotBlank() } },
            durationSecs = copies.firstNotNullOfOrNull { c -> c.durationSecs?.takeIf { it > 0 } },
            airDateMs = copies.firstNotNullOfOrNull { it.airDateMs },
        )
    }

    /** Where each episode was left, by the id of its [EpisodeGroup.episode]: the copy watched last says. */
    fun progress(groups: List<EpisodeGroup>, rows: List<PlaybackProgressEntity>): Map<Long, PlaybackProgressEntity> {
        val byId = rows.associateBy { it.itemId }
        return groups.mapNotNull { g ->
            g.copies.mapNotNull { byId[it.id] }.maxByOrNull { it.updatedAt }?.let { g.episode.id to it.copy(itemId = g.episode.id) }
        }.toMap()
    }

    /**
     * What plays from [episode] on: each episode once, in its language where there is one, with the very copy
     * that was picked in its place. Without this, the next episode of E1 was E1's other copy.
     *
     * [own] are the show's episodes; one that only the [others], the show's entries in other playlists, have
     * comes from there, so a season split between playlists plays through.
     */
    fun queue(own: List<EpisodeEntity>, others: List<EpisodeEntity>, episode: EpisodeEntity, showName: (Long) -> String): List<EpisodeEntity> {
        val subtitled = isSubtitled(episode, showName)
        return group(own + others, subtitled, showName).map { g ->
            val spoken = g.copies.filter { isSubtitled(it, showName) == subtitled }.ifEmpty { g.copies }
            if (episode.id in g.ids) episode else spoken.firstOrNull { it.seriesId == episode.seriesId } ?: spoken.first()
        }.let { all -> if (all.any { it.id == episode.id }) all else listOf(episode) }
    }

    /** The other copies of [episode] among [all], in its language, in the playlists' order. */
    fun otherCopies(all: List<EpisodeEntity>, episode: EpisodeEntity, showName: (Long) -> String): List<EpisodeEntity> {
        val subtitled = isSubtitled(episode, showName)
        return all.filter { it.id != episode.id && keyOf(it) == keyOf(episode) && isSubtitled(it, showName) == subtitled }
    }

    /** The episode's own title from any of [copies], without the show, the code and the marks; null when none has one. */
    fun title(copies: List<EpisodeEntity>, showName: String, plainShow: String): String? =
        copies.firstNotNullOfOrNull { c ->
            val name = MovieName.withoutMarks(c.name)
            EpisodeTitles.clean(name, MovieName.withoutMarks(showName))?.let { EpisodeTitles.clean(it, MovieName.withoutMarks(plainShow)) }
        }
}
