package tv.own.owntv.mobile.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import tv.own.owntv.mobile.ui.components.shownLogoUrl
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

/**
 * The channel watched last: its logo, what is on it, and a round play button. The whole card plays. [quiet]
 * puts it on the plain card, for when the cover above already has the one filled button of the screen.
 */
@Composable
internal fun LastChannelCard(channel: ChannelEntity, now: XtEpgEntry?, nowMs: Long, quiet: Boolean, onPlay: () -> Unit, onMenu: () -> Unit) {
    val accent = stageAccent
    val palette = LocalStagePalette.current
    val ground = if (quiet) palette.cardSolid else accent.accent
    val ink = if (quiet) palette.text else accent.onAccent
    val soft = if (quiet) palette.muted else accent.onAccent
    val tile = if (quiet) palette.page else accent.onAccent
    val interaction = remember { MutableInteractionSource() }
    val name = remember(channel.name) { ProviderTags.parse(channel.name).name }
    Row(
        Modifier
            .padding(horizontal = 18.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(ground)
            .stageClickable(interaction, onPlay, onMenu)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(60.dp).clip(RoundedCornerShape(16.dp)).background(tile).padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            ChannelLogoImage(
                url = channel.shownLogoUrl,
                orUrl = channel.logoUrl,
                modifier = Modifier.fillMaxSize().clip(LogoShape),
                plateOn = tile,
                fallback = { Text(initialsOf(name), style = stageText(15f, 800), color = accent.accent, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.rbz_last_channel), style = stageText(12.5f, 700), color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(name, style = stageText(21f, 800, lineHeight = 1.15f), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (now != null && now.stopMs > nowMs) {
                Text(
                    now.title + stringResource(R.string.content_epg_bits_separator) + durationText((now.stopMs - nowMs + 59_999) / 60_000),
                    style = stageText(13f, 600), color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(Modifier.size(54.dp).clip(CircleShape).background(if (quiet) accent.accent else accent.onAccent), contentAlignment = Alignment.Center) {
            StageIcon(MobileIcons.PlayArrow, 26.dp, if (quiet) accent.onAccent else accent.accent)
        }
    }
}

/** What stands for a channel without a logo: a short name whole ("ESPN"), else the first letters of two words. */
internal fun initialsOf(name: String): String {
    val words = name.split(' ', '-', '_', '.').filter { it.isNotBlank() }
    val first = words.firstOrNull() ?: return ""
    if (first.length <= 4) return first.uppercase()
    return words.take(2).joinToString("") { it.take(1) }.uppercase()
}

/** "My channels": the first favourites (or, with none, the channels watched lately) as large tiles, three to a row. While there is room, the last tile adds one. */
@Composable
internal fun ChannelGrid(channels: List<ChannelEntity>, onOpen: (ChannelEntity) -> Unit, onMenu: (ChannelEntity) -> Unit, onAdd: () -> Unit) {
    val palette = LocalStagePalette.current
    // Null is the adding tile.
    val tiles: List<ChannelEntity?> = if (channels.size < HOME_CHANNELS) channels + null else channels
    Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(COLUMNS).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                line.forEach { channel ->
                    if (channel == null) {
                        AddTile(onAdd, Modifier.weight(1f))
                        return@forEach
                    }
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
                                url = channel.shownLogoUrl,
                                orUrl = channel.logoUrl,
                                modifier = Modifier.fillMaxSize().clip(LogoShape),
                                plateOn = palette.cardSolid,
                                fallback = {
                                    Text(
                                        initialsOf(ProviderTags.parse(channel.name).name), style = stageText(19f, 800),
                                        color = stageAccent.accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                },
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

/** The same size as a channel's tile, outlined: what is missing, not one more channel. */
@Composable
private fun AddTile(onAdd: () -> Unit, modifier: Modifier) {
    val accent = stageAccent.accent
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .border(1.5.dp, accent.copy(alpha = 0.45f), shape)
            .stageClickable(interaction, onAdd, null)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(64.dp, 40.dp), contentAlignment = Alignment.Center) { StageIcon(MobileIcons.Add, 26.dp, accent) }
        Text(stringResource(R.string.rbz_add_channel), style = stageText(13f, 700), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Some logos come on their own white tile: its corners follow the app's. */
private val LogoShape = RoundedCornerShape(8.dp)

private const val COLUMNS = 3

/** Two lines of tiles. */
internal const val HOME_CHANNELS = 6
