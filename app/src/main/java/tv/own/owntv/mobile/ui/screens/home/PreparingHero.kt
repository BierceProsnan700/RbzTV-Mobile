package tv.own.owntv.mobile.ui.screens.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.playlist.PreparingLibrary
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageRadii
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * In Now Trending's place while the playlists are read and it is built: posters that have already arrived,
 * drifting by, and how many playlists are in. It leaves by itself when Now Trending is there.
 */
@Composable
internal fun PreparingHero(state: PreparingLibrary, modifier: Modifier = Modifier) {
    val palette = LocalStagePalette.current
    Column(modifier.fillMaxWidth()) {
        Crossfade(state.posters, label = "posters") { posters ->
            if (posters.isNotEmpty()) DriftingPosters(posters)
        }
        Column(Modifier.padding(horizontal = 18.dp)) {
            if (state.posters.isNotEmpty()) Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.rbz_preparing_library), style = stageText(18f, 800), color = palette.text)
            Text(
                if (state.ready < state.total) pluralStringResource(R.plurals.rbz_preparing_playlists, state.total, state.ready, state.total)
                else stringResource(R.string.rbz_preparing_trending),
                style = stageText(13f, 500),
                color = palette.muted,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            val bar = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
            // Before the first playlist is in, and while Now Trending is built, there is no share to show.
            if (state.ready in 1 until state.total) {
                LinearProgressIndicator({ state.ready.toFloat() / state.total }, bar, stageAccent.accent, palette.text.copy(alpha = 0.12f))
            } else {
                LinearProgressIndicator(bar, stageAccent.accent, palette.text.copy(alpha = 0.12f))
            }
        }
    }
}

@Composable
private fun DriftingPosters(posters: List<String>) {
    val palette = LocalStagePalette.current
    val list = rememberLazyListState()
    val speed = with(LocalDensity.current) { DP_PER_SECOND.dp.toPx() }
    LaunchedEffect(posters) {
        // Animations switched off on the phone: the posters stand still.
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            list.scrollBy(speed * (now - last) / 1_000_000_000f)
            last = now
        }
    }
    LazyRow(
        state = list,
        userScrollEnabled = false,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 18.dp),
        // Decoration: a reader has the lines below.
        modifier = Modifier.clearAndSetSemantics { },
    ) {
        items(Int.MAX_VALUE) { index ->
            Box(
                Modifier.width(132.dp).height(198.dp)
                    .clip(RoundedCornerShape(StageRadii.Poster))
                    .background(palette.text.copy(alpha = 0.08f)),
            ) {
                AsyncImage(posters[index % posters.size], null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
    }
}

private const val DP_PER_SECOND = 26
