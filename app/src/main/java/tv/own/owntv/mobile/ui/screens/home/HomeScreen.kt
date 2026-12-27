package tv.own.owntv.mobile.ui.screens.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import tv.own.owntv.core.model.HomeTrendingStyle
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.platform.LocalDensity
import tv.own.owntv.mobile.ui.nav.windowHeightDp
import tv.own.owntv.mobile.ui.shell.LocalHomeChrome
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.SharedFlow
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.database.dao.TrendingDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.mobile.ui.components.shownLogoUrl
import tv.own.owntv.core.home.HeroItem
import tv.own.owntv.core.home.HomeFeed
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.home.homeKey
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.model.HomeLiveRowMode
import tv.own.owntv.core.model.HomeRow
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.picks.HomeSection
import tv.own.owntv.mobile.picks.PickRow
import tv.own.owntv.mobile.picks.PickedTitle
import tv.own.owntv.mobile.ui.components.ChannelLogoImage
import tv.own.owntv.mobile.ui.components.ContentActionsMenu
import tv.own.owntv.mobile.ui.components.ContentTarget
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.components.rememberClockTick
import tv.own.owntv.mobile.ui.components.titlePoster
import tv.own.owntv.mobile.ui.player.rememberResumeGate
import tv.own.owntv.mobile.ui.screens.ObeyScrollToTop
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StagePoster
import tv.own.owntv.mobile.ui.stage.StageStill
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageClickable
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * RbzTV's Home: the film or show left last as a cover across the top (when there is one), the last channel,
 * the user's channels as tiles, then the rest of Keep watching. The other rows of Settings › Home follow in the user's order, hidden by the same choices; the
 * two channel rows are the tiles. A tap resumes rather than opens. A long press is the item's sheet.
 */
