package tv.own.owntv.mobile.ui.screens.sports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import tv.own.owntv.mobile.sports.GuideAsk
import tv.own.owntv.mobile.sports.GuideFact
import tv.own.owntv.mobile.sports.GuideMatchData
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.reminder.ReminderManager
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sports.CalendarMonth
import tv.own.owntv.core.sports.Demand
import tv.own.owntv.core.sports.FollowedTeam
import tv.own.owntv.core.sports.LeagueCard
import tv.own.owntv.core.sports.LeagueCards
import tv.own.owntv.core.sports.RebuildState
import tv.own.owntv.core.sports.SportsAlertsSetup
import tv.own.owntv.core.sports.SportsBoard
import tv.own.owntv.core.sports.SportsCalendar
import tv.own.owntv.core.sports.SportsCatalog
import tv.own.owntv.core.sports.SportsConfig
import tv.own.owntv.core.sports.SportsHomeRow
import tv.own.owntv.core.sports.SportsMemory
import tv.own.owntv.core.sports.SportsRepository
import tv.own.owntv.core.sports.SportsTeams
import tv.own.owntv.core.sports.TeamSchedule
import tv.own.owntv.core.sports.WatchFilter
import tv.own.owntv.core.sports.WatchList
import tv.own.owntv.core.sports.WatchOption
import tv.own.owntv.core.sports.WatchReader
import tv.own.owntv.core.sports.WatchWindow
import tv.own.owntv.core.sports.model.League
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.MatchSummary
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.StandingsTable
import tv.own.owntv.core.sports.model.Team
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/** Where a match page's Find channels stands (channels are searched only when asked). */
sealed interface ChannelSearch {
    /** The match is being fetched afresh to judge Find channels' window. */
    data object Checking : ChannelSearch
    data class Closed(val window: WatchWindow) : ChannelSearch
    data object NotSearched : ChannelSearch
    data object Searching : ChannelSearch
    data class Found(val options: List<WatchOption>) : ChannelSearch
}

/** The match page: the match, its summary and table from the board, and "Watch live" once searched. */
data class MatchPageState(
    val match: Match,
    val summary: MatchSummary?,
    val standings: StandingsTable?,
    val config: SportsConfig,
    val search: ChannelSearch,
    val list: WatchList,
    val filter: WatchFilter,
    val playlists: List<Pair<Long, String>>,
    val preferredLanguages: List<String>,
) {
    val hasPlaylist: Boolean get() = playlists.isNotEmpty()
}

/** The Sports page's three tabs. A fresh start opens on [SCORES]. */
enum class SportsTab { SCORES, CALENDAR, LEAGUES }

/** One chip of the first chip row: the followed teams, or one sport (none chosen = everything). */
sealed interface HubChip {
    data object MyTeams : HubChip
    data class One(val sport: Sport) : HubChip
}

/**
 * What the filter lets through, the same on every tab: the chosen sports (none chosen = every one), in a
 * sport with leagues chosen only those, and with My teams only their matches.
 */
class ChipFilter(val config: SportsConfig, val chips: Set<HubChip>, leagues: Set<String>) {
    private val myTeamKeys = config.teams.map { it.key }.toSet()

    /** Every followed league, in the profile's order. */
    val followed: List<League> = followedInOrder(config)

    /** The chosen sports; one no longer followed filters nothing. */
    private val chosenSports = chips.filterIsInstance<HubChip.One>().map { it.sport }.filterTo(HashSet()) { s -> followed.any { it.sport == s } }

    private val activeLeagues: Set<String> = leagues.filterTo(HashSet()) { k -> followed.any { it.key == k && it.sport in chosenSports } }

    /** The leagues let through, whatever My teams says. */
    val chosenLeagues: List<League> = if (chosenSports.isEmpty()) followed else followed.filter { l ->
        l.sport in chosenSports && (l.key in activeLeagues || followed.none { it.sport == l.sport && it.key in activeLeagues })
    }

    private val chosenKeys = chosenLeagues.mapTo(HashSet()) { it.key }

