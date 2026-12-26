package tv.own.owntv.mobile.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.ChannelVersion
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.components.sheetListHeight
import tv.own.owntv.mobile.ui.screens.home.formatCount
import tv.own.owntv.mobile.ui.screens.live.MeasureState
import tv.own.owntv.mobile.ui.screens.live.MeasureWhen
import tv.own.owntv.mobile.ui.screens.live.SourceHealthStore
import tv.own.owntv.mobile.ui.screens.live.SourceQualities
import tv.own.owntv.mobile.ui.screens.live.channelTitle
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageTag
import tv.own.owntv.mobile.ui.stage.StageTagTone
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * "Sources": the live channel playing and its other copies, in any playlist, best picture first. A row is
 * the channel's name, a number to tell copies apart, and the picture its stream really carries: known from
 * watching it, or read while the sheet is open. What the name claims is not shown. The first, starred, is
 * the one the channel opens with; the one playing is ticked, and a tap on another switches to it. Sources
 * that do not answer are folded away at the end.
 */
@Composable
fun SourcesSheet(
    load: suspend () -> List<ChannelVersion>,
    playing: ChannelEntity,
    qualities: SourceQualities,
    health: SourceHealthStore,
    onPick: (ChannelEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    var versions by remember { mutableStateOf<List<ChannelVersion>?>(null) }
    var offline by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showOffline by remember { mutableStateOf(false) }
    suspend fun refresh(): List<ChannelVersion> = load().also { found ->
        offline = found.filter { it.channel.id != playing.id && health.isOffline(it.channel.streamUrl) }.mapTo(HashSet()) { it.channel.id }
        versions = found
    }
    val known by qualities.known.collectAsStateWithLifecycle()
    val states = remember { mutableStateMapOf<Long, MeasureState>() }
    var onRequest by remember { mutableStateOf<List<ChannelEntity>>(emptyList()) }
    var requested by remember { mutableStateOf(false) }
    val say: (Long, MeasureState?) -> Unit = { id, state -> if (state == null) states.remove(id) else states[id] = state }
    // Both end with the sheet: nothing is read once the user has left it.
    LaunchedEffect(requested) {
        val channels = refresh().map { it.channel }
        val plan = qualities.plan(channels, playing, opened = true)
        fun due(at: MeasureWhen) = channels.filter { plan[it] == at && states[it.id] != MeasureState.NO_ANSWER }
        onRequest = if (requested) emptyList() else due(MeasureWhen.ASKED)
        qualities.measure(due(MeasureWhen.NOW) + if (requested) due(MeasureWhen.ASKED) else emptyList(), say)
        // What was learned puts them in order, and those that did not answer leave the list.
        refresh()
    }
    val palette = LocalStagePalette.current
    val title = stringResource(R.string.player_tool_sources)
    val bestText = stringResource(R.string.rbz_source_best)
    MobileBottomSheet(onDismissRequest = onDismiss, title = title) {
        StageSheetHeader(title = title)
        val (down, list) = (versions ?: return@MobileBottomSheet).partition { it.channel.id in offline }
        val best = list.firstOrNull()?.takeIf { list.size > 1 && known.containsKey(SourceQualities.keyOf(it.channel.streamUrl)) }?.channel?.id
        LazyColumn(Modifier.heightIn(max = sheetListHeight())) {
            itemsIndexed(if (showOffline) list + down else list, key = { _, v -> v.channel.id }) { index, v ->
                val current = v.channel.id == playing.id
                val quality = known[remember(v.channel.streamUrl) { SourceQualities.keyOf(v.channel.streamUrl) }]
                StageMenuItem(
                    remember(v.name) { channelTitle(v.name) },
                    onClick = { onDismiss(); if (!current) onPick(v.channel) },
                    leading = {
                        Box(Modifier.widthIn(min = 18.dp), contentAlignment = Alignment.Center) {
                            Text(formatCount(index + 1), style = stageText(13f, 700), color = palette.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    tags = {
                        if (v.channel.id == best) StageIcon(MobileIcons.Star, 14.dp, stageAccent.accent, Modifier.semantics { contentDescription = bestText })
                        if (health.of(v.channel.streamUrl).chokes) StageTag(stringResource(R.string.rbz_source_stalls), tone = StageTagTone.WARN)
                        quality?.badges?.forEach { StageTag(it) }
                    },
                    count = if (v.channel.id in offline) stringResource(R.string.rbz_source_offline) else if (quality != null) null else when (states[v.channel.id]) {
                        MeasureState.MEASURING -> stringResource(R.string.rbz_quality_measuring)
                        MeasureState.NO_ANSWER -> stringResource(R.string.rbz_quality_no_answer)
                        null -> stringResource(R.string.rbz_quality_unknown)
                    },
                    checked = current,
                )
            }
            // Only the channel itself: say so, rather than leave a list of one that looks like a fault.
            if (list.size + down.size <= 1) item(key = "none") {
                StageMenuItem(stringResource(R.string.player_sources_none), onClick = onDismiss, enabled = false)
            }
            if (down.isNotEmpty() && !showOffline) item(key = "offline") {
                StageMenuItem(
                    stringResource(R.string.rbz_sources_offline),
                    onClick = { showOffline = true },
                    count = formatCount(down.size),
                    chevron = true,
                )
            }
            if (onRequest.isNotEmpty()) item(key = "measure") {
                StageMenuItem(
                    stringResource(R.string.rbz_quality_measure),
                    onClick = { requested = true },
                    icon = MobileIcons.Refresh,
                )
                Text(
                    stringResource(R.string.rbz_quality_measure_line),
                    style = stageText(12f, 500),
                    color = palette.dim,
                    modifier = Modifier.padding(start = 42.dp, end = 12.dp, bottom = 8.dp),
                )
            }
        }
    }
}
