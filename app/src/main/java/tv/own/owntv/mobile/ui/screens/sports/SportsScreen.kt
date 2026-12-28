package tv.own.owntv.mobile.ui.screens.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.SharedFlow
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.screens.ObeyScrollToTop
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageTool
import tv.own.owntv.mobile.ui.stage.drawInnerRing
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * The Sports page: Scores | Calendar | Leagues under the title, then one row shared by the three tabs:
 * Filter (a sheet with the followed sports and leagues), My teams and ⟳. With
 * nothing followed, a note and a button into Settings → Sports and leagues. A match opens its page; a
 * team its team page.
 */
@Composable
fun SportsScreen(
    scrollToTop: SharedFlow<String>,
    route: String,
    onOpenMatch: (Match) -> Unit,
    onOpenTeam: (TeamRef) -> Unit,
    onPlayChannel: (Long) -> Unit,
    onChooseSports: () -> Unit,
    vm: SportsViewModel = koinViewModel(),
) {
    val config by vm.sportsConfig.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val chips by vm.chips.collectAsStateWithLifecycle()
    val leagues by vm.leagues.collectAsStateWithLifecycle()
    val filter = remember(config, chips, leagues) { ChipFilter(config, chips, leagues) }
    // One list per tab, each kept while the page is: switching tab returns to where that tab was.
    val lists = SportsTab.entries.map { rememberLazyListState() }
    val listState = lists[tab.ordinal]
    listState.ObeyScrollToTop(route = route, scrollToTop = scrollToTop)
    val frame = SportsFrame(vm, filter, tab, listState, onChooseSports)
    when (tab) {
        SportsTab.SCORES -> ScoresTab(vm, filter, { counts, tools -> SportsFrame(vm, filter, tab, listState, onChooseSports, counts, tools) }, onOpenMatch, onOpenTeam, onPlayChannel)
        SportsTab.CALENDAR -> SportsCalendarTab(vm, frame, onOpenMatch, onOpenTeam)
        SportsTab.LEAGUES -> SportsLeaguesTab(vm, frame, onOpenMatch, onOpenTeam)
    }
}

/** What every tab draws around its own content: the shared header and chip rows, over one list. */
internal class SportsFrame(
    val vm: SportsViewModel,
    val filter: ChipFilter,
    val tab: SportsTab,
    val listState: LazyListState,
    val onChooseSports: () -> Unit,
    /** Matches of each league on the shown day, for the filter sheet; null where no one day is shown. */
    val counts: Map<String, Int>? = null,
    /** The tab's own buttons beside Filter. */
    val tools: (@Composable () -> Unit)? = null,
)

/**
 * A tab's page: the tabs, its [subtitle], the tools row (none while nothing is followed — the note
 * instead), then [content]. Everything scrolls together, so the tabs and chips go up with the list.
 */
@Composable
internal fun SportsTabPage(
    frame: SportsFrame,
    subtitle: @Composable () -> Unit,
    /** Drawn over the top of the list (the Calendar's folded week). */
    overlay: @Composable BoxScope.() -> Unit = {},
    /** Between the subtitle and the tools row (the Scores tab's days). */
    top: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val vm = frame.vm
    val filter = frame.filter
    val config = filter.config
    var filtering by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = frame.listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 100.dp)) {
            item(key = "tabs") { SportsTabs(frame.tab, vm::setTab) }
            item(key = "sub") { Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) { subtitle() } }
            if (config.followedLeagues().isEmpty()) {
                item(key = "none") { NothingFollowedNote(onFollowBrazil = { vm.followBrazil() }, onChooseSports = frame.onChooseSports) }
                return@LazyColumn
            }
            if (top != null) item(key = "top") { top() }
            item(key = "chips") { HubTools(frame, onFilter = { filtering = true }) }
            content()
        }
        overlay()
    }
    if (filtering) HubFilterSheet(filter, frame.counts, onChoose = vm::setChips, onChooseSports = frame.onChooseSports, onDismiss = { filtering = false })
}

/**
 * One row for what the page shows: Filter with what is chosen, All to undo it, My teams, the tab's own
 * [SportsFrame.tools], and ⟳.
 */
