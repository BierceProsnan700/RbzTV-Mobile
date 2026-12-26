package tv.own.owntv.mobile.ui.screens.live

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageMenuItem

/** The reading of the qualities of a list of sources, a channel's, a film's or an episode's, while the list is open. */
@Stable
internal class SourceMeasuring(private val qualities: SourceQualities) {
    private val states = mutableStateMapOf<Long, MeasureState>()

    /** There is something to ask for: sources that could stop what is playing, or that did not answer. */
    var asks by mutableStateOf(false)
        private set

    /** How many times the user asked. */
    var requested by mutableIntStateOf(0)
        private set

    /** How many readings ended. */
    var rounds by mutableIntStateOf(0)
        private set

    fun request() {
        states.clear()
        asks = false
        requested++
    }

    /** Reads those of [channels] not known yet, beside [playing]. Called again once [requested]. [lengthOf]: see [SourceQualities.measure]. */
    suspend fun read(channels: List<ChannelEntity>, playing: ChannelEntity?, lengthOf: Set<Long> = emptySet()) {
        val again = requested > 0
        if (!again) channels.filter { it.id != playing?.id && qualities.isOffline(it) }.forEach { states[it.id] = MeasureState.NO_ANSWER }
        val plan = qualities.plan(channels, playing, opened = true, again, lengthOf)
        fun due(at: MeasureWhen) = channels.filter { plan[it] == at && states[it.id] != MeasureState.NO_ANSWER }
        val waiting = due(MeasureWhen.ASKED)
        qualities.measure(due(MeasureWhen.NOW) + if (again) waiting else emptyList(), again, lengthOf) { id, state ->
            if (state == null) states.remove(id) else states[id] = state
        }
        asks = (!again && waiting.isNotEmpty()) || channels.any { states[it.id] == MeasureState.NO_ANSWER }
        rounds++
    }

    fun hasNoAnswer(id: Long): Boolean = states[id] == MeasureState.NO_ANSWER

    /** What the row of the source [id] shows while its quality is not known: a mark, and words only for a screen reader. */
    @Composable
    fun Mark(id: Long) {
        val dim = LocalStagePalette.current.dim
        when (states[id]) {
            MeasureState.MEASURING -> {
                val text = stringResource(R.string.rbz_quality_measuring)
                CircularProgressIndicator(Modifier.size(13.dp).semantics { contentDescription = text }, color = dim, strokeWidth = 1.6.dp)
            }
            MeasureState.NO_ANSWER -> {
                val text = stringResource(R.string.rbz_quality_no_answer)
                StageIcon(MobileIcons.WifiOff, 16.dp, dim, Modifier.semantics { contentDescription = text })
            }
            null -> Unit
        }
    }
}

/** The end of a list of sources: asks those left again. */
@Composable
internal fun RetrySources(measuring: SourceMeasuring) {
    if (measuring.asks) StageMenuItem(stringResource(R.string.rbz_sources_retry), onClick = measuring::request, icon = MobileIcons.Refresh)
}
