package tv.own.owntv.mobile.ui.screens.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.mobile.R

/** The reading of the qualities of a list of sources, a channel's or an episode's, while the list is open. */
@Stable
internal class SourceMeasuring(private val qualities: SourceQualities) {
    private val states = mutableStateMapOf<Long, MeasureState>()

    /** Some sources are only read if the user says so: it could stop what is playing. */
    var asks by mutableStateOf(false)
        private set

    /** The user said so. */
    var requested by mutableStateOf(false)
        private set

    fun request() {
        requested = true
    }

    /** Reads those of [channels] not known yet, beside [playing]. Called again once [requested]. */
    suspend fun read(channels: List<ChannelEntity>, playing: ChannelEntity?) {
        val plan = qualities.plan(channels, playing, opened = true)
        fun due(at: MeasureWhen) = channels.filter { plan[it] == at && states[it.id] != MeasureState.NO_ANSWER }
        val waiting = due(MeasureWhen.ASKED)
        asks = !requested && waiting.isNotEmpty()
        qualities.measure(due(MeasureWhen.NOW) + if (requested) waiting else emptyList()) { id, state ->
            if (state == null) states.remove(id) else states[id] = state
        }
    }

    /** What the row of the source [id] says while its quality is not known. */
    @Composable
    fun textOf(id: Long): String = stringResource(
        when (states[id]) {
            MeasureState.MEASURING -> R.string.rbz_quality_measuring
            MeasureState.NO_ANSWER -> R.string.rbz_quality_no_answer
            null -> R.string.rbz_quality_unknown
        },
    )
}