    val myTeams: Boolean get() = HubChip.MyTeams in chips

    /** The one sport chosen, if exactly one is. */
    val oneSport: Sport? get() = chosenSports.singleOrNull()

    fun isMine(m: Match): Boolean = m.competitors.any { FollowedTeam(m.sport, it.team.id, it.team.name).key in myTeamKeys }

    /** A followed team's match may come from a league that is not followed: only another sport, or leagues chosen in its own, leave it out. */
    fun passes(m: Match): Boolean = (chosenSports.isEmpty() || m.feed in chosenKeys || (m.sport in chosenSports && followed.none { it.sport == m.sport && it.key in activeLeagues })) && (!myTeams || isMine(m))

    /** The guide's row under the same filter: a chosen sport keeps its own; My teams keeps none. */
    fun passesGuide(sport: tv.own.owntv.core.sports.GuideSport): Boolean = !myTeams && (chosenSports.isEmpty() || GuideSports.chipOf(sport) in chosenSports)

    /** The followed leagues whose matches can pass, in the profile's order. */
    val leagueKeys: List<String> by lazy {
        val teamSports = config.teams.mapTo(HashSet()) { it.sport }
        chosenLeagues.filter { !myTeams || it.sport in teamSports }.map { it.key }
    }
}

/** A team page: the team, in the league its schedule is fetched for. */
data class TeamRef(val league: League, val team: Team)

/** Sports whose sides have a team page. Athletes (tennis, golf, racing, MMA) have no season list; cricket's teams have no league. */
private val NO_TEAM_PAGE = setOf(Sport.TENNIS, Sport.GOLF, Sport.RACING, Sport.MMA, Sport.CRICKET)

/** [team]'s page in [league], or null where there is none. */
internal fun teamRefOf(league: League, team: Team): TeamRef? =
    if (league.sport in NO_TEAM_PAGE || team.isAthlete || team.id.isBlank()) null else TeamRef(league, team)

/** [team]'s page from a match of [m]'s competition, or null where there is none. */
internal fun teamRefOf(m: Match, team: Team): TeamRef? {
    val league = SportsCatalog.league(League.keyOf(m.sport, m.leagueSlug)) ?: SportsCatalog.league(m.feed) ?: return null
    return teamRefOf(league, team)
}

/** A team page: [schedule] is null while it loads; the [board] holds the league's table. */
data class TeamPageState(val schedule: TeamSchedule?, val board: SportsBoard)

/** The Leagues tab's cards, and the board they were read from (a My teams card shows the team's place). */
data class LeagueCardsState(val cards: List<LeagueCard>, val board: SportsBoard)

/**
 * One league in the Leagues tab: the board (its table, rankings, live matches) and the calendar's
 * months around today, which hold its fixtures and results.
 */
data class LeagueView(val league: League, val board: SportsBoard, val months: List<CalendarMonth>) {
    private val all: List<Match> by lazy {
        (months.flatMap { it.days.values.flatten() } + board.matches.filter { it.feed == league.key }).associateBy { it.key }.values.toList()
    }

    /** Still to be played (live first, then the soonest). */
    val fixtures: List<Match> get() = all.filter { it.state != MatchState.POST }.sortedBy { it.startMs }

    /** Played, latest first. */
    val results: List<Match> get() = all.filter { it.state == MatchState.POST }.sortedByDescending { it.startMs }

    /** Today's and tomorrow's matches on the board, live kept fresh. */
    val onBoard: List<Match> get() = (board.today[league.key].orEmpty() + board.tomorrow[league.key].orEmpty()).distinctBy { it.key }.sortedBy { it.startMs }
}

/** Everything the hub draws. No channels: those are found per match, on the match page. */
data class SportsHubState(
    val board: SportsBoard = SportsBoard(),
    val config: SportsConfig = SportsConfig(),
    val onNow: List<SportProgramme> = emptyList(),
    val hasPlaylist: Boolean = true,
    val rebuilding: Boolean = false,
    /** Start times of the profile's programme reminders, keyed `start|title`, so a row can show "Reminder". */
    val reminders: Set<String> = emptySet(),
)

