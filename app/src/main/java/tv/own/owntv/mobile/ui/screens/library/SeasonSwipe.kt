package tv.own.owntv.mobile.ui.screens.library

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What a drag across the episodes means. */
internal object SeasonSwipeRules {
    private const val FAR_ENOUGH = 0.22f

    /**
     * -1 to pull in what is on the left, 1 what is on the right, 0 to fall back. [travel] is how far the episodes
     * were moved on a page [width] wide, [velocity] how fast the finger left, a flick from [flick] on.
     */
    fun step(travel: Float, width: Int, velocity: Float, flick: Float): Int = when {
        // Thrown back the way it came: the user changed their mind.
        abs(velocity) >= flick -> if (velocity * travel > 0) side(travel) else 0
        abs(travel) >= width * FAR_ENOUGH -> side(travel)
        else -> 0
    }

    private fun side(travel: Float): Int = if (travel < 0) 1 else -1

    /** The season [step] tabs away from [selected], or null past either end. */
    fun neighbour(seasons: List<Int>, selected: Int?, step: Int): Int? {
        val at = seasons.indexOf(selected)
        return if (step == 0 || at < 0) null else seasons.getOrNull(at + step)
    }
}

/**
 * Changes the season with a finger drawn sideways over the episodes, which follow it. The header is left out: its
 * tabs scroll sideways themselves.
 */
@Stable
internal class SeasonSwipe(private val list: LazyListState, private val scope: CoroutineScope) {
    private var seasons: List<Int> = emptyList()
    private var selected: Int? = null
    private var onSelect: (Int) -> Unit = {}
    private var rtl = false
    private var settling: Job? = null

    /** How far the episodes are drawn from their place. */
    var shift by mutableFloatStateOf(0f)
        private set

    /** Where the season tabs begin and end, from the top of the page's content. */
    private var tabsTop = 0
    private var tabsBottom = 0

    fun update(seasons: List<Int>, selected: Int?, rtl: Boolean, onSelect: (Int) -> Unit) {
        this.seasons = seasons
        this.selected = selected
        this.rtl = rtl
        this.onSelect = onSelect
    }

    fun tabsAt(top: Int, bottom: Int) {
        tabsTop = top
        tabsBottom = bottom
    }

    /** Whether a finger put down at [y] of the page is on the episodes. */
    fun covers(y: Float): Boolean = list.firstVisibleItemIndex > 0 || y >= tabsBottom - list.firstVisibleItemScrollOffset

    /** The place to go on from: the episodes may be caught on their way. */
    fun grab(): Float {
        settling?.cancel()
        return shift
    }

    fun drag(to: Float) {
        // Past the last season they give a little, to say there is nothing there.
        shift = if (neighbour(if (to < 0) 1 else -1) != null) to else to * END_GIVE
    }

    /** The finger left at [velocity]; nothing is chosen when the gesture was [cancelled]. */
    fun release(width: Int, velocity: Float, flick: Float, cancelled: Boolean) {
        val step = if (cancelled) 0 else SeasonSwipeRules.step(shift, width, velocity, flick)
        val season = neighbour(step)
        settling = scope.launch {
            if (season != null) {
                val away = -step * width.toFloat()
                slide(away, OUT_MS)
                onSelect(season)
                // From deep in a season the next one starts at its first episode, under the tabs.
                if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > tabsTop) list.scrollToItem(0, tabsTop)
                shift = -away
            }
            slide(0f, IN_MS)
        }
    }

    private fun neighbour(step: Int): Int? = SeasonSwipeRules.neighbour(seasons, selected, if (rtl) -step else step)

    private suspend fun slide(to: Float, millis: Int) = animate(shift, to, animationSpec = tween(millis)) { value, _ -> shift = value }

    private companion object {
        const val END_GIVE = 0.2f
        const val OUT_MS = 120
        const val IN_MS = 200
    }
}

@Composable
internal fun rememberSeasonSwipe(list: LazyListState, seasons: List<Int>, selected: Int?, onSelect: (Int) -> Unit): SeasonSwipe {
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val swipe = remember(list, scope) { SeasonSwipe(list, scope) }
    SideEffect { swipe.update(seasons, selected, rtl, onSelect) }
    return swipe
}

/** The page the finger is drawn over. */
internal fun Modifier.seasonSwipe(swipe: SeasonSwipe): Modifier = pointerInput(swipe) {
    val flick = FLICK.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!swipe.covers(down.position.y)) return@awaitEachGesture
        var travel = 0f
        // Up and down stays the list's: it takes the gesture first, and this one ends here.
        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
            change.consume()
            travel = over
        } ?: return@awaitEachGesture
        travel += swipe.grab()
        swipe.drag(travel)
        val speed = VelocityTracker()
        speed.addPosition(start.uptimeMillis, start.position)
        val finished = horizontalDrag(start.id) { change ->
            speed.addPosition(change.uptimeMillis, change.position)
            travel += change.positionChange().x
            swipe.drag(travel)
            change.consume()
        }
        swipe.release(size.width, speed.calculateVelocity().x, flick, cancelled = !finished)
    }
}

/** What moves with the finger. */
internal fun Modifier.movedBy(swipe: SeasonSwipe): Modifier = graphicsLayer {
    translationX = swipe.shift
}

private val FLICK = 400.dp
