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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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
import tv.own.owntv.mobile.ui.screens.live.SourceQualities
import tv.own.owntv.mobile.ui.screens.live.channelTitle
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageTag
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * "Sources": the live channel playing and its other copies, in any playlist, best picture first. A row is
 * the channel's name, a number to tell copies apart, and the picture its stream really carries: known from
 * watching it, or read while the sheet is open. What the name claims is not shown. The one playing is
 * ticked; a tap on another switches to it.
 */
@Composable
fun SourcesSheet(
    load: suspend () -> List<ChannelVersion>,
    playing: ChannelEntity,
    qualities: SourceQualities,
    onPick: (ChannelEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val versions by produceState<List<ChannelVersion>?>(null) { value = load() }
    val known by qualities.known.collectAsStateWithLifecycle()
    val states = remember { mutableStateMapOf<Long, MeasureState>() }
    var onRequest by remember { mutableStateOf<List<ChannelEntity>>(emptyList()) }
    var requested by remember { mutableStateOf(false) }
    val say: (Long, MeasureState?) -> Unit = { id, state -> if (state == null) states.remove(id) else states[id] = state }
    // Both end with the sheet: nothing is read once the user has left it.
    LaunchedEffect(versions, requested) {
        val channels = versions?.map { it.channel } ?: return@LaunchedEffect
        val plan = qualities.plan(channels, playing)
        fun due(at: MeasureWhen) = channels.filter { plan[it] == at && states[it.id] != MeasureState.NO_ANSWER }
        onRequest = if (requested) emptyList() else due(MeasureWhen.ASKED)
        qualities.measure(due(MeasureWhen.NOW) + if (requested) due(MeasureWhen.ASKED) else emptyList(), say)
    }
    val palette = LocalStagePalette.current
    val title = stringResource(R.string.player_tool_sources)
    MobileBottomSheet(onDismissRequest = onDismiss, title = title) {
        StageSheetHeader(title = title)
        val list = versions ?: return@MobileBottomSheet
        LazyColumn(Modifier.heightIn(max = sheetListHeight())) {
            itemsIndexed(list, key = { _, v -> v.channel.id }) { index, v ->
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
                    tags = if (quality == null) null else { { quality.badges.forEach { StageTag(it) } } },
                    count = if (quality != null) null else when (states[v.channel.id]) {
                        MeasureState.MEASURING -> stringResource(R.string.rbz_quality_measuring)
                        MeasureState.NO_ANSWER -> stringResource(R.string.rbz_quality_no_answer)
                        null -> stringResource(R.string.rbz_quality_unknown)
                    },
                    checked = current,
                )
            }
            // Only the channel itself: say so, rather than leave a list of one that looks like a fault.
            if (list.size <= 1) item(key = "none") {
                StageMenuItem(stringResource(R.string.player_sources_none), onClick = onDismiss, enabled = false)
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