/**
 * The Sports screens' state — the television's own view-model, for the phone. Collecting [hub] is what
 * asks core for scores (`Demand.Hub`); nothing is fetched while no sports screen is shown, and core drops
 * the board five minutes after.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SportsViewModel(
    private val settings: SettingsRepository,
    private val repository: SportsRepository,
    private val watchReader: WatchReader,
    private val onChannels: SportProgrammes,
    private val alerts: SportsAlertsSetup,
    private val reminders: ReminderManager,
    private val playback: SportsPlayback,
    sourceDao: SourceDao,
    private val calendar: SportsCalendar,
    private val teams: SportsTeams,
    private val guideData: GuideMatchData,
    health: tv.own.owntv.mobile.ui.screens.live.SourceHealthStore,
    qualities: tv.own.owntv.mobile.ui.screens.live.SourceQualities,
) : ViewModel() {

    private val sources: KnownSources = PhoneSources(health, qualities)

    private val config = settings.activeSportsConfig.distinctUntilChanged()

    private val board = repository.observe(Demand.Hub)

    /** The profile's live playlists (id → name), for the filter sheet's Playlist choice. */
    private val playlists = activeProfileSources(settings, sourceDao)
        .map { a -> a.sources.filter { it.syncLive }.map { it.id to it.name } }.distinctUntilChanged()

    private val hasPlaylist = playlists.map { it.isNotEmpty() }.distinctUntilChanged()

    /** This device's live playlist ids: a Settings playlist filter only counts these (core `WatchFilter.from`). */
    private val liveSources = playlists.map { l -> l.map { it.first } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * The chips' ⟳, as Settings → Sports → Refresh sports data now: the whole board built again, and the
     * saved current and future calendar months marked out of date.
     */
    fun rebuild() {
        repository.rebuild()
        calendar.markStale()
    }

    private val onNow = combine(board, hasPlaylist) { b, has -> has to b.matches.filter { it.isLive }.map { it.key } }
        .distinctUntilChanged()
        .flatMapLatest { (has, _) ->
            if (!has) flowOf(emptyList()) else onChannels.observe { repository.board.value.matches.filter { it.isLive } }
        }
        .flowOn(Dispatchers.Default)
        .onStart { emit(emptyList()) }

    private val reminderKeys = settings.activeProfileId.flatMapLatest { pid ->
        if (pid < 0) flowOf(emptySet()) else reminders.observe(pid).map { list -> list.map { reminderKey(it.startMs, it.title) }.toSet() }
    }

    val hub: StateFlow<SportsHubState> = combine(board, config, onNow, hasPlaylist, repository.rebuild) { b, c, n, has, r ->
        SportsHubState(b, c, n, has, rebuilding = r is RebuildState.Running)
    }.combine(reminderKeys) { s, r -> s.copy(reminders = r) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SportsHubState())

    /** The profile's sports settings alone — no scores are asked for by reading it. */
    val sportsConfig: StateFlow<SportsConfig> = config.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SportsConfig())

    /** The profile's programme reminders, keyed `start|title` ([reminderKey]), so a row can show its bell. */
    val reminderSet: StateFlow<Set<String>> = reminderKeys.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    // --- The tabs and chips, shared by the three tabs (kept in [SportsPlayback] while the app runs) -------

    val tab: StateFlow<SportsTab> = playback.tab
    val chips: StateFlow<Set<HubChip>> = playback.hubChips
    val leagues: StateFlow<Set<String>> = playback.hubLeagues
    val leagueTab: StateFlow<Int> = playback.leagueTab

    fun setTab(tab: SportsTab) { playback.tab.value = tab }

    fun setChips(chips: Set<HubChip>, leagues: Set<String>) {
        playback.hubChips.value = chips
        playback.hubLeagues.value = leagues
    }

    fun chooseLeague(leagueKey: String) = playback.chooseLeague(leagueKey)

    /** The open league's own tab; a league other than the last one starts on its first. */
    fun setLeagueTab(leagueKey: String, index: Int) {
        playback.leagueTabOf = leagueKey
        playback.leagueTab.value = index
    }

    fun leagueTabFor(leagueKey: String) {
        if (playback.leagueTabOf != leagueKey) setLeagueTab(leagueKey, 0)
    }

    // --- The Calendar tab ----------------------------------------------------------------------------

    /** The Calendar's chosen day (its month is the one shown), kept while the page is open. */
    val calendarDay = MutableStateFlow(LocalDate.now())

    private data class MonthAsk(val leagues: Set<String>, val month: YearMonth, val focus: LocalDate?)

    private val monthAsk = MutableStateFlow<MonthAsk?>(null)

    /** The Calendar shows [month] of [leagues]; [focus] is fetched first where the feed is per day (cricket). */
    fun showMonth(leagues: Set<String>, month: YearMonth, focus: LocalDate?) {
        monthAsk.value = MonthAsk(leagues, month, focus)
    }

    /** The shown month, while the Calendar is on screen (`Demand.Calendar` keeps today and tomorrow live). */
    val calendarMonth: StateFlow<CalendarMonth?> = monthAsk.flatMapLatest { a ->
        if (a == null) flowOf(null)
        else combine(calendar.month(a.leagues, a.month, a.focus), repository.observe(Demand.Calendar)) { m, _ -> m }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // --- The Scores tab's day ------------------------------------------------------------------------

    /** The day Scores shows; null is today, whichever day that is by now. */
    val scoresDay: StateFlow<LocalDate?> = playback.scoresDay

    fun setScoresDay(day: LocalDate) { playback.scoresDay.value = day.takeIf { it != LocalDate.now() } }

    /** Only matches on a channel of the user's. */
    val withChannel: StateFlow<Boolean> = playback.withChannel

    fun setWithChannel(on: Boolean) { playback.withChannel.value = on }

    /** The lists the user opened (true) or closed (false), by [ScoreGroup.key]. */
    val scoreGroups: StateFlow<Map<String, Boolean>> = playback.scoreGroups

    fun setGroupOpen(key: String, open: Boolean) { playback.scoreGroups.value += key to open }

    private val dayAsk = MutableStateFlow<Pair<Set<String>, LocalDate>?>(null)

    /** Scores shows [day] of [leagues], another day than today (null: today, which the board has). */
    fun showScoresDay(leagues: Set<String>, day: LocalDate?) { dayAsk.value = day?.let { leagues to it } }

    /** The month of the asked day, saved or fetched as in the Calendar. */
    val scoresMonth: StateFlow<CalendarMonth?> = dayAsk
        .flatMapLatest { ask -> if (ask == null || ask.first.isEmpty()) flowOf(null) else calendar.month(ask.first, YearMonth.from(ask.second), ask.second) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // --- Scores with nothing on: what comes next --------------------------------------------------

    private val nextAsk = MutableStateFlow<Set<String>>(emptySet())

    /** Scores has nothing today or tomorrow: look for the next matches of [keys] (empty: stop). */
    fun showNext(keys: Set<String>) { nextAsk.value = keys }

    /** The next matches of the asked leagues, from this month's calendar and the next one's; null while not known. */
    val nextMatches: StateFlow<List<Match>?> = nextAsk.flatMapLatest { keys ->
        if (keys.isEmpty()) return@flatMapLatest flowOf(null)
        val month = YearMonth.now()
        combine(calendar.month(keys, month), calendar.month(keys, month.plusMonths(1))) { a, b ->
            val now = System.currentTimeMillis()
            val coming = (a.fixtures() + b.fixtures()).distinctBy { it.key }
                .filter { it.state == tv.own.owntv.core.sports.model.MatchState.PRE && it.startMs > now }.sortedBy { it.startMs }
            val loading = listOf(a, b).any { it.status is tv.own.owntv.core.sports.CalendarStatus.Loading }
            coming.takeIf { it.isNotEmpty() || !loading }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // --- Sport on your channels: what ESPN knows of the guide's matches -----------------------------

    private val guideAsk = MutableStateFlow<List<GuideAsk>>(emptyList())

    /** Scores shows these programmes: look their matches up, followed leagues or not (empty: stop). */
    fun showGuide(rows: List<OnNowRow>) {
        guideAsk.value = rows.mapNotNull { r -> r.pair?.takeIf { r.asksEspn }?.let { GuideAsk(r.item.title, r.item.startMs, r.sport, it) } }
    }

    /** Sides, crests and live scores by programme title; asked for only while collected. */
    val guideFacts: StateFlow<Map<String, GuideFact>> = guideAsk
        .flatMapLatest { asks -> guideData.observe(asks) { repository.board.value.matches } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The first page's button: every Brazilian competition at once. */
    fun followBrazil() = viewModelScope.launch {
        settings.updateSportsConfig(settings.activeProfileIdNow()) { c ->
            c.copy(leagues = (c.leagues + tv.own.owntv.mobile.sports.BrazilLeagues.keys).distinct())
        }
    }

    // --- The Leagues tab ----------------------------------------------------------------------------

    private val cardsAsk = MutableStateFlow<List<String>>(emptyList())
    private val leagueAsk = MutableStateFlow<String?>(null)

    /** The Leagues tab shows a card for each of [keys] (empty: none, or one league open instead). */
    fun showCards(keys: List<String>) { cardsAsk.value = keys }

    /** The Leagues tab shows one league ([key]), or none. */
    fun showLeague(key: String?) { leagueAsk.value = key }

    /**
     * The cards: each league's leader and its next match, from the board and the calendar's current and
     * next month. `Demand.Leagues` keeps the board fresh while shown.
     */
    val leagueCards: StateFlow<LeagueCardsState?> = cardsAsk.flatMapLatest { keys ->
        if (keys.isEmpty()) return@flatMapLatest flowOf(null)
        val now = YearMonth.now()
        combine(
            repository.observe(Demand.Leagues),
            calendar.month(keys.toSet(), now),
            calendar.month(keys.toSet(), now.plusMonths(1)),
        ) { b, m1, m2 ->
            val at = System.currentTimeMillis()
            LeagueCardsState(keys.mapNotNull(SportsCatalog::league).map { LeagueCards.card(it, b, listOf(m1, m2), at) }, b)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * One league: its table or rankings and live matches from the board (`Demand.LeaguePage`), and its
     * fixtures and results from the calendar's months, last month to next.
     */
    val leagueView: StateFlow<LeagueView?> = leagueAsk.flatMapLatest { key ->
        val league = key?.let(SportsCatalog::league) ?: return@flatMapLatest flowOf(null)
        val now = YearMonth.now()
        val keys = setOf(key)
        combine(
            repository.observe(Demand.LeaguePage(key)),
            calendar.month(keys, now.minusMonths(1)),
            calendar.month(keys, now),
            calendar.month(keys, now.plusMonths(1)),
        ) { b, m0, m1, m2 -> LeagueView(league, b, listOf(m0, m1, m2)) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // --- The team page -------------------------------------------------------------------------------

    /**
     * [ref]'s page: its schedule (null while it loads; ESPN's, kept for the day) and the board, whose
     * table gives its place (`Demand.TeamPage` asks for it, and keeps its league's live matches fresh).
     */
    fun teamPage(ref: TeamRef): Flow<TeamPageState> = combine(
        repository.observe(Demand.TeamPage(ref.league.key)),
        flow {
            emit(null)
            emit(teams.schedule(ref.league, ref.team.id, repository.board.value))
        },
    ) { b, s -> TeamPageState(s, b) }.flowOn(Dispatchers.Default)

    // --- The Home row --------------------------------------------------------------------------------

    /**
     * Home's "Sports" row: followed matches while one is live or kicks off within the hour (core's
     * `SportsHomeRow`), in the user's order. Asks for scores only while collected, and only after
     * [HOME_ROW_DELAY_MS], so opening the app is never slowed by it.
     */
    val homeRow: StateFlow<List<Match>> = flow {
        delay(HOME_ROW_DELAY_MS)
        emitAll(
            combine(repository.observe(Demand.HomeRow), config) { b, c ->
                SportsHomeRow.items(b, c, c.leagues.toSet(), System.currentTimeMillis())
                    .sortedWith(compareBy<Match>({ c.rankOf(it.sport, it.feed).first }, { c.rankOf(it.sport, it.feed).second }, { !it.isLive }, { it.startMs }))
            },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // --- Where a card's match is on -------------------------------------------------------------------

    private val whereAsk = MutableStateFlow<List<Match>>(emptyList())

    /** These cards are on screen: find the channel of each, in this order (empty: stop). */
    fun showWhere(matches: List<Match>, max: Int = WHERE_MAX) { whereAsk.value = matches.take(max) }

    /** The last answer and the settings it was found under: a new list of cards starts from what is known. */
    private var knownWhere: Pair<SportsConfig, Map<String, List<WatchOption>>>? = null

    /**
     * Each match's channels, best first, by [Match.key]; a match not in it has not been looked up yet. One guide
     * read per kick-off time, and none again until the guide or the playlists change ([WatchReader] keeps them).
     */
    val where: StateFlow<Map<String, List<WatchOption>>> =
        combine(whereAsk.map { l -> l.associateBy { it.key to it.startMs } }.distinctUntilChanged { a, b -> a.keys == b.keys }, config, hasPlaylist) { asked, c, has ->
            Triple(asked.values.toList(), c, has)
        }.transformLatest { (matches, c, has) ->
            if (!has || matches.isEmpty()) return@transformLatest emit(emptyMap())
            while (true) {
                val keys = matches.mapTo(HashSet()) { it.key }
                val found = LinkedHashMap(knownWhere?.takeIf { it.first == c }?.second.orEmpty().filterKeys { it in keys })
                if (found.isNotEmpty()) emit(found.toMap())
                val near = matches.filter { it.startMs - System.currentTimeMillis() <= FIND_AHEAD_MS }
                for (slot in near.groupBy { it.startMs }.values) {
                    watchReader.watchFor(slot.map(tv.own.owntv.mobile.sports.BrazilBroadcasters::fill)) { SportsMemory.rememberedFor(c, it) }
                        .mapValuesTo(found) { (_, options) -> shownOf(options, c) }
                    knownWhere = c to found.toMap()
                    emit(found.toMap())
                }
                delay(WHERE_AGAIN_MS)
            }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** What the match page would list for [options] with the profile's own filter. */
    private fun shownOf(options: List<WatchOption>, c: SportsConfig): List<WatchOption> {
        val appLanguage = Locale.getDefault().language
        val filter = WatchFilter.from(c, appLanguage, liveSources.value)
        return WatchList.of(rowsOf(options, filter), filter, c.preferredLanguages(appLanguage).toList()).shown
    }

    /** One row per channel, unless the filter picks among the copies by their picture or playlist. */
    private fun rowsOf(options: List<WatchOption>, filter: WatchFilter): List<WatchOption> =
        if (filter.minQuality == tv.own.owntv.core.sports.MinQuality.ANY && filter.sourceIds.isEmpty()) MatchChannels.onePerChannel(options, sources)
        else options.map { MatchChannels.measured(it, sources) }

    /** The page of [match] was opened by an alert's Watch: once, then it is an ordinary page. */
    fun takeWatchOnOpen(match: Match): Boolean = (playback.watchOnOpen == match.key).also { if (it) playback.watchOnOpen = null }

    fun watchesOnOpen(match: Match): Boolean = playback.watchOnOpen == match.key

    // --- The match page ------------------------------------------------------------------------------

    private val openMatch = MutableStateFlow<Match?>(null)

    /** The filter while a match page is open; null = the profile's defaults (Settings → Sports). */
    private val pageFilter = MutableStateFlow<WatchFilter?>(null)

    /** Searched as the page opens; false only until then. */
    private val findAsked = MutableStateFlow(true)

    /** Find channels: search this match's channels (only this match, only now). */
    fun findChannels() { findAsked.value = true }

    /**
     * The open match, kept fresh while shown: its details and table come from the stored board.
     * Channels are not searched until Find channels; a search already made under the current guide shows at once.
     */
    val matchPage: StateFlow<MatchPageState?> = openMatch.flatMapLatest { m ->
        if (m == null) return@flatMapLatest flowOf(null)
        val leagueKey = League.keyOf(m.sport, m.leagueSlug).takeIf { SportsCatalog.league(it) != null }
        val boards = if (leagueKey == null) repository.observe(Demand.MatchPage(m))
        else combine(repository.observe(Demand.MatchPage(m)), repository.observe(Demand.LeaguePage(leagueKey))) { a, _ -> a }
        // Find channels' window is judged on the match fetched now, not the stored copy.
        val window = flow {
            emit(null)
            val fresh = repository.refetch(m) ?: m
            while (true) {
                val b = repository.board.value
                emit(openEarlier(WatchWindow.of(b.match(m.key) ?: fresh, b.endedAt[m.key], System.currentTimeMillis()), m))
                delay(60_000L)
            }
        }.distinctUntilChanged()
        val search = combine(config, hasPlaylist, findAsked, window) { c, has, asked, w -> listOf(c, has, asked, w) }.transformLatest { (cv, hv, av, w) ->
            val c = cv as SportsConfig
            if (!(hv as Boolean)) return@transformLatest emit(ChannelSearch.NotSearched)
            if (w == null) return@transformLatest emit(ChannelSearch.Checking)
            if (w != WatchWindow.Open) return@transformLatest emit(ChannelSearch.Closed(w as WatchWindow))
            val found = watchReader.found(m) { SportsMemory.rememberedFor(c, it) }
            when {
                found != null -> emit(ChannelSearch.Found(found))
                !(av as Boolean) -> emit(ChannelSearch.NotSearched)
                else -> {
                    emit(ChannelSearch.Searching)
                    emit(ChannelSearch.Found(watchReader.watchFor(listOf(tv.own.owntv.mobile.sports.BrazilBroadcasters.fill(m))) { SportsMemory.rememberedFor(c, it) }[m.key].orEmpty()))
                }
            }
        }.flowOn(Dispatchers.Default)
        combine(boards, config, search, pageFilter, playlists) { b, c, s, f, lists ->
            val appLanguage = Locale.getDefault().language
            val filter = f ?: WatchFilter.from(c, appLanguage, lists.map { it.first })
            val preferred = c.preferredLanguages(appLanguage).toList()
            val opts = (s as? ChannelSearch.Found)?.options.orEmpty().let { rowsOf(it, filter) }
            MatchPageState(
                match = b.match(m.key) ?: m,
                summary = b.summaries[m.key],
                standings = leagueKey?.let { b.standings[it] },
                config = c,
                search = s,
                list = WatchList.of(opts, filter, preferred, alsoList = preferred.toSet()),
                filter = filter,
                playlists = lists,
                preferredLanguages = preferred,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The match a route names, from the stored board — after a cold start (an alert's tap) once the file has loaded. */
    suspend fun matchOf(key: String): Match? = repository.board.value.match(key) ?: playback.opening?.takeIf { it.key == key }
        ?: kotlinx.coroutines.withTimeoutOrNull(MATCH_WAIT_MS) { repository.observe(Demand.Hub).first { it.match(key) != null } }?.match(key)

    fun open(match: Match) {
        if (openMatch.value?.key == match.key) return
        pageFilter.value = null
        findAsked.value = true
        openMatch.value = match
    }

    /** A change in the filter sheet. With "Remember for every match" on, it is saved to Settings → Sports as well. */
    fun setFilter(filter: WatchFilter) = viewModelScope.launch {
        pageFilter.value = filter
        if (config.first().rememberFilters) saveFilter(filter, remember = true)
    }

    /**
     * The guide usually reaches a day or two ahead, so a match can be looked up that early and not only in
     * core's last half hour.
     */
    private fun openEarlier(window: WatchWindow, match: Match): WatchWindow =
        if (window is WatchWindow.TooEarly && match.startMs - System.currentTimeMillis() <= FIND_AHEAD_MS) WatchWindow.Open else window

    /** "Remember for every match": on saves the current filter as the profile's default. */
    fun setRememberFilters(on: Boolean) = viewModelScope.launch {
        val filter = matchPage.value?.filter ?: return@launch
        saveFilter(filter, remember = on)
    }

    private suspend fun saveFilter(filter: WatchFilter, remember: Boolean) {
        settings.updateSportsConfig(settings.activeProfileIdNow()) { c ->
            if (!remember) c.copy(rememberFilters = false)
            else c.copy(
                rememberFilters = true,
                languages = filter.languages - WatchFilter.UNKNOWN,
                // Settings keep two-letter countries; a three-letter prefix ("USA") filters this page only.
                countries = filter.countries.filter { it.length == 2 }.toSet(),
                minQuality = filter.minQuality,
                onlyConfirmed = filter.onlyConfirmed,
                showLikely = filter.showLikely,
                strictFilter = filter.strict,
                sourceIds = filter.sourceIds,
            )
        }
    }

    /** Long press on a channel: "Always use for <competition>". */
    fun rememberChannel(match: Match, channel: ChannelEntity) = viewModelScope.launch {
        settings.updateSportsConfig(settings.activeProfileIdNow()) { SportsMemory.remember(it, match, channel) }
    }

    /** The match page's Following: the competition it is fetched under, in or out of the followed set. */
    fun toggleLeague(feed: String) = viewModelScope.launch {
        settings.updateSportsConfig(settings.activeProfileIdNow()) { c ->
            val now = c.leagues
            c.copy(leagues = if (feed in now) now - feed else now + feed)
        }
    }

    fun follows(config: SportsConfig, feed: String): Boolean = feed in config.followedLeagues()

    /** Follow or unfollow a team (long press on a card). */
    fun toggleTeam(team: FollowedTeam) = viewModelScope.launch {
        settings.updateSportsConfig(settings.activeProfileIdNow()) { c ->
            if (c.teams.any { it.key == team.key }) c.copy(teams = c.teams.filterNot { it.key == team.key })
            else c.copy(teams = c.teams + team)
        }
    }

    /** "Remind me" on a match not started yet: the best found channel's programme reminder, else a notification. */
    fun remind(match: Match, channels: List<WatchOption>) = viewModelScope.launch {
        alerts.remind(settings.activeProfileIdNow(), match, channels, config.first().reminderLeadMinutes)
    }

    /** A row's bell: "Remind me" with the channel Find channels already found for [match], if any. */
    fun remindFound(match: Match) = viewModelScope.launch { remind(match, channelsFound(match)) }

    val lastPlayedChannelId: Long? get() = playback.lastPlayedChannelId

    /** A channel is played from [match]: the player then offers its other [channels], and the play counts toward suggestions. */
    fun playedFrom(match: Match, channels: List<WatchOption>, playing: ChannelEntity) {
        playback.lastPlayedChannelId = playing.id
        playback.start(match, channels)
        viewModelScope.launch {
            settings.updateSportsConfig(settings.activeProfileIdNow()) { SportsMemory.recordPlay(it, match) }
        }
    }

    /** [match]'s channels if Find channels already ran for it (the hub's Remind me uses one); never searches. */
    suspend fun channelsFound(match: Match): List<WatchOption> {
        val c = config.first()
        val options = watchReader.found(match) { SportsMemory.rememberedFor(c, it) } ?: return emptyList()
        return shownOf(options, c)
    }

    companion object {
        private const val FIND_AHEAD_MS = 48 * 60 * 60_000L
        private const val WHERE_AGAIN_MS = 5 * 60_000L

        /** Matches a page looks channels up for: more than it shows without scrolling far. */
        private const val WHERE_MAX = 24

        /** With "On my channels" on, every match of a day: a match not looked up would be left out. */
        const val WHERE_ALL = 120
        private const val HOME_ROW_DELAY_MS = 3_000L
        private const val MATCH_WAIT_MS = 10_000L

        fun reminderKey(startMs: Long, title: String) = "$startMs|$title"
    }
}
