package tv.own.owntv.mobile.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.ChannelLogoImage
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageClickable
import tv.own.owntv.mobile.ui.stage.stageText

/** The top of RbzTV's Home: the channel watched last, what is on it, and one large button that plays it. */
@Composable
internal fun LastChannelCard(channel: ChannelEntity, now: XtEpgEntry?, nowMs: Long, onPlay: () -> Unit, onMenu: () -> Unit) {
    val accent = stageAccent
    val interaction = remember { MutableInteractionSource() }
    val name = remember(channel.name) { ProviderTags.parse(channel.name).name }
    Column(
        Modifier
            .padding(horizontal = 18.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(accent.accent)
            .stageClickable(interaction, onPlay, onMenu)
            .padding(20.dp),
    ) {
        Text(stringResource(R.string.rbz_last_channel), style = stageText(14f, 700), color = accent.onAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            name, style = stageText(25f, 800, lineHeight = 1.2f), color = accent.onAccent,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
        )
        if (now != null && now.stopMs > nowMs) {
            Text(
                now.title + stringResource(R.string.content_epg_bits_separator) + timeLeftText((now.stopMs - nowMs + 59_999) / 60_000),
                style = stageText(14.5f, 500), color = accent.onAccent,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
            )
        }
        // Reversed out of the card, so it is the one thing to press. The whole card plays too.
        Row(
            Modifier
                .padding(top = 16.dp)
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(accent.onAccent),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageIcon(MobileIcons.PlayArrow, 20.dp, accent.accent)
            Text(stringResource(R.string.rbz_watch), style = stageText(17f, 800), color = accent.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "My channels": the first favourites (or, with none, the channels watched lately) as large tiles, three to a row. */
@Composable
internal fun ChannelGrid(channels: List<ChannelEntity>, onOpen: (ChannelEntity) -> Unit, onMenu: (ChannelEntity) -> Unit) {
    val palette = LocalStagePalette.current
    Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        channels.chunked(COLUMNS).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                line.forEach { channel ->
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(palette.cardSolid)
                            .stageClickable(interaction, { onOpen(channel) }, { onMenu(channel) })
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(64.dp, 40.dp), contentAlignment = Alignment.Center) {
                            ChannelLogoImage(
                                url = channel.displayLogoUrl,
                                modifier = Modifier.fillMaxSize(),
                                plateOn = palette.cardSolid,
                                fallback = { StageIcon(MobileIcons.LiveTv, 26.dp, stageAccent.accent) },
                            )
                        }
                        Text(
                            remember(channel.name) { ProviderTags.parse(channel.name).name },
                            style = stageText(13f, 600), color = palette.text, textAlign = TextAlign.Center,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // A short last line keeps the tiles' width.
                repeat(COLUMNS - line.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

private const val COLUMNS = 3

/** Two lines of tiles. */
internal const val HOME_CHANNELS = 6
