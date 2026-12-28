package tv.own.owntv.mobile.ui.screens.sports

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.sports.FollowedTeam
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.MatchNotifications
import tv.own.owntv.core.sports.SportsConfig
import tv.own.owntv.core.sports.WatchOption
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.sports.GuideFact
import tv.own.owntv.mobile.ui.components.ChannelLogoImage
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.components.shownLogoUrl
import tv.own.owntv.mobile.ui.screens.live.channelTitle
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageProgress
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageTag
import tv.own.owntv.mobile.ui.stage.StageTool
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageText

/** Sports whose score is a line (sets, innings), not one number a side. */
private val LINE_SCORE_SPORTS = setOf(Sport.TENNIS, Sport.CRICKET, Sport.GOLF, Sport.RACING)

/**
 * `.pmc`: a match card — league line and LIVE · minute or kick-off on top, both sides with crest
 * and score, then the channel it is on ([on]) or the venue, and Watch ([onWatch]), a Reminder tag or the
 * followed star. A tap opens the match page; a long press follows or reminds.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MatchCard(
    m: Match,
    featured: Boolean,
    config: SportsConfig,
    reminded: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    on: WatchOption? = null,
    onWatch: (() -> Unit)? = null,
) {
    val palette = LocalStagePalette.current
    val haptics = LocalHapticFeedback.current
    val locale = LocalConfiguration.current.locales[0]
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .width(if (featured) 300.dp else 220.dp)
            .height(150.dp)
            .clip(shape)
            .background(palette.ink.copy(alpha = 0.06f))
            .combinedClickable(onClick = onClick, onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() })
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        val sep = stringResource(R.string.content_epg_bits_separator)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val day = if (m.isLive) null else dayOf(m.startMs, locale)
            Text(
                listOfNotNull(leagueName(m), m.subtitle?.takeIf { featured }, day).joinToString(sep),
                style = stageText(11.5f, 600), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (m.isLive) LiveMark(stringResource(R.string.player_live) + sep + clockText(m))
            else Text(
                if (m.off || m.state == MatchState.POST) m.statusText else timeText(m.startMs),
                style = stageText(12f, 800), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (featured && m.sport !in LINE_SCORE_SPORTS) FeaturedScore(m, config.spoilerFree) else Sides(m, config.spoilerFree)
        Spacer(Modifier.weight(1f))
        val followed = m.competitors.any { c -> config.teams.any { it.sport == m.sport && it.id == c.team.id } }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(on?.let { channelTitle(it.channel.name) } ?: m.venue.orEmpty(), style = stageText(11.5f, if (on != null) 700 else 500), color = if (on != null) palette.body else palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (onWatch != null) WatchPill(onWatch)
            else if (reminded) StageTag(stringResource(R.string.sports_reminder_set))
            else if (followed) StageIcon(MobileIcons.Star, 14.dp, TierPick)
        }
    }
}

/** "▶ Watch" on a match: straight to its channel, on the best source. */
@Composable
internal fun WatchPill(onClick: () -> Unit) {
    val accent = stageAccent
    Row(
        Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(accent.accent).clickable(onClick = onClick).padding(start = 8.dp, end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StageIcon(MobileIcons.PlayArrow, 15.dp, accent.onAccent)
        Text(stringResource(R.string.content_key_watch), style = stageText(12f, 800), color = accent.onAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The size of a card in "Sport on your channels", whether it holds a match or a programme. */
private val GuideCardWidth = 250.dp
private val GuideCardHeight = 164.dp

/**
 * A programme of "Sport on your channels" as a card, opening its channel. A match shows both sides with
 * their crests, and the score and clock when ESPN has it being played ([fact]); a repeat shows the final
 * score and the day it was played, when that match was found.
 * Any other programme shows its title. [onDetails] opens the page of a match ESPN has.
 */
@Composable
internal fun GuideCard(row: OnNowRow, fact: GuideFact?, now: Long, spoiler: Boolean, onDetails: (() -> Unit)? = null, onClick: () -> Unit) {
    val palette = LocalStagePalette.current
    val item = row.item
    val channel = row.channel
    val sep = stringResource(R.string.content_epg_bits_separator)
    val match = fact?.match
    Column(
        Modifier
            .width(GuideCardWidth)
            .height(GuideCardHeight)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.ink.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                // A competition's name says too little where the sport is not one of the usual: "Boxe · ESPN KnockOut".
                listOfNotNull(
                    (fact?.confirmed?.let { sportLabel(it) } ?: row.kind?.let { sportKindLabel(it) } ?: guideSportLabel(row.sport))
                        .takeIf { row.heading == null || row.kind?.sport == GuideSport.COMBAT || row.kind?.sport == GuideSport.OTHER },
                    row.heading,
                ).joinToString(sep),
                style = stageText(11.5f, 600), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            when {
                match?.isLive == true -> LiveMark(stringResource(R.string.player_live) + sep + clockText(match))
                match?.state == MatchState.POST -> Text(match.statusText, style = stageText(12f, 800), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                item.startMs > now -> Text(timeText(item.startMs), style = stageText(12f, 800), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                fact?.played != null -> Text(
                    stringResource(R.string.rbz_repeat) + sep + dateText(fact.played.startMs),
                    style = stageText(12f, 600), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                else -> Text((if (fact?.repeat == true) stringResource(R.string.rbz_repeat) + sep else "") + stringResource(R.string.sports_until, timeText(item.stopMs)), style = stageText(12f, 600), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val pair = row.pair
        if (pair == null) {
            Spacer(Modifier.height(9.dp))
            Text(item.title, style = stageText(15f, 700, lineHeight = 1.3f), color = palette.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
        } else {
            listOf(pair.left to fact?.left, pair.right to fact?.right).forEach { (name, team) ->
                Spacer(Modifier.height(7.dp))
                val scored = match ?: fact?.played
                val side = scored?.competitors?.firstOrNull { it.team === team || (it.team.id.isNotEmpty() && it.team.id == team?.id) }
                val lost = side?.winner == false
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (row.sport == GuideSport.COMBAT) FighterFaceMark(name, 28) else Crest(team ?: Team(id = "", name = name), 28, fact?.sport)
                    Text(name, style = stageText(14.5f, 700), color = if (lost) palette.muted else palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (scored != null && side != null && scored.state != MatchState.PRE) {
                        Text(if (spoiler) "–" else scoreText(scored.sport, side.score), style = stageText(18f, 800), color = if (lost) palette.muted else palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp, 22.dp).clip(RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                ChannelLogoImage(url = channel.shownLogoUrl, orUrl = channel.logoUrl, modifier = Modifier.fillMaxSize(), plateOn = palette.page, fallback = { StageIcon(MobileIcons.LiveTv, 14.dp, palette.dim) })
            }
            Text(channelTitle(channel.name), style = stageText(12f, 600), color = palette.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            // The match's own page: statistics, line-ups, table.
            if (onDetails != null) Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = stringResource(R.string.rbz_details), onClick = onDetails),
                contentAlignment = Alignment.Center,
            ) { StageIcon(MobileIcons.Info, 18.dp, palette.muted) }
        }
        val span = (item.stopMs - item.startMs).coerceAtLeast(1)
        StageProgress(((now - item.startMs).toFloat() / span).coerceIn(0f, 1f), Modifier.padding(top = 7.dp).fillMaxWidth(), thin = true)
    }
}

/** "20 de dez.": the day a repeat was played. */
@Composable
private fun dateText(ms: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM")
    return java.time.format.DateTimeFormatter.ofPattern(pattern, locale).format(java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()))
}

/** Two sides, each a crest, the name and the score; the losing side muted. Racing and cards: the title. */
@Composable
private fun Sides(m: Match, spoiler: Boolean) {
    val palette = LocalStagePalette.current
    if (m.competitors.size < 2) {
        Spacer(Modifier.height(8.dp))
        Text(m.title, style = stageText(14f, 700), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        m.subtitle?.let { Text(it, style = stageText(12.5f, 600), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        return
    }
    listOfNotNull(m.home, m.away).forEach { c ->
        Spacer(Modifier.height(7.dp))
        val lost = c.winner == false
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Crest(c.team, 26, m.sport)
            Text(teamLabel(c.team), style = stageText(14f, 700), color = if (lost) palette.muted else palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (m.state != MatchState.PRE && !m.off) {
                val s = if (spoiler) "–" else scoreText(m.sport, c.score)
                Text(s, style = stageText(if (s.length > 2) 14f else 17f, 800), color = if (lost) palette.muted else palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The featured card's middle: crest and name each side, the big score in between. */
@Composable
private fun FeaturedScore(m: Match, spoiler: Boolean) {
    val palette = LocalStagePalette.current
    val home = m.home
    val away = m.away
    if (home == null || away == null) { Sides(m, spoiler); return }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Crest(home.team, 38, m.sport)
            Text(teamLabel(home.team), style = stageText(12.5f, 700), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val score = when {
            m.state == MatchState.PRE -> timeText(m.startMs)
            spoiler -> "– : –"
            else -> "${scoreText(m.sport, home.score)} – ${scoreText(m.sport, away.score)}"
        }
        Text(score, style = stageText(28f, 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Crest(away.team, 38, m.sport)
            Text(teamLabel(away.team), style = stageText(12.5f, 700), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Long press on a match: each side — its name opens its team page (where it has one), Follow on the right
 * follows it or stops — and "Remind me" for a match still to come.
 */
@Composable
internal fun FollowRemindSheet(
    match: Match,
    config: SportsConfig,
    channels: List<WatchOption>,
    onFollow: (FollowedTeam) -> Unit,
    onRemind: () -> Unit,
    onOpenTeam: (TeamRef) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalStagePalette.current
    MobileBottomSheet(onDismissRequest = onDismiss) {
        StageSheetHeader(
            MatchNotifications.pair(context, match),
            subtitle = leagueName(match) + stringResource(R.string.content_epg_bits_separator) + kickOffText(match.startMs),
        )
        match.competitors.forEach { c ->
            val team = FollowedTeam(match.sport, c.team.id, c.team.name, c.team.abbreviation, tv.own.owntv.core.sports.model.League.keyOf(match.sport, match.leagueSlug))
            val following = config.teams.any { it.key == team.key }
            val ref = teamRefOf(match, c.team)
            Row(Modifier.fillMaxWidth().height(52.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp))
                        .then(if (ref != null) Modifier.clickable { onDismiss(); onOpenTeam(ref) } else Modifier)
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Crest(c.team, 26, match.sport)
                    Text(c.team.name, style = stageText(14.5f, 600), color = palette.item, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (ref != null) StageIcon(MobileIcons.KeyboardArrowRight, 16.dp, stageAccent.accent)
                }
                StageTool(
                    onClick = { onFollow(team); onDismiss() },
                    label = stringResource(if (following) R.string.sports_following else R.string.sports_follow),
                    icon = if (following) MobileIcons.Star else MobileIcons.StarBorder,
                    on = following,
                )
            }
        }
        // Without a found channel the phone still reminds: a notification at the lead time.
        if (match.state == MatchState.PRE && match.startMs > System.currentTimeMillis()) {
            StageMenuItem(
                label = stringResource(R.string.content_remind_me),
                icon = MobileIcons.Bell,
                value = channels.firstOrNull()?.channel?.let { channelTitle(it.name) },
                onClick = { onRemind(); onDismiss() },
            )
        }
        Box(Modifier.size(1.dp))
    }
}