@Composable
fun HomeScreen(
    scrollToTop: SharedFlow<String>,
    onOpenChannel: (Long) -> Unit,
    onOpenMovie: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onPlayerOpened: () -> Unit,
    onOpenSearch: (String) -> Unit,
    onOpenMatch: (tv.own.owntv.core.sports.model.Match) -> Unit,
    /** Every nominated film, by ceremony. */
    onOpenOscars: () -> Unit,
    /** The TV tab: "See all", and where a channel is made a favourite. */
    onOpenLive: () -> Unit,
    modifier: Modifier = Modifier,
    vm: HomeViewModel = koinViewModel(),
    sportsVm: tv.own.owntv.mobile.ui.screens.sports.SportsViewModel = koinViewModel(),
) {
    val feed by vm.feed.collectAsStateWithLifecycle()
    val favoriteChannels by vm.favoriteChannels.collectAsStateWithLifecycle()
    val favoriteMovies by vm.favoriteMovies.collectAsStateWithLifecycle()
    val favoriteSeries by vm.favoriteSeries.collectAsStateWithLifecycle()
    val trendingExtras by vm.trendingExtras.collectAsStateWithLifecycle()
    val heroBackdrops by vm.heroBackdrops.collectAsStateWithLifecycle()
    val movieProgress by vm.movieProgress.collectAsStateWithLifecycle()
    val seriesProgress by vm.seriesProgress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val onAir by vm.onAir.collectAsStateWithLifecycle()
    val picks by vm.picks.collectAsStateWithLifecycle()
    val pickRows by vm.pickRows.collectAsStateWithLifecycle()

    var menuFor by remember { mutableStateOf<ContentTarget?>(null) }
    var trendingMenu by remember { mutableStateOf<TrendingHomeItem?>(null) }
    var bulkDownload by remember { mutableStateOf<tv.own.owntv.mobile.ui.components.BulkDownloadAsk?>(null) }
    val downloadsAllowed by org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>().activeDownloadsAllowed
        .collectAsStateWithLifecycle(true)
    // A show downloads every episode, so it asks first with the count; a film starts at once.
    fun download(type: MediaType, id: Long) {
        if (type == MediaType.SERIES) vm.countEpisodes(id) { n -> bulkDownload = tv.own.owntv.mobile.ui.components.BulkDownloadAsk(n) { vm.download(type, id) } }
        else vm.download(type, id)
    }
    var infoFor by remember { mutableStateOf<TrendingHomeItem?>(null) }

    // Continue watching and the hero both start something part-watched, so both go through the
    // Resume playback setting rather than silently jumping to where the user left off.
    val resumeGate = rememberResumeGate()

    // Coming back from a film is exactly when "continue watching" is out of date.
    LaunchedEffect(Unit) { vm.refresh() }

    val listState = rememberLazyListState()
    listState.ObeyScrollToTop(route = MobileHomeRoute, scrollToTop = scrollToTop)

    // Null is the feed still being read, not an empty one: a spinner, not a false empty state.
    val state = feed ?: run {
        HomeSkeleton(modifier)
        return
    }
    // Computed once per feed: hasContent walks each row's loaded items.
    // The Sports row's matches, asked for only while the row is switched on (no request otherwise).
    val sportsCards = if (HomeRow.LIVE_SPORTS in state.config.visibleOrder) sportsVm.homeRow.collectAsStateWithLifecycle().value else emptyList()
    val sportsConfig by sportsVm.sportsConfig.collectAsStateWithLifecycle()
    LaunchedEffect(sportsCards) { sportsVm.showWhere(sportsCards) }
    val sportsOn = if (sportsCards.isEmpty()) emptyMap() else sportsVm.where.collectAsStateWithLifecycle().value
    val lastChannel = state.recentLive.firstOrNull()
    LaunchedEffect(lastChannel?.id) { lastChannel?.let(vm::loadOnAir) }
    val myChannels = remember(state) { state.favoriteLive.ifEmpty { state.recentLive.drop(1) }.take(HOME_CHANNELS) }
    // Films and shows only: the channel left last is the card above.
    val watching = remember(state) { state.heroItems.filterNot { it is HeroItem.LiveHero } }
    // The first of them is the cover, when it has a picture and the screen is tall enough to spare the room.
    val coverItem = watching.firstOrNull()?.takeIf { HomeRow.HERO in state.config.visibleOrder && windowHeightDp() >= COVER_MIN_HEIGHT }
    val coverPicture = coverItem?.let { heroPicture(it, heroBackdrops) }
    val cover = coverItem?.takeIf { coverPicture != null }
    val moreWatching = if (cover != null) watching.drop(1) else watching
    // The picture ends exactly where the cover does, whatever the title's lines and the text size. Scrolling only
    // brings that edge up, so the lowest it has been is where it rests.
    var coverBottom by remember(cover?.homeKey) { mutableStateOf(0.dp) }
    val homeChrome = LocalHomeChrome.current
    DisposableEffect(homeChrome) { onDispose { homeChrome?.backdropUrl = null } }
    SideEffect {
        homeChrome?.backdropUrl = coverPicture.takeIf { cover != null }
        homeChrome?.backdropHeight = coverBottom.takeIf { it > 0.dp } ?: COVER_HEIGHT
        homeChrome?.backdropAlignment = BiasAlignment(0f, -0.4f)
    }
    // The picture leaves with the page: it fades as the cover scrolls away.
    val fadePx = with(LocalDensity.current) { 300.dp.toPx() }
    LaunchedEffect(homeChrome, listState) {
        snapshotFlow { if (listState.firstVisibleItemIndex > 0) 0f else 1f - listState.firstVisibleItemScrollOffset / fadePx }
            .collect { homeChrome?.backdropAlpha = it.coerceIn(0f, 1f) }
    }
    val rows = remember(state, sportsCards.isEmpty(), moreWatching.isEmpty(), picks, pickRows) {
        fun isShown(it: HomeRow): Boolean = it in state.config.visibleOrder &&
            when (it) {
                HomeRow.LIVE_SPORTS -> sportsCards.isNotEmpty()
                HomeRow.HERO -> moreWatching.isNotEmpty()
                HomeRow.RECENT_CHANNELS, HomeRow.FAVORITE_CHANNELS -> false
                else -> state.hasContent(it)
            }
        val shown = listOf(HomeSection.Core(HomeRow.TRENDING)) + HomeSection.arrange(state.config.settingsRows, pickRows.order)
        shown.filter {
            when (it) {
                is HomeSection.Core -> isShown(it.row)
                is HomeSection.Pick -> it.row !in pickRows.hidden && picks[it.row].orEmpty().size >= TrendingDao.MIN_ELIGIBLE_ITEMS
            }
            // Keep watching leads.
        }.sortedBy { if (it == HomeSection.Core(HomeRow.HERO)) 0 else 1 }
    }

    // While a large playlist keeps loading after setup, a short or empty Home says so rather than
    // reading as broken. Trending is promised only while its row is switched on.
    val loadingTitles by vm.libraryLoadingTitles.collectAsStateWithLifecycle()
    val preparing by vm.preparing.collectAsStateWithLifecycle()
    val noTrending = HomeRow.TRENDING in state.config.visibleOrder && state.trendingItems.size < TrendingDao.MIN_ELIGIBLE_ITEMS
    val preparingNow = preparing?.takeIf { noTrending && it.total > 0 }
    val loadingNote: (@Composable () -> Unit)? = if (preparingNow != null) {
        { PreparingHero(preparingNow) }
    } else if (loadingTitles > 0 && state.trendingItems.size < TrendingDao.MIN_ELIGIBLE_ITEMS) {
        { LibraryLoadingNote(loadingTitles, trendingOn = HomeRow.TRENDING in state.config.visibleOrder) }
    } else {
        null
    }
    if (rows.isEmpty() && cover == null && lastChannel == null && myChannels.isEmpty()) {
        Column(modifier.fillMaxSize()) {
            if (preparingNow != null) Spacer(Modifier.height(12.dp))
            loadingNote?.invoke()
            HomeMessage(stringResource(R.string.home_start_watching), stringResource(R.string.home_continue_empty), Modifier.weight(1f))
        }
        return
    }

    val trending = state.trendingItems
    val activate: (TrendingHomeItem) -> Unit = { item ->
        vm.activateTrending(item, onPlayerOpened, onOpenSeries) {
            Toast.makeText(context, R.string.home_trending_unavailable, Toast.LENGTH_SHORT).show()
        }
    }
    fun isFavourite(item: TrendingHomeItem) = when (item) {
        is TrendingHomeItem.Movie -> item.movie.id in favoriteMovies
        is TrendingHomeItem.Series -> item.series.id in favoriteSeries
    }
    fun TrendingHomeItem.typeAndId() = when (this) {
        is TrendingHomeItem.Movie -> MediaType.MOVIE to movie.id
        is TrendingHomeItem.Series -> MediaType.SERIES to series.id
    }
    val now by rememberClockTick()
    val playWatching: (HeroItem) -> Unit = { item ->
        when (item) {
            is HeroItem.LiveHero -> onOpenChannel(item.channel.id)
            is HeroItem.MovieHero -> resumeGate(item.seekToMs) { vm.playMovie(item.movie.id, it, onPlayerOpened) }
            is HeroItem.SeriesHero -> resumeGate(item.seekToMs) { vm.playEpisode(item.episode.id, it, onPlayerOpened) }
        }
    }
    val addChannelHint = stringResource(R.string.rbz_add_channel_hint)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        cover?.let { item ->
            item("cover") {
                WatchingCover(
                    item = item,
                    onPlay = { playWatching(item) },
                    onDetails = {
                        when (item) {
                            is HeroItem.MovieHero -> onOpenMovie(item.movie.id)
                            is HeroItem.SeriesHero -> onOpenSeries(item.series.id)
                            is HeroItem.LiveHero -> onOpenChannel(item.channel.id)
                        }
                    },
                    onMenu = { menuFor = item.menuTarget() },
                    onBottom = { if (it > coverBottom) coverBottom = it },
                )
            }
        }
        loadingNote?.let { note -> item("library-loading") { note() } }
        lastChannel?.let { channel ->
            item("last-channel") {
                LastChannelCard(
                    channel = channel, now = onAir, nowMs = now, quiet = cover != null,
                    onPlay = { onOpenChannel(channel.id) },
                    onMenu = { menuFor = channel.menuTarget() },
                )
            }
        }
        item("my-channels") {
            Column {
                RowHeading(stringResource(R.string.rbz_my_channels), link = stringResource(R.string.rbz_see_all), onLink = onOpenLive)
                ChannelGrid(
                    myChannels, onOpen = { onOpenChannel(it.id) }, onMenu = { menuFor = it.menuTarget() },
                    onAdd = {
                        Toast.makeText(context, addChannelHint, Toast.LENGTH_LONG).show()
                        onOpenLive()
                    },
                )
            }
        }
        rows.forEach { section ->
            item(section.key) {
                if (section is HomeSection.Pick) PosterRow(
                    title = stringResource(section.row.title),
                    posters = picks[section.row].orEmpty().map { it.poster(if (it.type == MediaType.MOVIE) movieProgress[it.itemId] else seriesProgress[it.itemId]) },
                    onOpen = { if (it.type == MediaType.MOVIE) onOpenMovie(it.id) else onOpenSeries(it.id) },
                    onMenu = { menuFor = it },
                    onSeeAll = onOpenOscars.takeIf { section.row == PickRow.OSCARS },
                )
                if (section is HomeSection.Core) when (val row = section.row) {
                    HomeRow.TRENDING -> if (state.config.trendingStyle == HomeTrendingStyle.HERO) {
                        var shownIndex by rememberSaveable(trending.size) { mutableIntStateOf(0) }
                        val index = shownIndex.coerceIn(0, trending.lastIndex)
                        val item = trending[index]
                        LaunchedEffect(item) { vm.resolveTrendingExtras(item) }
                        Column {
                            RowHeading(stringResource(R.string.home_row_now_trending))
                            TrendingHero(
                                items = trending,
                                activeIndex = index,
                                onIndexChange = { shownIndex = it },
                                extras = trendingExtras[item.stableKey] ?: HomeViewModel.TrendingExtras(),
                                seasonCount = (item as? TrendingHomeItem.Series)?.let { state.trendingSeasonCounts[it.series.id] },
                                favourite = isFavourite(item),
                                unavailable = false,
                                paused = trendingMenu != null || infoFor != null || menuFor != null,
                                topGap = 0.dp,
                                onPlay = { activate(item) },
                                onVersions = { onOpenSearch(item.snapshot.canonicalTitle) },
                                onInfo = { infoFor = item },
                                onFavourite = { item.typeAndId().let { (type, id) -> vm.toggleFavorite(type, id) } },
                                onMenu = { trendingMenu = item },
                                // The next title comes by itself: a shorter plot must not pull the page up.
                                modifier = Modifier.heightIn(min = TRENDING_CARD_HEIGHT),
                                picture = {
                                    AsyncImage(
                                        model = trendingBackdrop(item),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .padding(bottom = 14.dp)
                                            .widthIn(max = 520.dp)
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(LocalStagePalette.current.cardSolid),
                                    )
                                },
                            )
                        }
                    } else TrendingPosters(
                        items = trending,
                        topGap = 0.dp,
                        withTitle = false,
                        onShown = {},
                        onActivate = activate,
                        onMenu = { trendingMenu = it },
                    )
                    HomeRow.HERO -> KeepWatchingRow(
                        title = stringResource(R.string.home_row_keep_watching),
                        items = moreWatching,
                        backdrops = heroBackdrops,
                        nowMs = now,
                        onPlay = playWatching,
                        onMenu = { menuFor = it.menuTarget() },
                    )
                    // The tiles above.
                    HomeRow.RECENT_CHANNELS, HomeRow.FAVORITE_CHANNELS -> Unit
                    HomeRow.FAVORITE_MOVIES -> PosterRow(
                        title = stringResource(R.string.home_row_favorite_movies),
                        posters = state.favoriteMovies.map { m ->
                            HomePoster(ContentTarget(MediaType.MOVIE, m.id, m.name, m.posterUrl), m.posterUrl, m.rating, m.year, progress = movieProgress[m.id])
                        },
                        onOpen = { onOpenMovie(it.id) },
                        onMenu = { menuFor = it },
                    )
                    HomeRow.FAVORITE_SERIES -> PosterRow(
                        title = stringResource(R.string.home_row_favorite_series),
                        posters = state.favoriteSeries.map { s ->
                            HomePoster(ContentTarget(MediaType.SERIES, s.id, s.name, s.posterUrl), s.posterUrl, s.rating, s.year, progress = seriesProgress[s.id])
                        },
                        onOpen = { onOpenSeries(it.id) },
                        onMenu = { menuFor = it },
                    )
                    HomeRow.CONTINUE_MOVIES -> ContinueRow(
                        title = stringResource(R.string.home_row_continue_movies),
                        items = state.continueMovies,
                        type = MediaType.MOVIE,
                        onPlay = { item -> resumeGate(item.positionMs) { vm.playMovie(item.sourceItemId, it, onPlayerOpened) } },
                        onMenu = { menuFor = it },
                    )
                    HomeRow.CONTINUE_SERIES -> ContinueRow(
                        title = stringResource(R.string.home_row_continue_series),
                        items = state.continueSeries,
                        type = MediaType.SERIES,
                        onPlay = { item -> resumeGate(item.positionMs) { vm.playEpisode(item.targetItemId, it, onPlayerOpened) } },
                        onMenu = { menuFor = it },
                    )
                    // Sports: followed matches live or within the hour, in the user's
                    // order; a tap opens the match, where its channels are found.
                    HomeRow.LIVE_SPORTS -> Column {
                        Text(
                            stringResource(R.string.sports_title), style = stageText(17f, 800), color = LocalStagePalette.current.text,
                            modifier = Modifier.padding(start = 14.dp, bottom = 8.dp),
                        )
                        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(sportsCards, key = { it.key }) { m ->
                                val options = sportsOn[m.key].orEmpty()
                                val on = tv.own.owntv.mobile.ui.screens.sports.MatchChannels.certain(options)
                                tv.own.owntv.mobile.ui.screens.sports.MatchCard(
                                    m, featured = false, config = sportsConfig, reminded = false,
                                    onClick = { onOpenMatch(m) }, onLongClick = { onOpenMatch(m) }, on = on,
                                    onWatch = on?.takeIf { tv.own.owntv.mobile.ui.screens.sports.MatchChannels.canWatch(m, System.currentTimeMillis()) }
                                        ?.let { o -> { sportsVm.playedFrom(m, options, o.channel); onOpenChannel(o.channel.id) } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    trendingMenu?.let { item ->
        val (type, id) = item.typeAndId()
        TrendingMenuSheet(
            item = item,
            versions = trendingExtras[item.stableKey]?.versions ?: 1,
            favourite = isFavourite(item),
            onPlay = { activate(item) },
            onVersions = { onOpenSearch(item.snapshot.canonicalTitle) },
            onFavourite = { vm.toggleFavorite(type, id) },
            onDownload = if (downloadsAllowed) ({ download(type, id) }) else null,
            onInfo = { infoFor = item },
            onDismiss = { trendingMenu = null },
        )
    }
    infoFor?.let { item ->
        LaunchedEffect(item) { vm.resolveTrendingExtras(item) }
        TrendingInfoSheet(
            item = item,
            genres = trendingExtras[item.stableKey]?.genres.orEmpty(),
            seasonCount = (item as? TrendingHomeItem.Series)?.let { state.trendingSeasonCounts[it.series.id] },
            preferredLanguage = state.trendingPreferredLanguage,
            resolveDetails = vm::resolveTrendingDetails,
            onDismiss = { infoFor = null },
        )
    }
    menuFor?.let { target ->
        ContentActionsMenu(
            target = target,
            isFavorite = target.id in when (target.type) {
                MediaType.LIVE -> favoriteChannels
                MediaType.MOVIE -> favoriteMovies
                else -> favoriteSeries
            },
            onToggleFavorite = { vm.toggleFavorite(target.type, target.id) },
            onDownload = { download(target.type, target.id) },
            onHide = { vm.hide(target.type, target.id) },
            onDismiss = { menuFor = null },
        )
    }
    bulkDownload?.let { tv.own.owntv.mobile.ui.components.BulkDownloadConfirm(it) { bulkDownload = null } }
}

/** The detailed trending card with a two-line title and three lines of plot, on a phone. */
private val TRENDING_CARD_HEIGHT = 480.dp

/** A row with nothing in it is not drawn at all — an empty heading is worse than one row fewer. */
private fun HomeFeed.hasContent(row: HomeRow): Boolean = when (row) {
    // The television's own `rowHasData`, rule for rule. Trending needs enough titles to be worth a row,
    // and the two live rows in On now mode are decided by the guide, not the card list.
    HomeRow.TRENDING -> trendingItems.size >= TrendingDao.MIN_ELIGIBLE_ITEMS
    HomeRow.HERO -> heroItems.isNotEmpty()
    HomeRow.RECENT_CHANNELS -> when (config.recentLiveMode) {
        HomeLiveRowMode.CARDS -> recentLive.isNotEmpty()
        HomeLiveRowMode.ON_NOW -> recentGuide.hasContent
    }
    HomeRow.FAVORITE_CHANNELS -> when (config.favoriteLiveMode) {
        HomeLiveRowMode.CARDS -> favoriteLive.isNotEmpty()
        HomeLiveRowMode.ON_NOW -> favoriteGuide.hasContent
    }
    HomeRow.FAVORITE_MOVIES -> favoriteMovies.isNotEmpty()
    HomeRow.FAVORITE_SERIES -> favoriteSeries.isNotEmpty()
    HomeRow.CONTINUE_MOVIES -> continueMovies.isNotEmpty()
    HomeRow.CONTINUE_SERIES -> continueSeries.isNotEmpty()
    // Decided by the Sports row's own matches, in HomeScreen.
    HomeRow.LIVE_SPORTS -> false
}

/** A half-watched episode's menu is its show's: the show is what can be favourited or hidden. */
private fun HeroItem.menuTarget(): ContentTarget = when (this) {
    is HeroItem.MovieHero -> ContentTarget(MediaType.MOVIE, movie.id, movie.name, movie.posterUrl)
    is HeroItem.SeriesHero -> ContentTarget(MediaType.SERIES, series.id, series.name, series.posterUrl)
    is HeroItem.LiveHero -> channel.menuTarget()
}

private fun ChannelEntity.menuTarget() = ContentTarget(MediaType.LIVE, id, name, shownLogoUrl)

/**
 * A row's heading (`17 / 800`), with the dim word after it — the count ("Keep watching 5") or the live
 * rows' mode ("On now", 12 / 700), which switches the mode when tapped.
 */
@Composable
private fun RowHeading(
    title: String,
    count: Int? = null,
    mode: String? = null,
    onMode: (() -> Unit)? = null,
    /** At the far end, in the accent: where the row's whole list is. */
    link: String? = null,
    onLink: () -> Unit = {},
) {
    val palette = LocalStagePalette.current
    val interaction = remember { MutableInteractionSource() }
    Row(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = stageText(17f, 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline().weight(1f, fill = link != null))
        count?.let { Text(formatCount(it), style = stageText(13f, 800), color = palette.dim, modifier = Modifier.alignByBaseline()) }
        mode?.let {
            Text(it, style = stageText(12f, 700), color = palette.dim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline().stageClickable(interaction, onMode, null))
        }
        link?.let {
            Text(
                it, style = stageText(13f, 700), color = stageAccent.accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alignByBaseline().stageClickable(interaction, onLink, null),
            )
        }
    }
}

/**
 * Keep watching: 190 dp 16:9 stills with the watch progress, the title (12.5 / 700) and its
 * line. The still is the best picture there is; a channel is its logo on the dark card, no white tile.
 */
@Composable
private fun KeepWatchingRow(
    title: String,
    items: List<HeroItem>,
    backdrops: Map<String, String>,
    nowMs: Long,
    onPlay: (HeroItem) -> Unit,
    onMenu: (HeroItem) -> Unit,
) {
    val palette = LocalStagePalette.current
    Column {
        RowHeading(title, count = items.size.takeIf { it > 1 })
        // One alone fills the width rather than leaving half a row empty.
        items.singleOrNull()?.takeIf { it !is HeroItem.LiveHero }?.let { only ->
            WatchingCard(only, heroPicture(only, backdrops), nowMs, onPlay = { onPlay(only) }, onMenu = { onMenu(only) })
            return@Column
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 18.dp)) {
            items(items, key = { it.homeKey }) { item ->
                val interaction = remember { MutableInteractionSource() }
                Column(Modifier.width(190.dp).stageClickable(interaction, { onPlay(item) }, { onMenu(item) })) {
                    val progress = item.durationMs.takeIf { it > 0 && item.positionMs > 0 }?.let { item.positionMs.toFloat() / it }
                    when (item) {
                        is HeroItem.LiveHero -> StageStill(imageUrl = null) {
                            ChannelLogoImage(
                                url = item.channel.shownLogoUrl,
                                orUrl = item.channel.logoUrl,
                                fallback = { StageIcon(MobileIcons.LiveTv, 28.dp, palette.dim) },
                                modifier = Modifier.align(Alignment.Center).fillMaxHeight(0.52f).fillMaxWidth(0.6f),
                            )
                        }
                        is HeroItem.MovieHero -> StageStill(
                            imageUrl = heroPicture(item, backdrops),
                            progress = progress,
                        )
                        is HeroItem.SeriesHero -> StageStill(
                            imageUrl = heroPicture(item, backdrops),
                            progress = progress,
                        )
                    }
                    Text(
                        item.shownTitle,
                        style = stageText(12.5f, 700),
                        color = palette.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    keepWatchingLine(item, nowMs)?.let {
                        Text(it, style = stageText(11f, 500), color = palette.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** A poster on a Home row: what it is, its picture and rating, and how far in (0..1) it has been watched. */
private data class HomePoster(val target: ContentTarget, val posterUrl: String?, val rating: Double?, val year: Int?, val progress: Float?, val won: Boolean? = null)

private fun PickedTitle.poster(progress: Float?) = HomePoster(ContentTarget(type, itemId, name, posterUrl), posterUrl, rating, year, progress, oscar?.won)

/**
 * Favourite films or shows: 104 dp posters with the rating, the watch progress and ✓ once watched
 * to the end (for a show, the episode watched last). A tap opens the title's page.
 */
@Composable
private fun PosterRow(
    title: String,
    posters: List<HomePoster>,
    onOpen: (ContentTarget) -> Unit,
    onMenu: (ContentTarget) -> Unit,
    /** Where the whole list is, when the row holds only the first of it. */
    onSeeAll: (() -> Unit)? = null,
) {
    Column {
        if (onSeeAll != null) RowHeading(title, link = stringResource(R.string.rbz_see_all), onLink = onSeeAll)
        else RowHeading(title, count = posters.size)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 18.dp)) {
            items(posters, key = { it.target.id }) { poster ->
                val watched = (poster.progress ?: 0f) >= WATCHED_FRACTION
                StagePoster(
                    imageUrl = titlePoster(poster.target.type, poster.target.title, poster.year, poster.posterUrl),
                    fallbackUrl = poster.posterUrl,
                    title = poster.target.title,
                    rating = poster.rating?.takeIf { it > 0 }?.let { formatRating(it) },
                    watched = watched,
                    progress = poster.progress?.takeIf { it > 0f && !watched },
                    badge = poster.won?.let { stringResource(oscarBadge(it)) },
                    badgeGold = poster.won == true,
                    onClick = { onOpen(poster.target) },
                    onLongClick = { onMenu(poster.target) },
                    modifier = Modifier.width(PosterWidth),
                )
            }
        }
    }
}

/** Films or episodes left half-watched: posters with the bar showing how far in. A tap resumes. */
@Composable
private fun ContinueRow(
    title: String,
    items: List<LauncherContinuationItem>,
    type: MediaType,
    onPlay: (LauncherContinuationItem) -> Unit,
    onMenu: (ContentTarget) -> Unit,
) {
    Column {
        RowHeading(title, count = items.size)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 18.dp)) {
            items(items, key = { it.stableKey }) { item ->
                StagePoster(
                    imageUrl = titlePoster(type, item.containerTitle ?: item.title, null, item.posterUrl),
                    fallbackUrl = item.posterUrl,
                    title = item.title,
                    subtitle = item.subtitle,
                    progress = item.durationMs.takeIf { it > 0 && item.positionMs > 0 }?.let { item.positionMs.toFloat() / it },
                    onClick = { onPlay(item) },
                    // The menu is about the film or the show, so a half-watched episode names its series.
                    onLongClick = { onMenu(ContentTarget(type, item.sourceItemId, item.containerTitle ?: item.title, item.posterUrl)) },
                    modifier = Modifier.width(PosterWidth),
                )
            }
        }
    }
}

/** Home with nothing on it: a headline and a line saying what would fill it. */
@Composable
private fun HomeMessage(title: String, body: String, modifier: Modifier = Modifier) {
    val palette = LocalStagePalette.current
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = stageText(20f, 800), color = palette.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = stageText(13.5f, 500), color = palette.muted, textAlign = TextAlign.Center)
    }
}

/** "Loading your library · N titles so far", and — [trendingOn] — when Now Trending will show. */
@Composable
private fun LibraryLoadingNote(titles: Int, trendingOn: Boolean) {
    val palette = LocalStagePalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(
            pluralStringResource(R.plurals.home_library_loading, titles, formatCount(titles)),
            style = stageText(13.5f, 700), color = palette.text,
        )
        if (trendingOn) {
            Text(stringResource(R.string.home_library_loading_trending), style = stageText(12f, 500), color = palette.muted)
        }
    }
}

/** The feed still being read. A quiet spinner, not a blank screen that jumps into a full Home. */
@Composable
private fun HomeSkeleton(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = stageAccent.accent)
    }
}

/** The route this screen answers a "scroll back to the top" tap for. */
private const val MobileHomeRoute = "home"

/** The Library's rule: watched to 95% is watched. */
private const val WATCHED_FRACTION = 0.95f
