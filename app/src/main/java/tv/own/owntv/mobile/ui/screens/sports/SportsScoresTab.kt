package tv.own.owntv.mobile.ui.screens.sports

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.sports.CalendarStatus
import tv.own.owntv.core.sports.MatchNotifications
import tv.own.owntv.core.sports.SportsCatalog
import tv.own.owntv.core.sports.WatchOption
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.screens.live.channelTitle
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageTool
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageText
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

/** Cards in "Sport on your channels": enough to discover what is on, few enough to look up. */
private const val ON_NOW_CARDS = 12

/** Leagues whose calendars are read on a quiet day: each is a request or two. */
private const val NEXT_LEAGUES = 20

/** The days of the strip, around today. */
private const val DAYS_BACK = 7
private const val DAYS_AHEAD = 14

/**
 * The Scores tab: the day, the followed team's match, then the day's matches in lists that open and close
 * (live, each league, finished) and *Sport on your channels* from the guide. A tap opens the match; a long
 * press follows, reminds or opens a team page. Today comes from the board, kept live; another day from
 * the Calendar's months.
 */
@Composable
internal fun ScoresTab(
    vm: SportsViewModel,
    filter: ChipFilter,
    frameOf: (counts: Map<String, Int>, tools: (@Composable () -> Unit)?) -> SportsFrame,
    onOpenMatch: (Match) -> Unit,
    onOpenTeam: (TeamRef) -> Unit,
    onPlayChannel: (Long) -> Unit,
) {
    val state by vm.hub.collectAsStateWithLifecycle()
    val config = filter.config
    val now = System.currentTimeMillis()
    val today = LocalDate.now()
    val day = vm.scoresDay.collectAsStateWithLifecycle().value ?: today
    val isToday = day == today
    var menuFor by remember { mutableStateOf<Match?>(null) }
    // The sheet's Remind me names a channel when Find channels already found one for that match.
    var menuChannels by remember { mutableStateOf<List<WatchOption>>(emptyList()) }
    LaunchedEffect(menuFor) { menuChannels = menuFor?.let { vm.channelsFound(it) }.orEmpty() }
    val revealed = remember { mutableStateListOf<String>() }

    // --- The day's matches ---
    val followedKeys = remember(filter) { filter.followed.mapTo(HashSet()) { it.key } }
    LaunchedEffect(followedKeys, day) { vm.showScoresDay(followedKeys, day.takeIf { !isToday }) }
    DisposableEffect(Unit) { onDispose { vm.showScoresDay(emptySet(), null) } }
    val month = vm.scoresMonth.collectAsStateWithLifecycle().value?.takeIf { it.month == YearMonth.from(day) }
    // ESPN's tennis and golf feeds list a whole tournament; "today" is what is live or starts today.
    val ofDay = if (isToday) state.board.today.values.flatten().distinctBy { it.key }.filter { it.isLive || isToday(it.startMs) }
    else month?.days?.get(day).orEmpty()
    val passing = ofDay.filter(filter::passes)

    // The guide reaches a day or two ahead: before and beyond that no channel is known.
    val canHaveChannel = state.hasPlaylist && (isToday || day == today.plusDays(1))
    val onlyWithChannel = vm.withChannel.collectAsStateWithLifecycle().value && canHaveChannel

    // A quiet day: the next matches of the followed leagues instead of an empty page.
    val quiet = isToday && passing.none { it.isLive || it.state == MatchState.PRE } && !state.rebuilding
    LaunchedEffect(quiet, config.leagues) { vm.showNext(if (quiet) config.leagues.take(NEXT_LEAGUES).toSet() else emptySet()) }
    DisposableEffect(Unit) { onDispose { vm.showNext(emptySet()) } }
    val next = if (!quiet) emptyList() else vm.nextMatches.collectAsStateWithLifecycle().value.orEmpty().filter(filter::passes).take(12)

    val askedOfDay = passing.filter { canHaveChannel && (it.isLive || it.state == MatchState.PRE) }
        .sortedWith(compareBy({ !it.isLive }, { !filter.isMine(it) }, { it.startMs }))
    val asked = askedOfDay + next
    LaunchedEffect(asked.map { it.key }, onlyWithChannel) { vm.showWhere(asked, if (onlyWithChannel) SportsViewModel.WHERE_ALL else asked.size.coerceAtMost(24)) }
    DisposableEffect(Unit) { onDispose { vm.showWhere(emptyList()) } }
    val where by vm.where.collectAsStateWithLifecycle()
    fun onOf(m: Match): WatchOption? = MatchChannels.certain(where[m.key].orEmpty())
    fun watch(m: Match): (() -> Unit)? {
        val on = onOf(m) ?: return null
        if (!MatchChannels.canWatch(m, now)) return null
        return { vm.playedFrom(m, where[m.key].orEmpty(), on.channel); onPlayChannel(on.channel.id) }
    }

    val matches = if (onlyWithChannel) passing.filter { onOf(it) != null } else passing
    val scores = remember(matches, filter) { ScoreGroups.of(matches, orderOf(config), filter::isMine) }
    val searching = onlyWithChannel && askedOfDay.any { it.key !in where }

    // --- Sport on your channels, today only ---
    val onNow = remember(state.onNow, filter, isToday) { if (isToday) GuideSports.rows(state.onNow, now, ON_NOW_CARDS, filter::passesGuide) else emptyList() }
    LaunchedEffect(onNow) { vm.showGuide(onNow) }
    DisposableEffect(Unit) { onDispose { vm.showGuide(emptyList()) } }
    val facts by vm.guideFacts.collectAsStateWithLifecycle()

    val context = LocalContext.current
    fun reminded(m: Match) = SportsViewModel.reminderKey(m.startMs, MatchNotifications.pair(context, m)) in state.reminders
    fun hidden(m: Match) = config.spoilerFree && m.state != MatchState.PRE && m.key !in revealed
    val touched by vm.scoreGroups.collectAsStateWithLifecycle()
    val opened = remember(scores) { ScoreGroups.openAtFirst(scores.groups) }
    // Lists shown whole, for this day only.
    val whole = remember(day) { mutableStateListOf<String>() }

    val counts = remember(ofDay) { ofDay.groupingBy { it.feed }.eachCount() }
    val frame = frameOf(counts, if (!canHaveChannel) null else {
        { StageTool(onClick = { vm.setWithChannel(!onlyWithChannel) }, label = stringResource(R.string.rbz_with_channel), icon = MobileIcons.LiveTv, on = onlyWithChannel) }
    })

    SportsTabPage(
        frame,
        subtitle = {
            Column {
                HubSubtitle(passing, day)
                if (state.board.paused) {
                    Text(stringResource(R.string.sports_paused), style = stageText(12.5f, 600), color = LocalStagePalette.current.warn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        top = { DayStrip(day, today, onDay = vm::setScoresDay) },
    ) {
        val loading = !isToday && followedKeys.isNotEmpty() && (month == null || month.status == CalendarStatus.Loading)
        val note: Int? = when {
            !scores.isEmpty -> null
            searching -> R.string.sports_finding_channels
            onlyWithChannel && passing.isNotEmpty() -> R.string.rbz_none_with_channel
            isToday -> when {
                next.isNotEmpty() || onNow.isNotEmpty() || state.rebuilding -> null
                state.board.failing.isNotEmpty() && state.board.today.isEmpty() -> R.string.sports_empty_unreachable
                else -> R.string.sports_empty_nothing
            }
            loading -> R.string.rbz_loading_day
            month?.status == CalendarStatus.Failed -> R.string.sports_empty_unreachable
            else -> R.string.sports_nothing_on_day
        }
        if (note != null) item(key = "empty") {
            Text(
                stringResource(note), style = stageText(14f, 600), color = LocalStagePalette.current.muted,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
            )
        }

        scores.mine?.let { m ->
            item(key = "mine") {
                MyTeamCard(m, hidden(m), reminded(m), on = onOf(m), onWatch = watch(m), onOpen = { onOpenMatch(m) }, onHold = { menuFor = m }, onReveal = { revealed.add(m.key) }, onBell = { vm.remindFound(m) })
            }
        }

        scores.groups.forEach { g ->
            val open = touched[g.key] ?: (g.key in opened)
            item(key = "g:" + g.key) { GroupHead(g, open, Modifier.animateItem()) { vm.setGroupOpen(g.key, !open) } }
            if (!open) return@forEach
            val rows = ScoreGroups.shown(g, g.key in whole)
            val more = g.matches.size - rows.size
            itemsIndexed(rows, key = { _, m -> "m:" + m.key }) { i, m ->
                ScoreRow(
                    m, league = g.kind != ScoreGroup.Kind.LEAGUE, mine = filter.isMine(m), hidden = hidden(m), reminded = reminded(m), on = onOf(m),
                    onWatch = watch(m), last = more == 0 && i == rows.lastIndex,
                    onClick = { if (hidden(m) && m.state == MatchState.POST) revealed.add(m.key) else onOpenMatch(m) },
                    onHold = { menuFor = m }, onBell = { vm.remindFound(m) }, modifier = Modifier.animateItem(),
                )
            }
            if (more > 0) item(key = "more:" + g.key) { MoreRow(more, Modifier.animateItem()) { whole.add(g.key) } }
        }

        val cards = GuideSports.oncePerMatch(onNow, facts)
        if (cards.isNotEmpty()) {
            item(key = "onNowHead") { RowHeader(stringResource(R.string.sports_on_channels_now_mobile)) }
            item(key = "onNow") {
                LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(cards, key = { "on-" + it.channel.id }) { row ->
                        val fact = facts[row.item.title]
                        GuideCard(row, fact, now, config.spoilerFree, onDetails = (fact?.match ?: fact?.played)?.let { m -> { onOpenMatch(m) } }) { onPlayChannel(row.channel.id) }
                    }
                }
            }
        }

        if (next.isNotEmpty()) {
            item(key = "nextHead") { RowHeader(stringResource(R.string.rbz_next_matches)) }
            itemsIndexed(next, key = { _, m -> "next:" + m.key }) { i, m ->
                ScoreRow(
                    m, league = true, mine = filter.isMine(m), hidden = false, reminded = reminded(m), on = onOf(m), onWatch = watch(m),
                    first = i == 0, last = i == next.lastIndex, onClick = { onOpenMatch(m) }, onHold = { menuFor = m }, onBell = { vm.remindFound(m) },
                )
            }
        }
    }

    menuFor?.let { m ->
        FollowRemindSheet(
            match = m, config = config, channels = menuChannels,
            onFollow = { vm.toggleTeam(it) },
            onRemind = { vm.remind(m, menuChannels) },
            onOpenTeam = onOpenTeam,
            onDismiss = { menuFor = null },
        )
    }
}

/** "Yesterday", "Today", "Tomorrow", or null for any other day. */
@Composable
private fun dayName(day: LocalDate): String? = when (day) {
    LocalDate.now() -> stringResource(R.string.content_epg_today)
    LocalDate.now().minusDays(1) -> stringResource(R.string.content_epg_yesterday)
    LocalDate.now().plusDays(1) -> stringResource(R.string.content_epg_tomorrow)
    else -> null
}

/** The days around today, the shown one on the accent; it opens with the shown day in view. */
@Composable
private fun DayStrip(day: LocalDate, today: LocalDate, onDay: (LocalDate) -> Unit) {
    val palette = LocalStagePalette.current
    val accent = stageAccent
    val locale = LocalConfiguration.current.locales[0]
    val days = remember(today) { (-DAYS_BACK..DAYS_AHEAD).map { today.plusDays(it.toLong()) } }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (days.indexOf(day) - 2).coerceAtLeast(0))
    LazyRow(Modifier.padding(top = 10.dp), state = list, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(days, key = { it.toEpochDay() }) { d ->
            val on = d == day
            val name = if (d == today) stringResource(R.string.content_epg_today) else d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).trimEnd('.').replaceFirstChar { it.uppercase(locale) }
            Column(
                Modifier.width(54.dp).clip(RoundedCornerShape(14.dp))
                    .then(if (on) Modifier.background(accent.accent) else Modifier)
                    .clickable(role = Role.Tab) { onDay(d) }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val color = if (on) accent.onAccent else if (d == today) accent.accent else palette.muted
                Text(name, style = stageText(11.5f, 700), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(d.dayOfMonth.toString(), style = stageText(17f, 800), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val GroupRadius = 18.dp

/** One slice of a list drawn as a single card: only its first and last slices are rounded. */
@Composable
private fun Modifier.groupSlice(first: Boolean, last: Boolean): Modifier {
    val top = if (first) GroupRadius else 0.dp
    val bottom = if (last) GroupRadius else 0.dp
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    return padding(horizontal = 14.dp).fillMaxWidth().clip(shape).background(LocalStagePalette.current.ink.copy(alpha = 0.05f))
}

@Composable
private fun Modifier.topLine(): Modifier {
    val line = LocalStagePalette.current.ink.copy(alpha = 0.06f)
    return drawBehind { drawRect(line, size = size.copy(height = 1.dp.toPx())) }
}

/** A list's heading: its mark, its name, how many matches and from when; a tap opens or closes it. */
@Composable
private fun GroupHead(g: ScoreGroup, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalStagePalette.current
    val sep = stringResource(R.string.content_epg_bits_separator)
    val league = g.feed?.let(SportsCatalog::league)
    val sport = g.matches.first().sport
    val live = g.kind == ScoreGroup.Kind.LIVE
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Row(
        modifier.padding(top = 10.dp).groupSlice(first = true, last = !open)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (open) collapse { onClick(); true } else expand { onClick(); true } }
            .heightIn(min = 58.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(Modifier.size(34.dp).background((if (live) SportsLive else palette.ink).copy(alpha = if (live) 0.18f else 0.07f), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
            when (g.kind) {
                ScoreGroup.Kind.LIVE -> LiveMark("")
                ScoreGroup.Kind.DONE -> StageIcon(MobileIcons.Check, 17.dp, palette.muted)
                ScoreGroup.Kind.LEAGUE -> Text(sportEmoji(sport), style = stageText(16f, 500), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                when (g.kind) {
                    ScoreGroup.Kind.LIVE -> stringResource(R.string.sports_live_now)
                    ScoreGroup.Kind.DONE -> stringResource(R.string.rbz_finished)
                    ScoreGroup.Kind.LEAGUE -> league?.let { leagueLabel(it) } ?: g.matches.first().leagueName
                },
                style = stageText(15f, 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val count = pluralStringResource(R.plurals.sports_hub_matches, g.matches.size, g.matches.size)
            val from = g.matches.filter { it.state == MatchState.PRE }.minOfOrNull { it.startMs }?.takeIf { g.kind == ScoreGroup.Kind.LEAGUE }?.let { stringResource(R.string.rbz_from_time, timeText(it)) }
            Text(listOfNotNull(count, from).joinToString(sep), style = stageText(12f, 600), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        StageIcon(MobileIcons.KeyboardArrowDown, 20.dp, palette.muted, Modifier.rotate(turn))
    }
}

/** The end of a long list: "Show 12 more". */
@Composable
private fun MoreRow(count: Int, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.groupSlice(first = false, last = true).topLine().clickable(role = Role.Button, onClick = onClick).heightIn(min = 46.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(pluralStringResource(R.plurals.rbz_show_more_matches, count, count), style = stageText(13f, 700), color = stageAccent.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A match in a list: the time (or the live minute, or its end), both sides one above the other with their
 * scores, the channel it is on, then Watch, or the bell of a match still to come.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScoreRow(
    m: Match,
    league: Boolean,
    mine: Boolean,
    hidden: Boolean,
    reminded: Boolean,
    on: WatchOption?,
    onWatch: (() -> Unit)?,
    last: Boolean,
    onClick: () -> Unit,
    onHold: () -> Unit,
    onBell: () -> Unit,
    modifier: Modifier = Modifier,
    first: Boolean = false,
) {
    val palette = LocalStagePalette.current
    val haptics = LocalHapticFeedback.current
    val sep = stringResource(R.string.content_epg_bits_separator)
    val locale = LocalConfiguration.current.locales[0]
    Row(
        modifier.groupSlice(first, last).topLine()
            .combinedClickable(onClick = onClick, onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onHold() })
            .padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.width(48.dp)) {
            when {
                m.isLive -> Text(clockText(m), style = stageText(13f, 800), color = SportsLive, maxLines = 2, overflow = TextOverflow.Ellipsis)
                m.state == MatchState.PRE && !m.off -> {
                    Text(timeText(m.startMs), style = stageText(13f, 800), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    dayOf(m.startMs, locale)?.let { Text(it, style = stageText(11f, 600), color = palette.dim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                else -> Text(m.statusText, style = stageText(12f, 700), color = palette.dim, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            val line = listOfNotNull(leagueName(m).takeIf { league }, on?.let { channelTitle(it.channel.name) }).joinToString(sep)
            val home = m.home
            val away = m.away
            if (home != null && away != null) {
                listOf(home, away).forEach { c ->
                    val lost = c.winner == false && !hidden
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Crest(c.team, 20, m.sport)
                        Text(teamLabel(c.team), style = stageText(14f, 700), color = if (lost) palette.muted else palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (m.state != MatchState.PRE && !m.off) Text(
                            if (hidden) "–" else scoreText(m.sport, c.score), style = stageText(15f, 800),
                            color = if (lost) palette.muted else palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Text(listOfNotNull(sessionLabel(m), m.title).joinToString(sep), style = stageText(14f, 700), color = palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (line.isNotEmpty() || mine) Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                if (mine) StageIcon(MobileIcons.Star, 12.dp, StarYellow)
                Text(line, style = stageText(11.5f, 600), color = if (on != null) palette.body else palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        when {
            onWatch != null -> RoundAction(MobileIcons.PlayArrow, stringResource(R.string.content_key_watch), filled = true, onClick = onWatch)
            m.state == MatchState.PRE && !m.off && !m.isLive -> RoundAction(MobileIcons.Bell, stringResource(R.string.content_remind_me), lit = reminded, onClick = onBell)
            else -> Unit
        }
    }
}

/** A row's one action: Watch on the accent, or the bell. */
@Composable
private fun RoundAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, filled: Boolean = false, lit: Boolean = false, onClick: () -> Unit) {
    val palette = LocalStagePalette.current
    val accent = stageAccent
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(if (filled) accent.accent else palette.controlFill)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { StageIcon(icon, 20.dp, if (filled) accent.onAccent else if (lit) accent.accent else palette.muted) }
}

/** The followed team's match of the day: live before the next one, and that before the last one played. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MyTeamCard(
    m: Match, hidden: Boolean, reminded: Boolean, on: WatchOption?, onWatch: (() -> Unit)?,
    onOpen: () -> Unit, onHold: () -> Unit, onReveal: () -> Unit, onBell: () -> Unit,
) {
    val palette = LocalStagePalette.current
    val haptics = LocalHapticFeedback.current
    val sep = stringResource(R.string.content_epg_bits_separator)
    Column(
        Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(stageAccent.accent.copy(alpha = 0.10f))
            .combinedClickable(onClick = { if (hidden) onReveal() else onOpen() }, onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onHold() })
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StageIcon(MobileIcons.Star, 14.dp, StarYellow)
            Text(
                listOfNotNull(leagueName(m), on?.let { channelTitle(it.channel.name) }).joinToString(sep),
                style = stageText(12f, 700), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (m.isLive) LiveMark(stringResource(R.string.player_live) + sep + clockText(m))
            else if (m.state != MatchState.PRE || m.off) Text(m.statusText, style = stageText(12f, 700), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val home = m.home
        val away = m.away
        if (home == null || away == null) {
            Text(m.title, style = stageText(17f, 800), color = palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 14.dp))
        } else Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            val score = when {
                m.state == MatchState.PRE || m.off -> timeText(m.startMs)
                hidden -> "– : –"
                else -> "${scoreText(m.sport, home.score)} – ${scoreText(m.sport, away.score)}"
            }
            Side(home.team, m.sport, Modifier.weight(1f))
            Text(score, style = stageText(if (score.length > 7) 20f else 32f, 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp))
            Side(away.team, m.sport, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onWatch != null) StageButton(onClick = onWatch, text = stringResource(R.string.content_key_watch), icon = MobileIcons.PlayArrow, style = StageButtonStyle.PRIMARY, modifier = Modifier.weight(1f))
            else if (m.state == MatchState.PRE && !m.off) {
                StageButton(onClick = onBell, text = stringResource(if (reminded) R.string.sports_reminder_set else R.string.content_remind_me), icon = MobileIcons.Bell, modifier = Modifier.weight(1f))
            }
            StageButton(onClick = onOpen, text = stringResource(R.string.rbz_details), modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Side(team: tv.own.owntv.core.sports.model.Team, sport: Sport, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Crest(team, 46, sport)
        Text(teamLabel(team), style = stageText(14f, 700), color = LocalStagePalette.current.text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** "**Today** · 6 live · 41 matches · Scores: ESPN" (no channel count — channels are found per match). */
@Composable
private fun HubSubtitle(matches: List<Match>, day: LocalDate) {
    val liveText = pluralStringResource(R.plurals.sports_hub_live, matches.count { it.isLive }, matches.count { it.isLive })
    val matchesText = pluralStringResource(R.plurals.sports_hub_matches, matches.size, matches.size)
    val dayText = dayName(day) ?: dateText(day, LocalConfiguration.current.locales[0])
    val live = matches.any { it.isLive }
    when {
        matches.isEmpty() && day == LocalDate.now() -> SportsSubtitle(dayText, stringResource(R.string.rbz_no_matches_today))
        live -> SportsSubtitle(dayText, liveText, matchesText)
        else -> SportsSubtitle(dayText, matchesText)
    }
}

/** A row's heading. */
@Composable
private fun RowHeader(title: String) {
    Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = stageText(17f, 800), color = LocalStagePalette.current.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