@Composable
private fun HubTools(frame: SportsFrame, onFilter: () -> Unit) {
    val vm = frame.vm
    val filter = frame.filter
    val chosen = filter.chosenLeagues
    val narrowed = chosen.size < filter.followed.size
    LazyRow(
        Modifier.padding(top = 10.dp),
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        item {
            StageTool(
                onClick = onFilter, icon = MobileIcons.Tune, on = narrowed,
                label = when {
                    !narrowed -> stringResource(R.string.rbz_filter)
                    chosen.size == 1 -> leagueLabel(chosen.first())
                    else -> pluralStringResource(R.plurals.sports_league_count, chosen.size, chosen.size)
                },
            )
        }
        if (narrowed) item { StageTool(onClick = { vm.setChips(filter.chips.filterTo(HashSet()) { it == HubChip.MyTeams }, emptySet()) }, label = stringResource(R.string.content_epg_all), icon = MobileIcons.Close) }
        item {
            StageTool(
                onClick = { vm.setChips(if (filter.myTeams) filter.chips - HubChip.MyTeams else filter.chips + HubChip.MyTeams, vm.leagues.value) },
                label = stringResource(R.string.sports_my_teams), icon = MobileIcons.Star, on = filter.myTeams,
            )
        }
        frame.tools?.let { extra -> item { extra() } }
        // ⟳: build the whole board again (and mark the saved months out of date); its progress shows in the status pill.
        item { StageTool(onClick = vm::rebuild, icon = MobileIcons.Refresh, contentDescription = stringResource(R.string.sports_refresh_data_now)) }
    }
}

/**
 * `.pseg`: Scores | Calendar | Leagues, full width under the page title so a thumb reaches each; the open
 * one in the accent with its ring. Calendar and Leagues carry NEW.
 */
@Composable
private fun SportsTabs(open: SportsTab, onOpen: (SportsTab) -> Unit) {
    val palette = LocalStagePalette.current
    val accent = stageAccent.accent
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp)
            .clip(RoundedCornerShape(14.dp)).background(palette.controlFill).padding(3.dp),
    ) {
        SportsTab.entries.forEach { t ->
            val on = t == open
            Box(Modifier.weight(1f)) {
                Row(
                    Modifier.fillMaxWidth().height(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .then(if (on) Modifier.background(accent.copy(alpha = 0.18f)).drawBehind { drawInnerRing(accent.copy(alpha = 0.7f), 1.5.dp.toPx(), 11.dp.toPx()) } else Modifier)
                        .clickable(role = Role.Tab) { onOpen(t) },
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val fg = if (on) palette.text else palette.muted
                    StageIcon(
                        when (t) {
                            SportsTab.SCORES -> MobileIcons.FormatListBulleted
                            SportsTab.CALENDAR -> MobileIcons.CalendarMonth
                            SportsTab.LEAGUES -> MobileIcons.Sports
                        },
                        15.dp, fg,
                    )
                    Text(
                        stringResource(
                            when (t) {
                                SportsTab.SCORES -> R.string.sports_tab_scores
                                SportsTab.CALENDAR -> R.string.sports_tab_calendar
                                SportsTab.LEAGUES -> R.string.sports_tab_leagues
                            },
                        ),
                        style = stageText(14f, 700), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** A tab's line under the tabs: the [accent] part, then the [rest] joined by dots, then "Scores: ESPN" dim. */
@Composable
internal fun SportsSubtitle(accentPart: String, vararg rest: String) {
    val palette = LocalStagePalette.current
    val accent = stageAccent.accent
    val sep = stringResource(R.string.content_epg_bits_separator)
    val credit = stringResource(R.string.sports_scores_espn)
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) { append(accentPart) }
            rest.forEach { append(sep); append(it) }
            append(sep)
            withStyle(SpanStyle(color = palette.dim)) { append(credit) }
        },
        style = stageText(12.5f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** The page with nothing followed: what to do, where, why to choose with care — and the way there. */
@Composable
private fun NothingFollowedNote(onFollowBrazil: () -> Unit, onChooseSports: () -> Unit) {
    val palette = LocalStagePalette.current
    Column(Modifier.padding(horizontal = 14.dp, vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.sports_empty_nothing_followed), style = stageText(16f, 800), color = palette.text)
        Text(stringResource(R.string.sports_empty_choose_in), style = stageText(13f, 600), color = palette.body)
        Text(stringResource(R.string.sports_load_time_warning), style = stageText(12f, 500, lineHeight = 1.5f), color = palette.muted)
        StageButton(onClick = onFollowBrazil, text = stringResource(R.string.rbz_follow_brazil), icon = MobileIcons.Star, style = StageButtonStyle.PRIMARY, modifier = Modifier.padding(top = 8.dp).fillMaxWidth())
        StageButton(onClick = onChooseSports, text = stringResource(R.string.rbz_choose_leagues), icon = MobileIcons.Sports, modifier = Modifier.fillMaxWidth())
    }
}
