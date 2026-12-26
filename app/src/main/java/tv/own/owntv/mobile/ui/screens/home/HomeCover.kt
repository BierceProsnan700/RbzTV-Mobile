package tv.own.owntv.mobile.ui.screens.home

import tv.own.owntv.mobile.series.AiredOrders
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.home.HeroItem
import tv.own.owntv.core.home.homeKey
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.screens.live.channelTitle
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageStill
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageClickable
import tv.own.owntv.mobile.ui.stage.stageText

/** The best wide picture for a film or show left half-watched; null for a channel, or with none at all. */
internal fun heroPicture(item: HeroItem, backdrops: Map<String, String>): String? = when (item) {
    is HeroItem.MovieHero -> backdrops[item.homeKey] ?: item.movie.backdropUrl?.takeIf { it.isNotBlank() } ?: item.movie.posterUrl
    is HeroItem.SeriesHero -> backdrops[item.homeKey] ?: item.series.backdropUrl?.takeIf { it.isNotBlank() } ?: item.series.posterUrl
    is HeroItem.LiveHero -> null
}?.takeIf { it.isNotBlank() }

internal val HeroItem.shownTitle: String
    get() = when (this) {
        is HeroItem.MovieHero -> item.title
        is HeroItem.SeriesHero -> series.name
        is HeroItem.LiveHero -> channelTitle(channel.name)
    }

private val HeroItem.watchedFraction: Float?
    get() = durationMs.takeIf { it > 0 && positionMs > 0 }?.let { (positionMs.toFloat() / it).coerceIn(0f, 1f) }

/**
 * The top of Home while something is half-watched: its title, how far in, and one large button that goes on
 * with it. The picture is the page's, drawn by the shell behind the header (see HomeChrome); the page colour
 * rises under the words so they read on any picture, and is gone again at the end, where the picture is too:
 * neither leaves an edge. [onBottom] is where that is, from the top of the screen.
 */
@Composable
internal fun WatchingCover(item: HeroItem, onPlay: () -> Unit, onDetails: () -> Unit, onMenu: () -> Unit, onBottom: (Dp) -> Unit) {
    val palette = LocalStagePalette.current
    val density = LocalDensity.current
    val interaction = remember { MutableInteractionSource() }
    val separator = stringResource(R.string.content_epg_bits_separator)
    val episode = (item as? HeroItem.SeriesHero)?.let { AiredOrders.shown(it.episode) }?.let {
        stringResource(R.string.content_season_episode, it.seasonNumber, it.episodeNumber)
    }
    // Placed from the top of the screen, whatever the status bar and the header take.
    val above = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HEADER_ROOM
    Column(
        Modifier
            .padding(top = (COVER_WORDS_TOP - above).coerceAtLeast(0.dp))
            .fillMaxWidth()
            .onGloballyPositioned { at -> onBottom(with(density) { (at.positionInWindow().y + at.size.height).toDp() }) }
            .background(
                Brush.verticalGradient(
                    0f to palette.page.copy(alpha = 0f), 0.4f to palette.page.copy(alpha = 0.72f),
                    0.75f to palette.page.copy(alpha = 0.6f), 1f to palette.page.copy(alpha = 0f),
                ),
            )
            .stageClickable(interaction, onDetails, onMenu)
            .padding(start = 18.dp, end = 18.dp, top = 40.dp, bottom = 10.dp),
    ) {
        Text(
            stringResource(R.string.home_row_keep_watching) + episode?.let { separator + it }.orEmpty(),
            style = stageText(13f, 700), color = palette.body, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            item.shownTitle, style = stageText(25f, 800, lineHeight = 1.15f), color = palette.text,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
        )
        item.watchedFraction?.let { WatchedBar(it, Modifier.padding(top = 12.dp)) }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StageButton(
                onClick = onPlay,
                text = stringResource(R.string.common_resume),
                trailing = item.minutesLeft?.let { durationText(it) },
                icon = MobileIcons.PlayArrow,
                style = StageButtonStyle.PRIMARY,
                modifier = Modifier.weight(1f).height(52.dp),
            )
            StageButton(
                onClick = onDetails,
                icon = MobileIcons.Info,
                // Solid: over a picture the usual glass is lost.
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(palette.cardSolid),
            )
        }
    }
}

private val HeroItem.minutesLeft: Long?
    get() = if (durationMs > 0 && positionMs > 0) ((durationMs - positionMs).coerceAtLeast(0L) + 59_999L) / 60_000L else null

/** Keep watching with one title in it: the picture, the whole title, how far in and what is left. */
@Composable
internal fun WatchingCard(item: HeroItem, picture: String?, nowMs: Long, onPlay: () -> Unit, onMenu: () -> Unit) {
    val palette = LocalStagePalette.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .padding(horizontal = 18.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(palette.cardSolid)
            .stageClickable(interaction, onPlay, onMenu)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StageStill(imageUrl = picture, modifier = Modifier.width(124.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.shownTitle, style = stageText(14.5f, 700, lineHeight = 1.25f), color = palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.watchedFraction?.let { WatchedBar(it) }
            keepWatchingLine(item, nowMs)?.let {
                Text(it, style = stageText(12.5f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** How far in: the accent over a quiet track. */
@Composable
private fun WatchedBar(fraction: Float, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(2.dp)
    Box(modifier.fillMaxWidth().height(4.dp).clip(shape).background(LocalStagePalette.current.ink.copy(alpha = 0.18f))) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(stageAccent.accent))
    }
}

/** How tall the cover's picture is, from the top of the screen. */
internal val COVER_HEIGHT = 452.dp

/** Below this (a phone held sideways) the film stays a card in Keep watching. */
internal const val COVER_MIN_HEIGHT = 600

private val COVER_WORDS_TOP = 216.dp

/** The header and the list's own top gap. */
private val HEADER_ROOM = 76.dp
