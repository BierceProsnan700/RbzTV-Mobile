package tv.own.owntv.mobile.ui.screens.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import okhttp3.OkHttpClient
import org.koin.compose.koinInject
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.MinQuality
import tv.own.owntv.core.sports.SportsCatalog
import tv.own.owntv.core.sports.model.League
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.RaceSession
import tv.own.owntv.core.sports.model.Score
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.sports.Fighters
import tv.own.owntv.mobile.sports.SportKind
import tv.own.owntv.mobile.sports.TeamCrests
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.stageText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The live red: the LIVE dot, a running minute. */
internal val SportsLive = Color(0xFFFF4D4D)

/** The tier colours of the reasons: guide green, event blue, your pick gold. */
internal val TierGuide = Color(0xFF9FE07E)
internal val TierEvent = Color(0xFF7FD3FF)
internal val TierPick = Color(0xFFE7C56A)

/** A team's crest (ESPN's 96 px logo) in a circle, or its abbreviation / initials when there is none. */
@Composable
internal fun Crest(team: Team?, size: Int, sport: Sport? = null) {
    val palette = LocalStagePalette.current
    // ESPN has no picture of many clubs (or sends its grey placeholder): the club's own page may.
    val own = team?.logoUrl?.takeUnless { it.isBlank() || "default-team-logo" in it }
    val missing = own == null && team != null && sport != null && !team.isAthlete
    if (missing) {
        val context = LocalContext.current
        val client = koinInject<OkHttpClient>()
        LaunchedEffect(sport, team.name) { TeamCrests.find(context.applicationContext, client, sport, team.name) }
    }
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(palette.ink.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
    ) {
        val url = own ?: if (missing) TeamCrests.url(sport, team.name) else null
        var broken by remember(url) { mutableStateOf(false) }
        if (url == null || broken) {
            Text(
                team?.abbreviation?.ifBlank { null } ?: initials(team?.shortName.orEmpty()),
                style = stageText(size * 0.3f, 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        } else {
            AsyncImage(model = crestRequest(url), contentDescription = null, onError = { broken = true }, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding((size * 0.1f).dp))
        }
    }
}

/** One side of a fight: the fighter's photo, else the flag of the country, else the initials. */
@Composable
internal fun FighterFaceMark(name: String, size: Int) {
    val palette = LocalStagePalette.current
    val context = LocalContext.current
    val client = koinInject<OkHttpClient>()
    LaunchedEffect(name) { Fighters.find(context.applicationContext, client, name) }
    val face = Fighters.face(name)
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(palette.ink.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
    ) {
        // The small copy, then the picture itself, then the flag.
        var failed by remember(face?.photo) { mutableIntStateOf(0) }
        val photo = face?.photo?.let { listOf(it + Fighters.SMALL, it).getOrNull(failed) }
        if (photo != null) {
            AsyncImage(model = photo, contentDescription = null, onError = { failed++ }, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
        } else {
            val flag = face?.flag
            Text(flag ?: initials(name), style = stageText(size * (if (flag != null) 0.55f else 0.3f), 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Wikimedia serves its pictures to apps that say who they are. */
@Composable
private fun crestRequest(url: String): Any {
    val context = LocalContext.current
    if (!TeamCrests.isWikimedia(url)) return url
    return remember(url) {
        ImageRequest.Builder(context).data(url).httpHeaders(NetworkHeaders.Builder().set("User-Agent", TeamCrests.USER_AGENT).build()).build()
    }
}

/** "J. Sinner" → "JS": an athlete has no crest and no abbreviation. */
private fun initials(name: String): String {
    val words = name.split(' ', '.', '-').filter { it.isNotBlank() }
    return (words.firstOrNull()?.take(1).orEmpty() + words.drop(1).lastOrNull()?.take(1).orEmpty()).uppercase()
}

/** `.pill-live`: the red dot and a caps label ("LIVE", "LIVE · 63'"). */
@Composable
internal fun LiveMark(text: String, textSize: Float = 11f) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(SportsLive))
        if (text.isNotEmpty()) {
            Text(text, style = stageText(textSize, 800, 0.06.em), color = LocalStagePalette.current.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
@ReadOnlyComposable
internal fun sportLabel(sport: Sport): String = stringResource(
    when (sport) {
        Sport.SOCCER -> R.string.sports_sport_soccer
        Sport.BASKETBALL -> R.string.sports_sport_basketball
        Sport.TENNIS -> R.string.sports_sport_tennis
        Sport.CRICKET -> R.string.sports_sport_cricket
        Sport.RACING -> R.string.sports_sport_motorsport
        Sport.HOCKEY -> R.string.sports_sport_hockey
        Sport.FOOTBALL -> R.string.sports_sport_football
        Sport.MMA -> R.string.sports_sport_mma
        Sport.BASEBALL -> R.string.sports_sport_baseball
        Sport.GOLF -> R.string.sports_sport_golf
        Sport.RUGBY -> R.string.sports_sport_rugby
        Sport.RUGBY_LEAGUE -> R.string.sports_sport_rugby_league
        Sport.AUSSIE_RULES -> R.string.sports_sport_aussie_rules
        Sport.VOLLEYBALL -> R.string.sports_sport_volleyball
        Sport.LACROSSE -> R.string.sports_sport_lacrosse
    },
)

/** The chip emoji per sport. */
internal fun sportEmoji(sport: Sport): String = when (sport) {
    Sport.SOCCER -> "⚽"
    Sport.BASKETBALL -> "🏀"
    Sport.TENNIS -> "🎾"
    Sport.CRICKET -> "🏏"
    Sport.RACING -> "🏎"
    Sport.HOCKEY -> "🏒"
    Sport.FOOTBALL -> "🏈"
    Sport.MMA -> "🥊"
    Sport.BASEBALL -> "⚾"
    Sport.GOLF -> "⛳"
    Sport.RUGBY, Sport.RUGBY_LEAGUE, Sport.AUSSIE_RULES -> "🏉"
    Sport.VOLLEYBALL -> "🏐"
    Sport.LACROSSE -> "🥍"
}

@Composable
@ReadOnlyComposable
internal fun guideSportLabel(sport: GuideSport): String = stringResource(
    when (sport) {
        GuideSport.FOOTBALL -> R.string.sports_sport_soccer
        GuideSport.HANDBALL -> R.string.sports_sport_handball
        GuideSport.BASKETBALL -> R.string.sports_sport_basketball
        GuideSport.TENNIS -> R.string.sports_sport_tennis
        GuideSport.ICE_HOCKEY -> R.string.sports_sport_hockey
        GuideSport.MOTORSPORT -> R.string.sports_sport_motorsport
        GuideSport.DARTS -> R.string.sports_sport_darts
        GuideSport.SNOOKER -> R.string.sports_sport_snooker
        GuideSport.CYCLING -> R.string.sports_sport_cycling
        GuideSport.CRICKET -> R.string.sports_sport_cricket
        GuideSport.COMBAT -> R.string.sports_sport_combat
        GuideSport.AMERICAN_FOOTBALL -> R.string.sports_sport_american_football
        GuideSport.BASEBALL -> R.string.sports_sport_baseball
        GuideSport.GOLF -> R.string.sports_sport_golf
        GuideSport.RUGBY -> R.string.sports_sport_rugby
        GuideSport.VOLLEYBALL -> R.string.sports_sport_volleyball
        GuideSport.ATHLETICS -> R.string.sports_sport_athletics
        GuideSport.WINTER -> R.string.sports_sport_winter
        GuideSport.OTHER -> R.string.sports_sport_other
    },
)

/** The sport as finely as the guide tells it: "Boxe", "Skate". */
@Composable
internal fun sportKindLabel(kind: SportKind): String = when (kind) {
    SportKind.ESPORTS -> stringResource(R.string.rbz_sport_esports)
    SportKind.FUTSAL -> stringResource(R.string.rbz_sport_futsal)
    SportKind.BEACH_SOCCER -> stringResource(R.string.rbz_sport_beach_soccer)
    SportKind.FOOTVOLLEY -> stringResource(R.string.rbz_sport_footvolley)
    SportKind.TABLE_TENNIS -> stringResource(R.string.rbz_sport_table_tennis)
    SportKind.BEACH_TENNIS -> stringResource(R.string.rbz_sport_beach_tennis)
    SportKind.PADEL -> stringResource(R.string.rbz_sport_padel)
    SportKind.SKATE -> stringResource(R.string.rbz_sport_skate)
    SportKind.SURF -> stringResource(R.string.rbz_sport_surf)
    SportKind.EXTREME -> stringResource(R.string.rbz_sport_extreme)
    SportKind.WRESTLING -> stringResource(R.string.rbz_sport_wrestling)
    SportKind.BOXING -> stringResource(R.string.rbz_sport_boxing)
    SportKind.AQUATICS -> stringResource(R.string.rbz_sport_aquatics)
    SportKind.GYMNASTICS -> stringResource(R.string.rbz_sport_gymnastics)
    SportKind.EQUESTRIAN -> stringResource(R.string.rbz_sport_equestrian)
    SportKind.POKER -> stringResource(R.string.rbz_sport_poker)
    SportKind.MMA -> stringResource(R.string.sports_sport_mma)
    else -> guideSportLabel(kind.sport)
}

/** The competition's brand name from the catalogue ("Bundesliga"), else ESPN's ("German Bundesliga"). */
internal fun leagueName(m: Match): String = SportsCatalog.league(League.keyOf(m.sport, m.leagueSlug))?.name ?: m.leagueName

/** A catalogue league's name as shown; cricket's one feed is the sport's own word. */
@Composable
internal fun leagueLabel(l: League): String = if (l.key == CRICKET_FEED) stringResource(R.string.sports_sport_cricket) else l.name

internal const val CRICKET_FEED = "cricket/all"

/** A side's score as shown: tennis as its set games ("6 3"), everything else as ESPN's text. */
internal fun scoreText(sport: Sport, score: Score?): String = when {
    score == null -> ""
    sport == Sport.TENNIS && score.periods.isNotEmpty() -> score.periods.joinToString(" ") { it.value.toString() }
    else -> score.text
}

/** The minute while live ("63'", "Set 2", "38.2 ov"), else ESPN's status. */
@Composable
internal fun clockText(m: Match): String {
    val clock = m.clock
    return when {
        m.sport == Sport.TENNIS && clock != null && clock.period > 0 -> stringResource(R.string.sports_set, clock.period)
        m.sport == Sport.CRICKET && clock?.overs != null -> stringResource(R.string.sports_overs, clock.overs!!)
        clock != null && clock.display.isNotBlank() -> clock.display
        else -> m.statusText
    }
}

/** "13:30" in the phone's own 12/24-hour setting. */
@Composable
internal fun timeText(ms: Long): String =
    android.text.format.DateFormat.getTimeFormat(LocalContext.current).format(java.util.Date(ms))

/** The day a match falls on, when it is not today: "Sat" within a week, "Fri 23" beyond it. Null for today. */
internal fun dayOf(ms: Long, locale: Locale, today: LocalDate = LocalDate.now()): String? {
    val date = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    if (date == today) return null
    val pattern = if (date.isBefore(today.plusDays(7))) "EEE" else android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM")
    return DateTimeFormatter.ofPattern(pattern, locale).format(date)
}

/** "Today 13:30" / "Sat 13:30": a kick-off in the user's own words. */
@Composable
internal fun kickOffText(ms: Long): String =
    (dayOf(ms, LocalConfiguration.current.locales[0]) ?: stringResource(R.string.content_epg_today)) + " " + timeText(ms)

/** "Capitão Poço – Atlético Piauiense": a match's two sides by [shownName]; its title when it has none. */
internal fun clubsText(context: android.content.Context, m: tv.own.owntv.core.sports.model.Match): String {
    val home = m.home?.team
    val away = m.away?.team
    if (m.competitors.size < 2 || home == null || away == null) return m.title
    return context.getString(R.string.sports_pair, home.shownName, away.shownName)
}

internal fun isToday(ms: Long): Boolean = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate() == LocalDate.now()

/** The yellow of a followed team's star. */
internal val StarYellow = Color(0xFFFFD166)

/** A racing session's name ("Practice 1", "Race") from ESPN's code in [Match.subtitle]; null for anything else. */
@Composable
@ReadOnlyComposable
internal fun sessionLabel(m: Match): String? = RaceSession.of(m.subtitle)?.let { s ->
    stringResource(
        when (s) {
            RaceSession.PRACTICE_1 -> R.string.sports_session_practice_1
            RaceSession.PRACTICE_2 -> R.string.sports_session_practice_2
            RaceSession.PRACTICE_3 -> R.string.sports_session_practice_3
            RaceSession.SPRINT_QUALIFYING -> R.string.sports_session_sprint_qualifying
            RaceSession.SPRINT -> R.string.sports_session_sprint
            RaceSession.QUALIFYING -> R.string.sports_session_qualifying
            RaceSession.RACE -> R.string.sports_session_race
        },
    )
}

internal fun localDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

/** [date] in the user's language, in the best order for [skeleton] ("EEEdMMM" → "Sat 24 Oct"). */
internal fun dateText(date: LocalDate, locale: Locale, skeleton: String = "EEEdMMM"): String =
    DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)

/** "October 2026", in the user's language. */
internal fun monthTitle(month: java.time.YearMonth, locale: Locale): String =
    DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMMyyyy"), locale).format(month)

/** "23 – 25 Oct" (or one day, "Sat 24 Oct"): the days [matches] cover. Null when empty. */
internal fun rangeText(matches: List<Match>, locale: Locale): String? {
    if (matches.isEmpty()) return null
    val first = localDate(matches.minOf { it.startMs })
    val last = localDate(matches.maxOf { it.startMs })
    if (first == last) return dateText(first, locale)
    // Both ends in full: joining a bare day number to a date reads wrongly where the month comes first ("2 – Nov 7").
    return "${dateText(first, locale, "dMMM")} – ${dateText(last, locale, "dMMM")}"
}

/** [list] in rounds — matches on days next to each other ("6 – 8 Nov") — each headed by the days it covers, in [list]'s order. */
internal fun byRound(list: List<Match>, locale: Locale): List<Pair<String, List<Match>>> {
    val rounds = ArrayList<MutableList<Match>>()
    var lastDay: LocalDate? = null
    for (m in list) {
        val day = localDate(m.startMs)
        if (lastDay == null || kotlin.math.abs(day.toEpochDay() - lastDay.toEpochDay()) > 1) rounds.add(ArrayList())
        rounds.last().add(m)
        lastDay = day
    }
    return rounds.map { ms -> rangeText(ms, locale).orEmpty() to ms }
}

/** Postponed or cancelled: the match will not be played as listed. */
internal val Match.off: Boolean get() = state == MatchState.POSTPONED || state == MatchState.CANCELLED

/** A side's name on a card: the short name, unless ESPN gives only a code ("GHA" in cricket), then the full name. */
internal fun teamLabel(t: Team): String =
    t.shownName

/** A language code as the user's language names it ("DE" → "German"). */
@Composable
internal fun languageName(code: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return Locale.forLanguageTag(code.lowercase()).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
}

@Composable
internal fun qualityLabel(q: MinQuality): String = stringResource(
    when (q) {
        MinQuality.ANY -> R.string.sports_any
        MinQuality.HD -> R.string.sports_quality_hd
        MinQuality.FHD -> R.string.sports_quality_fhd
        MinQuality.UHD -> R.string.sports_quality_uhd
    },
)
