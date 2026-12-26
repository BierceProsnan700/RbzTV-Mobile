package tv.own.owntv.mobile.ui.screens.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import tv.own.owntv.core.categorylock.clearWhenSealed
import tv.own.owntv.core.categorylock.sealedCategoryIds
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.sealsItemIn
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.FavoriteDao
import tv.own.owntv.core.database.dao.LinkedSubtitle
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SeriesSortOrderDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.FavoriteEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.download.DownloadManager
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.model.DownloadStatus
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.EpisodeLoad
import tv.own.owntv.core.repository.SeriesRepository
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.mobile.anime.AnimeLookup
import tv.own.owntv.mobile.anime.AnimeMark
import tv.own.owntv.mobile.anime.AnimePicker
import tv.own.owntv.mobile.anime.AnimeShow
import tv.own.owntv.mobile.anime.ListedEpisode
import tv.own.owntv.mobile.anime.MalAnime
import tv.own.owntv.mobile.anime.MalEpisode
import tv.own.owntv.mobile.series.AiredOrders
import tv.own.owntv.mobile.series.SeasonFixer
import tv.own.owntv.mobile.ui.components.jsonList
import tv.own.owntv.mobile.ui.screens.live.SourceQualities

/**
 * One film or one show, opened.
 *
 * A show's episodes are not in the database until somebody asks for them — Xtream and Stalker hand
 * them over per show, on open — so opening one is a load with a spinner, and re-opening it is not.
 *
 * Which item is being shown is state rather than a constructor argument, so the screen can be told
 * once in a `LaunchedEffect` and the view model needs no parameter injection.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DetailViewModel(
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val favoriteDao: FavoriteDao,
    private val progressDao: ProgressDao,
    private val userDataWriter: tv.own.owntv.core.backup.UserDataWriter,
    private val profileDao: ProfileDao,
    private val settings: SettingsRepository,
    private val seriesRepository: SeriesRepository,
    private val downloadManager: DownloadManager,
    private val tuner: VodTuner,
    private val seriesSortOrderDao: SeriesSortOrderDao,
    private val metadata: MetadataRepository,
    private val subtitleController: SubtitleController,
    private val customize: CustomizationStore,
    /** A Jellyfin film's resume point and watched state, fetched fresh when its page opens. */
    private val jellyfinProgress: tv.own.owntv.core.jellyfin.JellyfinProgress,
    /** The panel's own details for an Xtream film its list left without a plot. */
    private val providerDetails: tv.own.owntv.core.metadata.ProviderMovieDetails,
    private val copies: VodCopies,
    private val animeLookup: AnimeLookup,
    private val seasonFixer: SeasonFixer,
) : ViewModel() {

    private data class Target(val tab: LibraryTab, val id: Long)

    private val target = MutableStateFlow<Target?>(null)
    private val profileId = MutableStateFlow(-1L)

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    /** Why the open show has no episodes when the provider refused or failed the request; null otherwise. */
    private val _episodesFailure = MutableStateFlow<String?>(null)
    val episodesFailure: StateFlow<String?> = _episodesFailure

    /** The season whose episodes are listed. Null until the show has loaded. */
    private val _season = MutableStateFlow<Int?>(null)
    val season: StateFlow<Int?> = _season

    private val _movie = MutableStateFlow<MovieEntity?>(null)

    /** The film, or null on a show. Read once: a catalogue row does not change while it is open. */
    val movie: StateFlow<MovieEntity?> = _movie

    private val _show = MutableStateFlow<SeriesEntity?>(null)

    init {
        // The title's category was just locked (the relock on leaving the app, a profile change): the
        // page stops showing it, as the lists already have.
        viewModelScope.clearWhenSealed(_movie, sealedIds(MediaType.MOVIE)) { it.categoryId }
        viewModelScope.clearWhenSealed(_show, sealedIds(MediaType.SERIES)) { it.categoryId }
    }

    private fun sealedIds(type: MediaType): Flow<Set<Long>> =
        profileId.flatMapLatest { pid -> if (pid < 0) flowOf(emptySet()) else customize.sealedCategoryIds(pid, type) }

    /** Whether the profile may have a title of [categoryId]: not an adult one on a kids profile, nor a locked one the PIN has not opened. */
    private suspend fun allows(profileId: Long, categoryId: Long?): Boolean =
        AdultCategoryClassifier.allows(profileId, categoryId, profileDao, categoryDao) && !customize.sealsCategory(profileId, categoryId)
    val show: StateFlow<SeriesEntity?> = _show

    /**
     * What a title page shows beyond the catalogue row: TMDB's record (title art, genres, cast, trailer, its
     * plot and rating), whether TMDB wins a field, the category by its parsed name, and — on the movie page
     * — a few more titles from that category. The series page uses the first three.
     */
    data class TitlePage(
        val meta: MetadataCacheEntity? = null,
        val tmdbWins: Boolean = false,
        val categoryName: String? = null,
        val more: List<MovieEntity> = emptyList(),
    )

    private val _titlePage = MutableStateFlow(TitlePage())
    val titlePage: StateFlow<TitlePage> = _titlePage

    /** The page arrives in two steps: the category and its titles at once, TMDB when it answers. */
    private suspend fun loadMoviePage(film: MovieEntity) {
        jellyfinProgress.refreshTitle(MediaType.MOVIE, film.id)
        val mode = settings.metadataMode.first()
        val category = film.categoryId?.let { categoryDao.getById(it) }
        val pid = profileId.value
        val more = if (category == null || pid < 0) {
            emptyList()
        } else {
            val cust = customize.observeVisible(pid, MediaType.MOVIE).first()
            movieDao.snapshotByCategoryManual(category.id, pid, CustomizeKeys.category(category), false, MORE_IN_CATEGORY * 3)
                .filter { it.id != film.id && CustomizeKeys.movie(it) !in cust.hiddenItems && !cust.sealsItemIn(it.categoryId) }
                .take(MORE_IN_CATEGORY)
        }
        _titlePage.value = TitlePage(
            tmdbWins = mode.tmdbWins,
            categoryName = category?.let { shortCategoryName(ProviderTags.parse(it.name).name) },
            more = more,
        )
        if (mode.enrich) {
            val meta = runCatching { metadata.resolveMovie(film) }.getOrNull()
            if (target.value == Target(LibraryTab.MOVIES, film.id)) _titlePage.value = _titlePage.value.copy(meta = meta)
        }
    }

    /** The series page's category and TMDB record, in the same two steps. */
    private suspend fun loadSeriesPage(show: SeriesEntity) {
        val mode = settings.metadataMode.first()
        _titlePage.value = TitlePage(
            tmdbWins = mode.tmdbWins,
            categoryName = show.categoryId?.let { categoryDao.getById(it) }?.let { shortCategoryName(ProviderTags.parse(it.name).name) },
        )
        if (mode.enrich) {
            val meta = runCatching { metadata.resolveSeries(show) }.getOrNull()
            if (target.value != Target(LibraryTab.SERIES, show.id)) return
            _titlePage.value = _titlePage.value.copy(meta = meta)
            val genres = jsonList(meta?.genresJson)
            // Rows kept from before TMDB's language was read ask for it once.
            val language = meta?.let { it.originalLanguage ?: runCatching { metadata.originalLanguageOfSeries(show) }.getOrNull() }
            if (!AnimePicker.isAnime(language, genres, _titlePage.value.categoryName)) return
            val name = TitleNormalizer.normalize(MovieName.clean(show.name)).query
            val found = animeLookup.find(name, meta?.title, meta?.tmdbId, meta?.year ?: show.year ?: MovieName.year(show.name))
            if (target.value == Target(LibraryTab.SERIES, show.id)) _anime.value = found
        }
    }

    /** The open show on MyAnimeList; null for anything but anime. */
    private val _anime = MutableStateFlow<AnimeShow?>(null)

    /** The open show and every other entry of the same show ("Show" and "Show [L]"), the open one first. */
    private val showCopies = MutableStateFlow<List<SeriesEntity>>(emptyList())

    private fun showName(id: Long): String = showCopies.value.firstOrNull { it.id == id }?.name.orEmpty()

    /** Every copy of every episode, of every copy of the show. */
    private val storedEpisodes: Flow<List<EpisodeEntity>> = showCopies.flatMapLatest { shows ->
        if (shows.isEmpty()) flowOf(emptyList())
        else combine(combine(shows.map { seriesDao.episodesBySeries(it.id) }) { lists -> lists.toList().flatten() }, AiredOrders.known) { all, orders ->
            all.map { AiredOrders.shown(it, orders) }
        }
    }

    /** [listed] with TMDB's own numbers, which its details are kept and asked by, in the playlist's database. */
    private suspend fun ownNumbers(listed: List<EpisodeEntity>): List<EpisodeEntity> {
        if (listed.none { it.seriesId in AiredOrders.known.value }) return listed
        val stored = listed.map { it.seriesId }.distinct().flatMap { seriesDao.episodesBySeriesOnce(it) }.associateBy { it.id }
        return listed.map { stored[it.id] ?: it }
    }

    private suspend fun ownNumbers(episode: EpisodeEntity): EpisodeEntity =
        if (episode.seriesId in AiredOrders.known.value) seriesDao.getEpisodeById(episode.id) ?: episode else episode

    /** The show's episodes, each once with its copies, the chosen language first. */
    val episodeGroups: StateFlow<List<EpisodeGroup>> = combine(storedEpisodes, EpisodeLanguage.subtitled) { all, subtitled ->
        EpisodeGrouping.group(all, subtitled, ::showName)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Whether the show has both dubbed and subtitled episodes, so a language can be chosen. */
    val bothLanguages: StateFlow<Boolean> = storedEpisodes
        .map { all -> all.isNotEmpty() && isSubtitled(all.first()).let { first -> all.any { isSubtitled(it) != first } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** What a copy's marks are read off: its own name and its show's. */
    private fun markedName(copy: EpisodeEntity): String = copy.name + " " + showName(copy.seriesId)

    fun isSubtitled(copy: EpisodeEntity): Boolean = EpisodeGrouping.isSubtitled(copy, ::showName)

    fun isMarkedDubbed(copy: EpisodeEntity): Boolean = MovieName.isDubbed(markedName(copy))

    /** [copies] as sources whose quality can be measured. */
    fun sourcesOf(copies: List<EpisodeEntity>): List<ChannelEntity> {
        val lists = showCopies.value.associate { it.id to it.sourceId }
        return copies.mapNotNull { c -> lists[c.seriesId]?.let { SourceQualities.sourceOf(c, it) } }
    }

    val episodes: StateFlow<List<EpisodeEntity>> = episodeGroups.map { groups -> groups.map { it.episode } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * How this show's seasons and episodes are presented. Persisted per profile and per series in the
     * database the TV app writes too, so a show reversed on the television opens reversed here.
     *
     * Presentation only: playing on from one episode to the next always follows episode order.
     */
    data class SeriesOrder(val seasonsDescending: Boolean = false, val episodesDescending: Boolean = false)

    val order: StateFlow<SeriesOrder> = combine(target, profileId) { t, pid -> t to pid }
        .flatMapLatest { (t, pid) ->
            if (t?.tab != LibraryTab.SERIES || pid < 0) flowOf(null) else seriesSortOrderDao.observe(pid, t.id)
        }
        .map { row -> row?.let { SeriesOrder(it.seasonsDescending, it.episodesDescending) } ?: SeriesOrder() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SeriesOrder())

    fun setOrder(seasonsDescending: Boolean, episodesDescending: Boolean) {
        val t = target.value ?: return
        viewModelScope.launch {
            val pid = profileId.value.takeIf { it >= 0 } ?: return@launch
            seriesSortOrderDao.setOrder(pid, t.id, seasonsDescending, episodesDescending)
        }
    }

    /** The seasons this show actually has episodes for, in the order the user chose — Specials
     *  (season 0) after the numbered seasons in either order, as on the television. */
    val seasons: StateFlow<List<Int>> = combine(episodes, order) { list, o ->
        val numbers = list.map { it.seasonNumber }.distinct().sorted()
        (if (o.seasonsDescending) numbers.reversed() else numbers).sortedBy { it == 0 }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())


    // --- Download state, so the download button reflects what is actually happening ---
    // The screen only ever asked the manager to start a transfer and then never watched it, which is
    // why the icon never changed. Shaped exactly like the television's MovieViewModel/SeriesViewModel.

    /** Every download row of this profile, keyed by film id — the film's own button reads one entry. */
    val downloadStates: StateFlow<Map<Long, DownloadEntity>> = profileId
        .flatMapLatest { pid -> if (pid < 0) flowOf(emptyList()) else downloadManager.observe(pid) }
        .map { list -> list.filter { it.mediaType == MediaType.MOVIE }.associateBy { it.itemId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Episode download rows keyed by episode id — one per episode row and episode sheet. */
    val episodeDownloadStates: StateFlow<Map<Long, DownloadEntity>> = profileId
        .flatMapLatest { pid -> if (pid < 0) flowOf(emptyList()) else downloadManager.observe(pid) }
        .map { list -> list.filter { it.mediaType == MediaType.EPISODE }.associateBy { it.itemId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Every episode download of the open show — the show-level button's aggregate. */
    val seriesDownloads: StateFlow<List<DownloadEntity>> = showCopies
        .flatMapLatest { shows ->
            if (shows.isEmpty()) flowOf(emptyList())
            else combine(shows.map { downloadManager.observeForSeries(it.id) }) { lists -> lists.toList().flatten() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The rows behind the header button: one film, or every episode of the show. */
    val itemDownloads: StateFlow<List<DownloadEntity>> =
        combine(target, downloadStates, seriesDownloads) { t, movies, episodes ->
            when (t?.tab) {
                LibraryTab.MOVIES -> listOfNotNull(movies[t.id])
                LibraryTab.SERIES -> episodes
                else -> emptyList()
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val isFavorite: StateFlow<Boolean> = combine(target, profileId) { t, pid -> t to pid }
        .flatMapLatest { (t, pid) ->
            if (t == null || pid < 0) flowOf(false) else favoriteDao.isFavorite(pid, t.tab.mediaType(), t.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Where the film was left, for the Resume button. */
    val progress: StateFlow<PlaybackProgressEntity?> = combine(target, profileId) { t, pid -> t to pid }
        .flatMapLatest { (t, pid) ->
            if (t?.tab != LibraryTab.MOVIES || pid < 0) flowOf(null)
            else progressDao.observe(pid, MediaType.MOVIE, t.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Where each episode was left — the bar under the episode rows. */
    val episodeProgress: StateFlow<Map<Long, PlaybackProgressEntity>> =
        combine(showCopies, profileId) { shows, pid -> shows to pid }
            .flatMapLatest { (shows, pid) ->
                if (shows.isEmpty() || pid < 0) flowOf(emptyList())
                else combine(shows.map { progressDao.observeSeriesEpisodeProgress(pid, it.id) }) { lists -> lists.toList().flatten() }
            }
            .combine(episodeGroups) { rows, groups -> EpisodeGrouping.progress(groups, rows) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Episodes counted as finished: ≥95 % watched, which is also what "mark watched" writes. */
    val completedIds: StateFlow<Set<Long>> = episodeProgress
        .map { prog -> prog.values.filter { it.isFinished() }.map { it.itemId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /**
     * What the "Next up" card offers: the episode still in progress, else the one after the last
     * finished, else the first — and nothing at all once the whole show has been watched.
     */
    val nextUpId: StateFlow<Long?> = combine(episodes, episodeProgress) { eps, prog ->
        if (eps.isEmpty()) return@combine null
        val ordered = eps.sortedWith(tv.own.owntv.core.content.EpisodeOrder.episodes)
        val lastWatched = prog.values.maxByOrNull { it.updatedAt } ?: return@combine ordered.first().id
        if (lastWatched.isFinished()) {
            val index = ordered.indexOfFirst { it.id == lastWatched.itemId }
            if (index in 0 until ordered.size - 1) ordered[index + 1].id else null
        } else {
            ordered.firstOrNull { it.id == lastWatched.itemId }?.id
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** "Hide watched" for the episode list. Off on every open, exactly as on the television. */
    private val _hideWatched = MutableStateFlow(false)
    val hideWatched: StateFlow<Boolean> = _hideWatched
    fun setHideWatched(value: Boolean) { _hideWatched.value = value }

    /**
     * Point the screen at an item. For a show this also fetches the episode list if the provider has
     * one to give, and opens on the season of the episode last watched — coming back to a series
     * three seasons in should not mean scrolling back to it every time.
     */
    fun open(tab: LibraryTab, id: Long) {
        if (target.value == Target(tab, id)) return
        target.value = Target(tab, id)
        _season.value = null
        _movie.value = null
        _show.value = null
        showCopies.value = emptyList()
        _episodesFailure.value = null
        _titlePage.value = TitlePage()
        starting.value = false
        _anime.value = null
        fixing?.cancel()
        viewModelScope.launch {
            profileId.value = currentProfileId() ?: -1L
            if (tab == LibraryTab.MOVIES) {
                // A title from a locked category the PIN has not opened does not open (search, a link).
                val film = movieDao.getById(id)?.takeUnless { customize.sealsCategory(profileId.value, it.categoryId) }
                _movie.value = film
                if (film != null) {
                    launch { providerDetails.complete(film).takeIf { it != film }?.let { _movie.compareAndSet(film, it) } }
                    loadMoviePage(film)
                }
                return@launch
            }
            _loading.value = true
            val entity = seriesDao.getSeriesById(id)?.takeUnless { customize.sealsCategory(profileId.value, it.categoryId) }
            _show.value = entity
            if (entity != null) {
                showCopies.value = listOf(entity)
                launch { loadSeriesPage(entity) }
                val others = runCatching { copies.ofShow(entity) }.getOrDefault(emptyList())
                if (target.value != Target(tab, id)) return@launch
                if (others.isNotEmpty()) showCopies.value = listOf(entity) + others
                _episodesFailure.value = (seriesRepository.loadEpisodes(entity) as? EpisodeLoad.Failed)?.reason
                val loads = others.map { other -> launch { runCatching { seriesRepository.loadEpisodes(other) } } }
                fixing = viewModelScope.launch {
                    loads.joinAll()
                    fixSeasons(id)
                }
            }
            _loading.value = false
            val pid = profileId.value
            val lastWatched = if (pid >= 0) showCopies.value.firstNotNullOfOrNull { progressDao.lastWatchedEpisodeId(pid, it.id) } else null
            _season.value = lastWatched?.let { seasonOf(it) }
        }
    }

    private var fixing: Job? = null

    /** Once TMDB has said which show this is, its episodes go to the seasons they belong to, and the page follows. */
    private suspend fun fixSeasons(id: Long) {
        val tmdbId = _titlePage.mapNotNull { it.meta?.tmdbId }.first { it > 0 }
        if (target.value != Target(LibraryTab.SERIES, id)) return
        val shows = showCopies.value.map { it.id }
        val page = _titlePage.value
        val anime = AnimePicker.isAnime(page.meta?.originalLanguage, jsonList(page.meta?.genresJson), page.categoryName)
        if (!seasonFixer.fix(shows, tmdbId, anime) || target.value != Target(LibraryTab.SERIES, id)) return
        val pid = profileId.value
        val lastWatched = if (pid >= 0) shows.firstNotNullOfOrNull { progressDao.lastWatchedEpisodeId(pid, it) } else null
        _season.value = lastWatched?.let { seasonOf(it) }
    }

    /** The season of the episode [id]; null when it is not listed. */
    private suspend fun seasonOf(id: Long): Int? =
        seriesDao.getEpisodeById(id)?.let { AiredOrders.shown(it).seasonNumber }

    fun selectSeason(seasonNumber: Int) {
        _season.value = seasonNumber
    }

    /** Play, from [positionMs]. [onStarted] runs only when the picture is opening here rather than
     *  in another app, which is what decides whether the player screen is worth navigating to. */
    fun play(positionMs: Long, onStarted: () -> Unit) {
        val t = target.value ?: return
        starting.value = true
        viewModelScope.launch {
            val started = when (t.tab) {
                LibraryTab.MOVIES -> tuner.playMovie(t.id, positionMs)
                LibraryTab.SERIES -> firstEpisodeToPlay()?.let { tuner.playEpisode(it, positionMs) } == true
            }
            // Another app that took the film over still has the connection.
            if (!started || tuner.playing.value != null) starting.value = false
            if (started) onStarted()
        }
    }

    private val starting = MutableStateFlow(false)

    /** Whether the film's copies may be read: not beside a film or an episode, nor as one starts, which may be all the account allows. */
    val mayMeasure: Flow<Boolean> = combine(starting, tuner.playing) { starts, playing -> !starts && playing == null }

    fun playEpisode(episodeId: Long, positionMs: Long, onStarted: () -> Unit) {
        viewModelScope.launch { if (tuner.playEpisode(episodeId, positionMs)) onStarted() }
    }

    fun playExternal(episode: EpisodeEntity, onDone: () -> Unit) {
        viewModelScope.launch {
            seriesDao.getSeriesById(episode.seriesId)?.let { tuner.playExternal(it, episode) }
            onDone()
        }
    }

    fun toggleFavorite() {
        val t = target.value ?: return
        viewModelScope.launch {
            val pid = profileId.value.takeIf { it >= 0 } ?: return@launch
            if (isFavorite.value) userDataWriter.removeFavorite(pid, t.tab.mediaType(), t.id)
            else favoriteDao.add(FavoriteEntity(profileId = pid, mediaType = t.tab.mediaType(), itemId = t.id))
        }
    }

    fun setEpisodeWatched(episode: EpisodeEntity, watched: Boolean) {
        viewModelScope.launch {
            val pid = profileId.value.takeIf { it >= 0 } ?: return@launch
            if (watched) {
                progressDao.save(
                    PlaybackProgressEntity(
                        profileId = pid,
                        mediaType = MediaType.EPISODE,
                        itemId = episode.id,
                        positionMs = 1L,
                        durationMs = 1L,
                    ),
                )
            } else {
                // Every copy: the one watched last would answer for the episode again.
                copiesOfEpisode(episode).forEach { userDataWriter.clearProgress(pid, MediaType.EPISODE, it) }
            }
        }
    }

    /**
     * Download the film, or **every episode of the show** — which is what the button has always
     * said, and what the television has always done.
     *
     * It used to take the episodes of the season on screen, and the season on screen is null until
     * either the user taps a season chip or the show has an episode they have already watched. So on
     * a show opened for the first time the filter matched nothing and the button did nothing at all.
     * The episodes are read from the database here rather than from the listed ones, the same way
     * `SeriesViewModel.downloadSeries` does, so what is queued never depends on what is on screen.
     */
    fun download() {
        viewModelScope.launch {
            val pid = profileId.value.takeIf { it >= 0 } ?: return@launch
            val film = movie.value
            if (film != null) {
                if (!allows(pid, film.categoryId)) return@launch
                downloadManager.enqueue(
                    profileId = pid,
                    mediaType = MediaType.MOVIE,
                    itemId = film.id,
                    title = film.name,
                    posterUrl = film.posterUrl,
                    streamUrl = film.streamUrl,
                    relativeDir = MOVIES_DIR,
                    fileName = "${StorageAccess.sanitize(film.name)}." +
                        (film.containerExt ?: StorageAccess.extOf(film.streamUrl)),
                )
                return@launch
            }
            val current = show.value ?: return@launch
            if (!allows(pid, current.categoryId)) return@launch
            toDownload().forEach { downloadEpisode(current, it, pid) }
        }
    }

    private fun copiesOfEpisode(episode: EpisodeEntity): Set<Long> =
        episodeGroups.value.firstOrNull { episode.id in it.ids }?.ids ?: setOf(episode.id)

    /** One copy of each episode, in the chosen language, read from the database; none of an episode already queued or saved. */
    private suspend fun toDownload(): List<EpisodeEntity> {
        val have = seriesDownloads.first().mapTo(HashSet()) { it.itemId }
        val stored = showCopies.value.flatMap { seriesDao.episodesBySeriesOnce(it.id) }.map { AiredOrders.shown(it) }
        return EpisodeGrouping.group(stored, EpisodeLanguage.subtitled.value, ::showName)
            .filter { g -> g.ids.none { it in have } }.map { it.copies.first() }
    }

    /** How many episodes [season] holds, handed to [then] when there are any. */
    fun countSeasonEpisodes(season: Int, then: (Int) -> Unit) {
        viewModelScope.launch {
            toDownload().count { it.seasonNumber == season }.takeIf { it > 0 }?.let(then)
        }
    }

    /** The series page's ⬇: every episode of [season], as the TV's "Download season". */
    fun downloadSeason(season: Int) {
        viewModelScope.launch {
            val pid = profileId.value.takeIf { it >= 0 } ?: return@launch
            val current = show.value ?: return@launch
            if (!allows(pid, current.categoryId)) return@launch
            toDownload().filter { it.seasonNumber == season }.forEach { downloadEpisode(current, it, pid) }
        }
    }

    fun download(episode: EpisodeEntity) {
        viewModelScope.launch {
            val pid = profileId.value.takeIf { it >= 0 } ?: return@launch
            val current = show.value ?: return@launch
            if (!allows(pid, current.categoryId)) return@launch
            downloadEpisode(current, episode, pid)
        }
    }

    /** Start the failed rows over — the button that showed the failure is the one that retries it. */
    fun retryDownloads(rows: List<DownloadEntity>) {
        rows.filter { it.status == DownloadStatus.FAILED }.forEach { downloadManager.retry(it) }
    }

    /** Cancel what is in flight, or remove what has already been saved. Both are one tap, both undoable. */
    fun deleteDownloads(rows: List<DownloadEntity>) {
        rows.forEach { downloadManager.delete(it) }
    }

    private suspend fun downloadEpisode(show: SeriesEntity, episode: EpisodeEntity, profileId: Long) {
        downloadManager.enqueue(
            profileId = profileId,
            mediaType = MediaType.EPISODE,
            itemId = episode.id,
            title = episode.name.takeIf { it.isNotBlank() } ?: show.name,
            posterUrl = show.posterUrl,
            streamUrl = episode.streamUrl,
            relativeDir = episodeDir(show.name, episode.seasonNumber),
            fileName = episodeFileName(
                episode.name,
                episode.episodeNumber,
                episode.containerExt,
                episode.streamUrl,
            ),
        )
    }

    val metadataMode: StateFlow<MetadataMode> = settings.metadataMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MetadataMode.PROVIDER_PLUS_TMDB)

    /**
     * TMDB's record for every episode of the listed season, keyed by episode id — the titles, stills, plots
     * and air dates of the rows. The TV's flow: what is cached at once, and an incomplete
     * season fetched in one request after [SEASON_DWELL_MS], so a show opened by mistake costs nothing and
     * leaving cancels the fetch.
     */
    val seasonMeta: StateFlow<Map<Long, MetadataCacheEntity>> =
        combine(show, episodes, _season, seasons) { series, eps, season, all ->
            val active = season ?: all.firstOrNull()
            series to eps.filter { it.seasonNumber == active }
        }
            .distinctUntilChanged { a, b -> a.first?.id == b.first?.id && a.second.map(::placeOf) == b.second.map(::placeOf) }
            .flatMapLatest { (series, listed) ->
                flow {
                    if (series == null || listed.isEmpty()) {
                        emit(emptyMap())
                        return@flow
                    }
                    val own = ownNumbers(listed)
                    val cached = runCatching { metadata.cachedSeasonEpisodes(series, own) }.getOrDefault(emptyMap())
                    emit(cached)
                    if (cached.size >= listed.size) return@flow
                    delay(SEASON_DWELL_MS)
                    // A season as it aired may lie in several of TMDB's own, and those are fetched by season.
                    val found = own.groupBy { it.seasonNumber }.values.map { part ->
                        runCatching { metadata.resolveSeasonEpisodes(series, part) }.getOrDefault(emptyMap())
                    }
                    emit(cached + found.fold(emptyMap<Long, MetadataCacheEntity>()) { all, some -> all + some })
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private fun placeOf(e: EpisodeEntity) = Triple(e.id, e.seasonNumber, e.episodeNumber)

    /** MyAnimeList's entry for the listed season, and the season's filler and recap episodes by id. */
    data class AnimeSeason(val anime: MalAnime? = null, val marks: Map<Long, AnimeMark> = emptyMap())

    val animeSeason: StateFlow<AnimeSeason> =
        combine(_anime, episodes, _season, seasons, seasonMeta) { anime, eps, season, all, metas ->
            val listed = eps.map { ListedEpisode(it.id, it.seasonNumber, it.episodeNumber, AnimeLookup.dayOf(metas[it.id]?.airDate)) }
            Triple(anime, listed, season ?: all.firstOrNull())
        }
            .distinctUntilChanged()
            .flatMapLatest { (show, all, season) ->
                flow {
                    if (show == null) {
                        emit(AnimeSeason())
                        return@flow
                    }
                    val listed = all.filter { it.season == season }
                    val aired = animeLookup.seasons(show, listed.mapNotNull { it.day })
                    val shown = AnimeSeason(aired.firstOrNull() ?: show.base)
                    emit(shown)
                    if (season == null || season == 0) return@flow
                    // Without a date only the first entry's own numbers can be trusted.
                    val byNumber = AnimePicker.sameNumbers(all, show.base)
                    val entries = aired.ifEmpty { if (byNumber) listOf(show.base) else emptyList() }
                    val known = LinkedHashMap<Int, List<MalEpisode>>()
                    entries.forEach { entry ->
                        animeLookup.episodes(entry).collect { some ->
                            known[entry.id] = some
                            emit(shown.copy(marks = AnimePicker.marks(listed, known.values.flatten(), byNumber && entries == listOf(show.base))))
                        }
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnimeSeason())

    /** Episodes as stills two a row or as rows — the setting the TV's series page writes too. */
    val episodeViewMode: StateFlow<SettingsRepository.VodViewMode> = settings.episodeViewMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsRepository.VodViewMode.LIST)

    fun setEpisodeViewMode(mode: SettingsRepository.VodViewMode) {
        viewModelScope.launch { settings.setEpisodeViewMode(mode) }
    }

    /** The TMDB record for one episode — the still, the plot, the air date. Null when off or unmatched. */
    suspend fun episodeMeta(episode: EpisodeEntity): MetadataCacheEntity? = runCatching {
        show.value?.let { metadata.resolveEpisode(it, ownNumbers(episode)) }
    }.getOrNull()

    /** Forget what TMDB said about this episode, so the next resolve asks again. */
    suspend fun clearEpisodeMeta(episode: EpisodeEntity) {
        show.value?.let { metadata.clearEpisode(it, ownNumbers(episode)) }
    }

    suspend fun downloadedSubtitles(episode: EpisodeEntity): List<LinkedSubtitle> =
        show.value?.let { subtitleController.downloadsForEpisode(it, ownNumbers(episode)) }.orEmpty()

    fun deleteSubtitle(cacheId: Long) {
        viewModelScope.launch { subtitleController.deleteCached(cacheId) }
    }

    /** Play on a show means carry on: the episode left unfinished, else the first one. */
    private suspend fun firstEpisodeToPlay(): Long? {
        val t = target.value ?: return null
        val pid = profileId.value
        val lastWatched = if (pid >= 0) progressDao.lastWatchedEpisodeId(pid, t.id) else null
        return lastWatched ?: episodes.value.minWithOrNull(tv.own.owntv.core.content.EpisodeOrder.episodes)?.id
    }

    private suspend fun currentProfileId(): Long? {
        val preferred = settings.activeProfileId.first()
        return if (preferred >= 0) profileDao.resolveExistingProfileId(preferred) else null
    }
}

/** "More in Disney+ Kids Movies": one row of four. */
private const val MORE_IN_CATEGORY = 4

/** How long a season stays listed before its missing TMDB details are fetched — the TV's grid dwell. */
private const val SEASON_DWELL_MS = 1_000L

internal fun LibraryTab.mediaType() =
    if (this == LibraryTab.MOVIES) MediaType.MOVIE else MediaType.SERIES

/** Finished at 95 %, which is also where the mark-watched marker and the TV app's card sit. */
private fun PlaybackProgressEntity.isFinished(): Boolean =
    durationMs > 0 && positionMs >= (durationMs * 0.95f).toLong()
