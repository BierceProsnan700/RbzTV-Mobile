package tv.own.owntv.mobile.ui.screens.library

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.sheetListHeight
import tv.own.owntv.mobile.ui.screens.home.formatCount
import tv.own.owntv.mobile.ui.screens.live.RetrySources
import tv.own.owntv.mobile.ui.screens.live.SourceMeasuring
import tv.own.owntv.mobile.ui.screens.live.SourceQualities
import tv.own.owntv.mobile.ui.screens.live.StreamQuality
import tv.own.owntv.mobile.ui.stage.StageGroupLabel
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageTag

/** The parts of a film's list of sources, in order. */
internal enum class SourceGroup { DUBBED, SUBTITLED, NO_YEAR }

/** A film's [copies] by group, each [best] first and those [without] an answer last. An empty group is left out. */
internal fun <T> sourceGroups(copies: TitleCopies<T>, isSubtitled: (T) -> Boolean, best: (T) -> Int, without: (T) -> Boolean): Map<SourceGroup, List<T>> {
    val (subtitled, dubbed) = copies.same.partition(isSubtitled)
    return linkedMapOf(SourceGroup.DUBBED to dubbed, SourceGroup.SUBTITLED to subtitled, SourceGroup.NO_YEAR to copies.unsure)
        .filterValues { it.isNotEmpty() }
        .mapValues { (_, list) -> list.sortedWith(compareBy(without).thenByDescending(best)) }
}

/** A film's sources: a number, what its video is, a tick on the open one. A tap opens another. */
@Composable
internal fun FilmSourcesSheet(
    copies: TitleCopies<MovieEntity>,
    open: Long,
    known: Map<String, StreamQuality>,
    measuring: SourceMeasuring,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    fun qualityOf(film: MovieEntity) = known[SourceQualities.keyOf(film.streamUrl)]
    // In place while they are read: a row does not move away from under the finger.
    val groups = remember(copies, measuring.rounds) {
        sourceGroups(copies, { MovieName.isSubtitled(it.name) }, { film -> qualityOf(film)?.let { MEASURED_FIRST + it.rank } ?: film.qualityRank }, { measuring.hasNoAnswer(it.id) })
    }
    val title = stringResource(R.string.player_tool_sources)
    MobileBottomSheet(onDismissRequest = onDismiss, title = title) {
        StageSheetHeader(title = title)
        LazyColumn(Modifier.heightIn(max = sheetListHeight())) {
            groups.forEach { (group, films) ->
                if (groups.size > 1 || group == SourceGroup.NO_YEAR) item(key = group) {
                    StageGroupLabel(
                        stringResource(
                            when (group) {
                                SourceGroup.DUBBED -> R.string.rbz_dubbed
                                SourceGroup.SUBTITLED -> R.string.rbz_subtitled
                                SourceGroup.NO_YEAR -> R.string.rbz_sources_no_year
                            },
                        ),
                    )
                }
                itemsIndexed(films, key = { _, film -> film.id }) { i, film ->
                    val quality = known[remember(film.streamUrl) { SourceQualities.keyOf(film.streamUrl) }]
                    StageMenuItem(
                        stringResource(R.string.rbz_source_number, formatCount(i + 1)),
                        onClick = { onDismiss(); if (film.id != open) onPick(film.id) },
                        tags = { quality?.badges?.forEach { StageTag(it) }; if (quality == null || measuring.hasNoAnswer(film.id)) measuring.Mark(film.id) },
                        checked = film.id == open,
                    )
                }
            }
            item(key = "retry") { RetrySources(measuring) }
        }
    }
}

/** What was measured goes before what a name claims. */
private const val MEASURED_FIRST = 100
