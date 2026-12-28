package tv.own.owntv.mobile.ui.screens.sports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.sports.SportsCatalog
import tv.own.owntv.core.sports.SportsConfig
import tv.own.owntv.core.sports.model.League
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.components.ReorderItem
import tv.own.owntv.mobile.ui.components.ReorderSheet
import tv.own.owntv.mobile.ui.screens.settings.LocalSettingsNav
import tv.own.owntv.mobile.ui.screens.settings.PageNote
import tv.own.owntv.mobile.ui.screens.settings.SettingsLeaf
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageChevron
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageRowValue
import tv.own.owntv.mobile.ui.stage.StageSearchField
import tv.own.owntv.mobile.ui.stage.StageSettingRow
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageTool
import tv.own.owntv.mobile.ui.stage.stageText
import java.text.Normalizer

/** What Move reorders: the sports, or one sport's followed leagues. */
private class MoveList(val title: String, val names: List<String>, val start: Int, val commit: (List<Int>) -> Unit)

/** [league] answers to [query] by any of its names, accents and capitals aside. */
internal fun leagueMatches(league: League, query: String): Boolean {
    val words = plain(query).split(' ').filter { it.isNotEmpty() }
    val names = (listOf(league.name) + league.searchNames).map(::plain)
    return names.any { n -> words.all { it in n } }
}

private val ACCENTS = Regex("\\p{Mn}+")
private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()

/**
 * Sports and leagues: a search over every league, then one sport at a time with its leagues, a star
 * following each. Football's many are by region, in lists that open and close. A long press on a followed
 * league changes its order; the sports' own order and My teams are at the end.
 */
@Composable
fun SportsLeaguesPage(vm: SportsSettingsViewModel = koinViewModel()) {
    val c by vm.config.collectAsStateWithLifecycle()
    val nav = LocalSettingsNav.current
    val sports = c.orderSports(SportsCatalog.sports)
    var chosen by rememberSaveable { mutableStateOf<Sport?>(null) }
    val sport = chosen ?: sports.first()
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<MoveList?>(null) }
    var moving by remember { mutableStateOf<MoveList?>(null) }
    // Brazil opens with the page, as the likeliest to be looked for.
    val open = remember { mutableStateListOf(LeagueRegion.BRAZIL) }
    val sportNames = sports.map { sportLabel(it) }
    val sportOrder = stringResource(R.string.rbz_sport_order)

    fun move(l: League): (() -> Unit)? {
        val mine = c.leagues.mapNotNull(SportsCatalog::league).filter { it.sport == l.sport }
        if (mine.size < 2 || l.key !in c.leagues) return null
        return { menu = MoveList(l.name, mine.map { it.name }, mine.indexOfFirst { it.key == l.key }) { order -> vm.setLeagueOrder(order.map { mine[it].key }) } }
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 6.dp), contentPadding = PaddingValues(bottom = 100.dp)) {
        item(key = "search") {
            StageSearchField(value = query, onValueChange = { query = it }, placeholder = stringResource(R.string.rbz_search_leagues), onClear = { query = "" }, modifier = Modifier.padding(8.dp))
        }
        if (query.isNotBlank()) {
            val found = SportsCatalog.leagues.filter { leagueMatches(it, query) }
            if (found.isEmpty()) item(key = "nothing") { PageNote(stringResource(R.string.rbz_no_league_found)) }
            leagueRows(found, c, vm, ::move, withSport = true)
            return@LazyColumn
        }
        item(key = "sports") {
            LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                items(sports, key = { it.name }) { s ->
                    StageTool(onClick = { chosen = s }, label = "${sportEmoji(s)} ${sportLabel(s)}", on = s == sport)
                }
            }
        }
        item(key = "note") { PageNote(stringResource(R.string.rbz_leagues_star_note)) }
        val leagues = SportsCatalog.leaguesOf(sport)
        if (sport != Sport.SOCCER) leagueRows(leagues, c, vm, ::move)
        else {
            val byRegion = leagues.groupBy(LeagueRegion::of)
            LeagueRegion.entries.forEach { r ->
                val here = byRegion[r].orEmpty().ifEmpty { return@forEach }
                val isOpen = r in open
                item(key = "r:" + r.name) { RegionHead(r, here, c, isOpen) { if (isOpen) open.remove(r) else open.add(r) } }
                if (isOpen) leagueRows(here, c, vm, ::move)
            }
        }
        item(key = "order") {
            StageSettingRow(
                sportOrder, icon = MobileIcons.SwapVert,
                onClick = { moving = MoveList(sportOrder, sportNames, sports.indexOf(sport)) { order -> vm.setSportOrder(order.map { sports[it] }) } },
            ) { StageRowValue("", StageChevron.FORWARD) }
        }
        item(key = "teams") {
            StageSettingRow(
                stringResource(R.string.sports_my_teams), icon = MobileIcons.Star,
                onClick = { nav(SettingsLeaf.SPORTS_TEAMS.route) },
            ) { StageRowValue(c.teams.size.toString(), StageChevron.FORWARD) }
        }
        item(key = "load") { PageNote(stringResource(R.string.sports_load_time_warning)) }
    }

    menu?.let { m ->
        MobileBottomSheet(onDismissRequest = { menu = null }) {
            StageSheetHeader(m.title)
            StageMenuItem(stringResource(R.string.content_move), { menu = null; moving = m }, icon = MobileIcons.Move)
        }
    }
    moving?.let { m ->
        ReorderSheet(
            title = m.title,
            openAt = m.start.toLong(),
            load = { m.names.mapIndexed { i, n -> ReorderItem(i.toLong(), n) } },
            onSave = { ids, _ -> m.commit(ids.map { it.toInt() }); moving = null },
            onDismiss = { moving = null },
        )
    }
}

/** A region of football's leagues: how many are followed, or the first names of those that could be. */
@Composable
private fun RegionHead(region: LeagueRegion, leagues: List<League>, c: SportsConfig, open: Boolean, onClick: () -> Unit) {
    val followed = leagues.count { it.key in c.leagues }
    StageSettingRow(
        stringResource(
            when (region) {
                LeagueRegion.BRAZIL -> R.string.rbz_region_brazil
                LeagueRegion.SOUTH_AMERICA -> R.string.rbz_region_south_america
                LeagueRegion.EUROPE -> R.string.rbz_region_europe
                LeagueRegion.NATIONS -> R.string.rbz_region_nations
                LeagueRegion.WORLD -> R.string.rbz_region_world
            },
        ),
        icon = MobileIcons.Layers,
        subtitle = if (followed > 0) pluralStringResource(R.plurals.rbz_followed_count, followed, followed) else leagues.take(3).joinToString(", ") { it.name },
        onClick = onClick,
    ) { StageIcon(MobileIcons.KeyboardArrowDown, 20.dp, LocalStagePalette.current.muted, Modifier.rotate(if (open) 180f else 0f)) }
}

private fun LazyListScope.leagueRows(leagues: List<League>, c: SportsConfig, vm: SportsSettingsViewModel, move: (League) -> (() -> Unit)?, withSport: Boolean = false) {
    items(leagues, key = { "l:" + it.key }) { l ->
        val on = l.key in c.leagues
        StageSettingRow(
            leagueLabel(l), subtitle = if (withSport) sportLabel(l.sport) else null,
            leading = { Text(sportEmoji(l.sport), style = stageText(17f, 500), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            onClick = { vm.toggleLeague(l.key) }, onLongClick = move(l),
        ) { StageIcon(if (on) MobileIcons.Star else MobileIcons.StarBorder, 22.dp, if (on) StarYellow else LocalStagePalette.current.dim) }
    }
}
