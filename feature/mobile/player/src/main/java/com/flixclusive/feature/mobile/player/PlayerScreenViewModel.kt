package com.flixclusive.feature.mobile.player

import android.content.Context
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.compose.ui.util.fastMapNotNull
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.common.listenTo
import androidx.media3.common.util.UnstableApi
import com.flixclusive.core.common.dispatchers.AppDispatchers
import com.flixclusive.core.common.domain.Async
import com.flixclusive.core.common.locale.UiText
import com.flixclusive.core.common.provider.LoadLinksState
import com.flixclusive.core.database.entity.downloads.DownloadItem
import com.flixclusive.core.database.entity.downloads.DownloadItemState
import com.flixclusive.core.database.entity.provider.MediaLinksWithData
import com.flixclusive.core.database.entity.watched.EpisodeProgress
import com.flixclusive.core.database.entity.watched.MovieProgress
import com.flixclusive.core.database.entity.watched.WatchProgress
import com.flixclusive.core.database.entity.watched.WatchStatus
import com.flixclusive.core.datastore.DataStoreManager
import com.flixclusive.core.datastore.DataStoreManager.Companion.getUserPrefs
import com.flixclusive.core.datastore.DataStoreManager.Companion.getUserPrefsAsFlow
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.datastore.model.user.PlayerPreferences
import com.flixclusive.core.datastore.model.user.SubtitlesPreferences
import com.flixclusive.core.datastore.model.user.UserPreferences
import com.flixclusive.core.navigation.navargs.PlaybackRequest
import com.flixclusive.core.network.monitor.NetworkMonitor
import com.flixclusive.core.presentation.player.AppDataSourceFactory
import com.flixclusive.core.presentation.player.AppPlayer
import com.flixclusive.core.presentation.player.model.track.PlayerServer
import com.flixclusive.core.util.log.errorLog
import com.flixclusive.data.database.repository.WatchProgressRepository
import com.flixclusive.data.downloads.repository.MediaDownloadRepository
import com.flixclusive.data.provider.MediaMetadataHolder
import com.flixclusive.data.provider.ProviderCapability
import com.flixclusive.data.provider.repository.MediaLinksRepository
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.domain.database.usecase.SetWatchProgressUseCase
import com.flixclusive.domain.downloads.usecase.CompletedDownloadFile
import com.flixclusive.domain.downloads.usecase.GetCompletedDownloadFileUseCase
import com.flixclusive.domain.provider.model.EpisodeWithProgress
import com.flixclusive.domain.provider.model.SeasonWithProgress
import com.flixclusive.domain.provider.usecase.get.GetMediaLinksUseCase
import com.flixclusive.domain.provider.usecase.get.GetMediaMetadataUseCase
import com.flixclusive.domain.provider.usecase.get.GetNextEpisodeUseCase
import com.flixclusive.domain.provider.usecase.get.GetProviderMetadataUseCase
import com.flixclusive.domain.provider.usecase.get.GetSeasonWithWatchProgressUseCase
import com.flixclusive.domain.provider.usecase.tracker.SyncToScrobblersUseCase
import com.flixclusive.domain.provider.util.LinkMatcher.getIndexOfPreferredQuality
import com.flixclusive.feature.mobile.player.util.SavedPlayback
import com.flixclusive.feature.mobile.player.util.episodeToPlay
import com.flixclusive.feature.mobile.player.util.extensions.awaitFullShow
import com.flixclusive.feature.mobile.player.util.extensions.isSameEpisode
import com.flixclusive.feature.mobile.player.util.extensions.releasedSeasons
import com.flixclusive.feature.mobile.player.util.extensions.toEpisode
import com.flixclusive.feature.mobile.player.util.extensions.toFallbackMedia
import com.flixclusive.feature.mobile.player.util.extensions.toLocalSeasons
import com.flixclusive.feature.mobile.player.util.extensions.toPlayerServer
import com.flixclusive.feature.mobile.player.util.extensions.toPlayerServers
import com.flixclusive.feature.mobile.player.util.extensions.toPlayerSubtitles
import com.flixclusive.feature.mobile.player.util.providerToPlay
import com.flixclusive.feature.mobile.player.util.serverToPlay
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.model.provider.ProviderMetadata
import com.flixclusive.provider.tracker.ScrobbleAction
import com.ramcosta.composedestinations.generated.player.navArgs
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.Date
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@kotlin.OptIn(FlowPreview::class)
@HiltViewModel
internal class PlayerScreenViewModel @Inject constructor(
    private val appDispatchers: AppDispatchers,
    private val mediaLinksRepository: MediaLinksRepository,
    private val mediaMetadataHolder: MediaMetadataHolder,
    private val getMediaMetadata: GetMediaMetadataUseCase,
    private val mediaDownloadRepository: MediaDownloadRepository,
    private val getCompletedDownloadFile: GetCompletedDownloadFileUseCase,
    private val getNextEpisode: GetNextEpisodeUseCase,
    private val getMediaLinks: GetMediaLinksUseCase,
    private val getSeasonWithWatchProgress: GetSeasonWithWatchProgressUseCase,
    private val providerRepository: ProviderRepository,
    private val getProviderMetadata: GetProviderMetadataUseCase,
    private val setWatchProgress: SetWatchProgressUseCase,
    private val userSessionDataStore: UserSessionDataStore,
    private val watchProgressRepository: WatchProgressRepository,
    private val dataStoreManager: DataStoreManager,
    private val syncToScrobblers: SyncToScrobblersUseCase,
    private val playerDataSourceFactory: AppDataSourceFactory,
    private val networkMonitor: NetworkMonitor,
    @param:ApplicationContext private val context: Context,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val navArgs = savedStateHandle.navArgs<PlayerScreenNavArgs>()

    private val savedPlayback: SavedPlayback? = savedStateHandle[SAVED_PLAYBACK_KEY]

    /** The [PlaybackRequest.FromProvider] request, when [navArgs] declares provider playback. */
    private val providerRequest: PlaybackRequest.FromProvider?
        get() = navArgs.request as? PlaybackRequest.FromProvider

    /** Everything a [PlaybackRequest.FromDownload] needs, resolved off the main thread. */
    private data class LocalPlayback(
        val item: DownloadItem,
        val file: CompletedDownloadFile?,
        val media: MediaMetadata,
        val episode: Episode?,
    )

    /** The [PlaybackRequest.FromDownload] request, when [navArgs] declares local playback. */
    private val downloadRequest: PlaybackRequest.FromDownload?
        get() = navArgs.request as? PlaybackRequest.FromDownload

    /**
     * Which mode we are in is knowable from the nav args alone, so every `isLocalPlayback` gate
     * answers correctly from the first frame — before [localPlayback] has resolved.
     */
    private val isLocalPlayback get() = downloadRequest != null

    /**
     * Resolving this touches Room twice and asks the storage-access framework for a document, so it
     * runs in [initialize] rather than in a property initializer. Doing it synchronously would put
     * all three on the main thread at `hiltViewModel()` time; a slow SAF provider made that an ANR.
     */
    private val localPlayback = MutableStateFlow<LocalPlayback?>(null)

    private val _playerErrors = MutableSharedFlow<UiText>()
    val playerErrors = _playerErrors.asSharedFlow()

    private var changeProviderJob: Job? = null
    private var changeServerJob: Job? = null
    private var changeEpisodeJob: Job? = null
    private var queueNextEpisodeJob: Job? = null
    private var updateProgressJob: Job? = null
    private var autoQueueNextEpisodeJob: Job? = null

    /** Current user ID, resolved once at startup (Eagerly). */
    private val ownerId = userSessionDataStore.currentUserId
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null,
        )

    val playerPreferences = dataStoreManager
        .getUserPrefsAsFlow<PlayerPreferences>(key = UserPreferences.PLAYER_PREFS_KEY)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = runBlocking {
                dataStoreManager
                    .getUserPrefs<PlayerPreferences>(UserPreferences.PLAYER_PREFS_KEY)
            },
        )

    val subtitlesPreferences = dataStoreManager
        .getUserPrefsAsFlow<SubtitlesPreferences>(key = UserPreferences.SUBTITLES_PREFS_KEY)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = runBlocking {
                dataStoreManager
                    .getUserPrefs<SubtitlesPreferences>(UserPreferences.SUBTITLES_PREFS_KEY)
            },
        )

    val player by lazy {
        AppPlayer(
            context = context,
            dataSourceFactory = playerDataSourceFactory,
            playerPrefs = playerPreferences.value,
            subtitlePrefs = subtitlesPreferences.value,
        ).also {
            it.initialize()
            it.observePlaybackProgress()
        }
    }

    /**
     * The media actually being played — [PlaybackRequest.FromProvider.media] straight away for
     * provider playback, or the download's metadata once [localPlayback] resolves.
     *
     * Null only in the window before a local resolve completes; [PlayerScreen] holds on a blank
     * frame until it arrives.
     */
    private val _media = MutableStateFlow(providerRequest?.media)
    val media = _media.asStateFlow()

    /**
     * [media] for the many readers that run after initialization and can rely on it being resolved.
     */
    private val currentMedia: MediaMetadata
        get() = requireNotNull(_media.value) { "media was read before local playback resolved" }

    private val _providers = MutableStateFlow<Async<List<ProviderMetadata>>>(Async.Loading)
    val providers = _providers.asStateFlow()

    private val _servers = MutableStateFlow<Async<List<PlayerServer>>>(Async.Loading)
    val servers = _servers.asStateFlow()

    /** The episode being played. Local playback fills this in from the [DownloadItem] once
     * [localPlayback] resolves; provider playback has it from the nav args. */
    private val initialEpisode get() = localPlayback.value?.episode ?: providerRequest?.episodeToPlay(savedPlayback)

    private val _uiState = MutableStateFlow(
        value = PlayerUiState(
            currentProvider = providerRequest?.providerToPlay(savedPlayback).orEmpty(),
            currentEpisode = initialEpisode,
            currentSeason = initialEpisode?.season,
        )
    )

    val uiState = _uiState.asStateFlow()

    val selectedEpisode = _uiState
        .map { it.currentEpisode }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = initialEpisode
        )

    val canSkipLoading = servers
        .debounce(600.milliseconds)
        .mapLatest { (it as? Async.Success)?.data }
        .mapLatest { it?.isNotEmpty() == true }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    /** The seasons available for episode switching, regardless of mode — a provider's real
     * [Show.seasons], or a synthesized list of completed downloads for local playback. Fed
     * straight into [com.flixclusive.feature.mobile.player.component.episode.EpisodesScreen] via
     * [com.flixclusive.feature.mobile.player.component.PlayerControls], which only ever needed a
     * `List<Season>`, never a real `Show`. */
    val availableSeasons: StateFlow<List<Season>> = if (isLocalPlayback) {
        localPlayback
            .filterNotNull()
            .flatMapLatest { mediaDownloadRepository.observeByMedia(it.media.id) }
            .map { it.toLocalSeasons() }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList(),
            )
    } else {
        _media
            .map { it.releasedSeasons() }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = _media.value.releasedSeasons(),
            )
    }

    val seasonToDisplay = combine(
        uiState.mapNotNull { it.currentSeason }.distinctUntilChanged(),
        _media.map { it as? Show }.distinctUntilChanged(),
    ) { selectedSeason, show -> selectedSeason to show }
        .flatMapLatest { (selectedSeason, show) ->
            if (isLocalPlayback) {
                return@flatMapLatest observeLocalSeasonWithProgress(selectedSeason)
            }

            if (show == null) return@flatMapLatest emptyFlow()

            getSeasonWithWatchProgress(show, selectedSeason)
                .dropWhile { it is Async.Loading }
                .map { state ->
                    when (state) {
                        is Async.Success -> state.data
                        is Async.Failure -> null
                        Async.Loading -> null
                    }
                }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    init {
        initialize()
    }

    override fun onCleared() {
        player.release()
        player.releaseMediaSession()
        super.onCleared()
    }

    fun isOnline(): Boolean = networkMonitor.isOnlineNow()

    fun onServerChange(serverUrl: String) {
        if (isLocalPlayback || changeServerJob?.isActive == true) return

        changeServerJob = viewModelScope.launch {
            val userId = userSessionDataStore.currentUserId.filterNotNull().first()
            val episode = _uiState.value.currentEpisode
            val currentProvider = _uiState.value.currentProvider.ifEmpty {
                _playerErrors.emit(UiText.from(R.string.error_no_provider_selected))
                return@launch
            }

            val cache = mediaLinksRepository.getLinksByProvider(
                ownerId = userId,
                mediaId = currentMedia.id,
                providerId = currentProvider,
                seasonNumber = episode?.season,
                episodeNumber = episode?.number
            )

            if (cache == null || cache.streams.none { it.url == serverUrl }) {
                _playerErrors.emit(UiText.from(R.string.error_on_server_change_fail))
                return@launch
            }

            withContext(appDispatchers.main) {
                val server = player.prepare(
                    cache = cache,
                    startPositionMs = player.currentPosition,
                    preferredServer = serverUrl,
                )
                savePlayback(episode, currentProvider, server)
            }
        }
    }

    fun onProviderChange(providerId: String) {
        if (isLocalPlayback || changeProviderJob?.isActive == true) return

        queueNextEpisodeJob?.cancel()
        changeEpisodeJob?.cancel()

        updateWatchProgress()

        val currentServer = _uiState.value.currentServer
        val currentProvider = _uiState.value.currentProvider
        _uiState.update {
            it.copy(currentProvider = providerId, currentServer = null)
        }

        changeProviderJob = viewModelScope.launch {
            val episode = _uiState.value.currentEpisode
            val cache = loadLinks(
                providerId = providerId,
                episode = episode,
            )

            if (cache == null) {
                _uiState.update {
                    it.copy(
                        currentProvider = currentProvider,
                        currentServer = currentServer
                    )
                }
                return@launch
            }

            withContext(appDispatchers.main) {
                val server = player.prepare(
                    cache = cache,
                    startPositionMs = player.currentPosition,
                )
                savePlayback(episode, providerId, server)
            }
        }

        changeProviderJob?.invokeOnCompletion { throwable ->
            if (throwable != null) {
                _uiState.update {
                    it.copy(
                        currentProvider = currentProvider,
                        currentServer = currentServer
                    )
                }
            }
        }
    }

    fun onSkipProviderLoading() {
        if (isLocalPlayback) return

        val state = _uiState.value.loadLinksState
        if (state !is LoadLinksState.Extracting && state !is LoadLinksState.Success) return

        viewModelScope.launch {
            val userId = userSessionDataStore.currentUserId.filterNotNull().first()
            val episode = _uiState.value.currentEpisode
            val currentProvider = _uiState.value.currentProvider.ifEmpty {
                _playerErrors.emit(UiText.from(R.string.error_no_provider_selected))
                return@launch
            }

            val cache = mediaLinksRepository.getLinksByProvider(
                ownerId = userId,
                mediaId = currentMedia.id,
                providerId = currentProvider,
                episodeNumber = episode?.number,
                seasonNumber = episode?.season
            )

            if (cache == null || !cache.hasValidLinks) return@launch

            _uiState.update {
                it.copy(
                    currentProvider = cache.providerId,
                    loadLinksState = LoadLinksState.Idle,
                )
            }

            withContext(appDispatchers.main) {
                val server = player.prepare(
                    cache = cache,
                    startPositionMs = player.currentPosition,
                )
                savePlayback(episode, currentProvider, server)
            }
        }
    }

    fun onServerFail(server: String) {
        if (isLocalPlayback) return

        appDispatchers.ioScope.launch {
            val userId = userSessionDataStore.currentUserId.filterNotNull().first()
            mediaLinksRepository.setLinkStatus(server, ownerId = userId, isDead = true)
        }
    }

    fun onCancelLoading() {
        changeProviderJob?.cancel()
        changeServerJob?.cancel()
        changeEpisodeJob?.cancel()
        queueNextEpisodeJob?.cancel()
        _uiState.update { it.copy(loadLinksState = LoadLinksState.Idle) }
    }

    private fun onQueueNextEpisode() {
        if (queueNextEpisodeJob?.isActive == true) return

        val episode = _uiState.value.nextEpisode ?: return

        updateWatchProgress()

        queueNextEpisodeJob = viewModelScope.launch {
            loadLinks(
                providerId = _uiState.value.currentProvider,
                episode = episode,
                quiet = true,
            )
        }
    }

    fun onEpisodeChange(episode: Episode) {
        if (changeEpisodeJob?.isActive == true) return

        queueNextEpisodeJob?.cancel()
        changeProviderJob?.cancel()

        updateWatchProgress()

        changeEpisodeJob = viewModelScope.launch {
            val startPositionMs = getSavedStartPositionMs(episode)

            if (isLocalPlayback) {
                changeLocalEpisode(episode, startPositionMs)
                return@launch
            }

            val providerId = _uiState.value.currentProvider
            val cache = loadLinks(
                providerId = providerId,
                episode = episode,
            )

            if (cache != null) {
                val server = withContext(appDispatchers.main) {
                    player.prepare(
                        cache = cache,
                        startPositionMs = startPositionMs,
                    )
                }

                _uiState.update {
                    it.copy(
                        currentEpisode = episode,
                        nextEpisode = getNextEpisode(episode)
                    )
                }
                savePlayback(episode, providerId, server)
            }
        }
    }

    /** [onEpisodeChange] for a downloaded sibling episode — finds it via [MediaDownloadRepository.getBatch]
     * for [episode]'s season, resolves its file, and re-prepares directly. A no-op (stays on the
     * current episode) if that sibling isn't a completed download or its file has gone missing. */
    private suspend fun changeLocalEpisode(
        episode: Episode,
        startPositionMs: Long,
    ) {
        val item = mediaDownloadRepository
            .getBatch(mediaId = currentMedia.id, seasonNumber = episode.season)
            .find { it.episodeNumber == episode.number && it.state == DownloadItemState.COMPLETED }
            ?: return
        val file = getCompletedDownloadFile(item) ?: return

        val server = file.toPlayerServer(label = item.mediaTitle)
        val subtitles = file.toPlayerSubtitles()

        _servers.update { Async.Success(listOf(server)) }
        _uiState.update { it.copy(currentServer = server.url) }

        withContext(appDispatchers.main) {
            player.prepare(
                server = server,
                subtitles = subtitles,
                startPositionMs = startPositionMs,
            )
        }

        _uiState.update {
            it.copy(
                currentEpisode = episode,
                nextEpisode = getNextEpisode(episode)
            )
        }
        savedStateHandle[SAVED_DOWNLOAD_ITEM_ID_KEY] = item.id
    }

    private fun savePlayback(episode: Episode?, providerId: String, serverUrl: String?) {
        if (serverUrl == null) return

        savedStateHandle[SAVED_PLAYBACK_KEY] = SavedPlayback(
            episode = episode,
            providerId = providerId,
            serverUrl = serverUrl,
        )
    }

    fun onSeasonChange(seasonNumber: Int) {
        _uiState.update { it.copy(currentSeason = seasonNumber) }
    }

    private suspend fun loadLinks(
        providerId: String,
        episode: Episode?,
        quiet: Boolean = false,
    ): MediaLinksWithData? {
        val userId = userSessionDataStore.currentUserId.filterNotNull().first()

        val cache = mediaLinksRepository.getLinksByProvider(
            ownerId = userId,
            mediaId = currentMedia.id,
            providerId = providerId,
            episodeNumber = episode?.number,
            seasonNumber = episode?.season
        )

        if (cache != null && cache.hasValidLinks) {
            return cache
        }

        val response = getMediaLinks(
            media = currentMedia,
            episode = episode,
        )

        response
            .catch { error ->
                if (quiet) return@catch
                _uiState.update { it.copy(loadLinksState = LoadLinksState.Error(error)) }
            }.collect { state ->
                _uiState.update {
                    val hasSkippedLoading = state.isError && it.loadLinksState.isIdle
                    if (hasSkippedLoading && !quiet) {
                        return@update it
                    }

                    if (state.isSuccess) {
                        return@update it.copy(
                            currentProvider = providerId,
                            loadLinksState = if (quiet) it.loadLinksState else LoadLinksState.Idle,
                        )
                    }

                    it.copy(loadLinksState = if (quiet) it.loadLinksState else state)
                }
            }

        return mediaLinksRepository.getLinksByProvider(
            ownerId = userId,
            mediaId = currentMedia.id,
            providerId = providerId,
            episodeNumber = episode?.number,
            seasonNumber = episode?.season
        )
    }

    @MainThread
    private fun AppPlayer.prepare(
        cache: MediaLinksWithData,
        startPositionMs: Long,
        preferredServer: String? = null,
    ): String? {
        val servers = cache.streams.filterNot { it.isThirdPartyGateway }
        val subtitles = cache.subtitles.toPlayerSubtitles()

        val prefs = playerPreferences.value

        val currentServerIndex = servers.indexOfFirst { it.url == _uiState.value.currentServer }

        val serverIndex = when {
            preferredServer != null -> {
                servers.indexOfFirst { it.url == preferredServer }
            }

            !prefs.isAutoSelectingServer -> {
                0
            }

            currentServerIndex == -1 -> {
                servers.getIndexOfPreferredQuality(prefs.quality) {
                    (containsMatchIn(it.label) || containsMatchIn(it.url)) &&
                        it.isValid
                }
            }

            else -> {
                currentServerIndex
            }
        }

        val server = servers.getOrNull(serverIndex)
        if (server == null) {
            _playerErrors.tryEmit(UiText.from(R.string.error_no_valid_servers_found))
            return null
        }

        _uiState.update { it.copy(currentServer = server.url) }

        prepare(
            server = server.toPlayerServer(),
            subtitles = subtitles,
            startPositionMs = startPositionMs,
        )

        updateWatchProgress()

        return server.url
    }

    private suspend fun getNextEpisode(episode: Episode?): Episode? {
        if (episode == null) return null

        if (isLocalPlayback) {
            return getNextLocalEpisode(episode)
        }

        val show = currentMedia as? Show ?: return null

        return getNextEpisode(
            show = show,
            season = episode.season,
            episode = episode.number,
        )
    }

    /** The [getNextEpisode] equivalent for a downloaded sibling: same season, next episode
     * number; if there isn't one, the first episode of the next downloaded season. Queried
     * fresh via [MediaDownloadRepository.observeByMedia] rather than through [availableSeasons] —
     * that StateFlow's first emission can race this call (e.g. right at [initializeLocalPlayback]),
     * and a one-shot DB read here is cheap enough not to need the cached value. */
    private suspend fun getNextLocalEpisode(episode: Episode): Episode? {
        val seasons = mediaDownloadRepository.observeByMedia(currentMedia.id).first().toLocalSeasons()
        val currentSeason = seasons.find { it.number == episode.season }

        currentSeason?.episodes?.find { it.number == episode.number + 1 }?.let { return it }

        return seasons
            .filter { it.number > episode.season }
            .minByOrNull { it.number }
            ?.episodes
            ?.minByOrNull { it.number }
    }

    /** The offline equivalent of [GetSeasonWithWatchProgressUseCase] for local playback: pairs
     * the synthesized downloaded-episode list with real watch progress, without any provider
     * call. */
    private fun observeLocalSeasonWithProgress(seasonNumber: Int): Flow<SeasonWithProgress?> {
        val progressFlow = userSessionDataStore.currentUserId
            .filterNotNull()
            .flatMapLatest { userId ->
                watchProgressRepository.getSeasonProgressAsFlow(
                    tvShowId = currentMedia.id,
                    seasonNumber = seasonNumber,
                    ownerId = userId,
                )
            }

        return combine(
            mediaDownloadRepository.observeByMedia(currentMedia.id).map { it.toLocalSeasons() },
            progressFlow,
        ) { seasons, progressList ->
            val season = seasons.find { it.number == seasonNumber } ?: return@combine null
            SeasonWithProgress(
                season = season,
                episodes = season.episodes.map { episode ->
                    EpisodeWithProgress(
                        episode = episode,
                        watchProgress = progressList.find { it.episodeNumber == episode.number },
                    )
                },
            )
        }
    }

    private fun getDefaultWatchProgress(): WatchProgress {
        val userId = runBlocking { userSessionDataStore.currentUserId.filterNotNull().first() }

        return when (currentMedia.type) {
            MediaType.MOVIE -> MovieProgress(
                mediaId = currentMedia.id,
                ownerId = userId,
                progress = 0L,
                status = WatchStatus.WATCHING,
            )

            MediaType.SHOW -> EpisodeProgress(
                mediaId = currentMedia.id,
                ownerId = userId,
                progress = 0L,
                status = WatchStatus.WATCHING,
                seasonNumber = selectedEpisode.value!!.season,
                episodeNumber = selectedEpisode.value!!.number,
            )
        }
    }

    @OptIn(UnstableApi::class)
    private fun AppPlayer.observePlaybackProgress() {
        viewModelScope.launch(appDispatchers.main) {
            launch {
                listenTo(Player.EVENT_PLAYBACK_STATE_CHANGED) { events ->
                    if (!events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                        return@listenTo
                    }

                    val isFinished = !isPlaying && currentPosition >= duration && duration > 0
                    val nextEpisode = _uiState.value.nextEpisode
                    if (isFinished && nextEpisode != null) {
                        onEpisodeChange(nextEpisode)
                        return@listenTo
                    }
                }
            }

            launch {
                val playerPrefs = dataStoreManager
                    .getUserPrefs<PlayerPreferences>(UserPreferences.PLAYER_PREFS_KEY)

                listenTo(Player.EVENT_IS_PLAYING_CHANGED) { events ->
                    if (!events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                        return@listenTo
                    }

                    updateWatchProgress()

                    autoQueueNextEpisodeJob?.cancel()
                    autoQueueNextEpisodeJob = launch {
                        while (isPlaying) {
                            if (duration <= 0) continue

                            val isQueueingNextEpisode =
                                currentPosition >= (duration * playerPrefs.thresholdForNextEpisodeQueue)
                            if (currentMedia is Show && isQueueingNextEpisode) {
                                onQueueNextEpisode()
                            }

                            delay(3.seconds)
                        }
                    }
                }
            }
        }
    }

    fun updateWatchProgress() {
        if (updateProgressJob?.isActive == true) {
            updateProgressJob?.cancel()
        }

        updateProgressJob = appDispatchers.ioScope.launch {
            val currentPosition = withContext(appDispatchers.main) {
                player.currentPosition
            }
            val duration = withContext(appDispatchers.main) {
                player.duration
            }

            val watchProgress = watchProgressRepository
                .get(
                    id = currentMedia.id,
                    type = currentMedia.type,
                    ownerId = userSessionDataStore.currentUserId.filterNotNull().first(),
                )?.let {
                    val progress = it.watchData
                    if (progress is EpisodeProgress) {
                        val isSameEpisode = progress.isSameEpisode(
                            otherEpisode = selectedEpisode.value?.number ?: -1,
                            otherSeason = selectedEpisode.value?.season ?: -1,
                            otherMediaId = currentMedia.id,
                        )

                        if (!isSameEpisode) {
                            return@let getDefaultWatchProgress()
                        }
                    }

                    return@let progress
                } ?: getDefaultWatchProgress()

            val progress = when (watchProgress) {
                is EpisodeProgress -> watchProgress.copy(
                    progress = currentPosition,
                    duration = duration,
                    status = WatchStatus.WATCHING,
                    updatedAt = Date()
                )

                is MovieProgress -> watchProgress.copy(
                    progress = currentPosition,
                    duration = duration,
                    status = WatchStatus.WATCHING,
                    updatedAt = Date()
                )
            }

            if (currentPosition > 60_000L) {
                setWatchProgress(
                    media = currentMedia,
                    watchProgress = progress,
                )
            }

            delay(1500L.milliseconds)

            val isPlaying = withContext(appDispatchers.main) {
                player.isPlaying
            }

            syncToScrobblers(
                action = if (isPlaying) ScrobbleAction.START else ScrobbleAction.STOP,
                media = currentMedia,
                episode = selectedEpisode.value,
                watchProgress = progress,
            ).collect { response ->
                when (response) {
                    is Async.Failure -> _playerErrors.emit(response.message)
                    else -> Unit
                }
            }
        }
    }

    private suspend fun getSavedStartPositionMs(episode: Episode? = null): Long {
        val userId = ownerId.filterNotNull().first()
        val watchProgress = if (episode == null) {
            watchProgressRepository
                .get(
                    id = currentMedia.id,
                    type = currentMedia.type,
                    ownerId = userId,
                )?.watchData
        } else {
            watchProgressRepository.getEpisodeProgress(
                tvShowId = currentMedia.id,
                seasonNumber = episode.season,
                episodeNumber = episode.number,
                ownerId = userId,
            )
        }

        if (watchProgress?.status == WatchStatus.COMPLETED) {
            return 0L
        }

        return watchProgress?.progress ?: 0L
    }

    private fun initialize() {
        val request = downloadRequest
        if (request != null) {
            viewModelScope.launch { initializeLocalPlayback(request) }
            return
        }

        viewModelScope.launch {
            useHeldMetadata()

            launch { loadMissingShow() }

            launch {
                userSessionDataStore.currentUserId
                    .filterNotNull()
                    .flatMapLatest { userId ->
                        providerRepository
                            .getProvidersWithCapabilityAsFlow(
                                ownerId = userId,
                                capability = ProviderCapability.MEDIA_LINK
                            ).mapLatest { list ->
                                var foundMetadataProvider = false
                                val mappedList = list.fastMapNotNull { provider ->
                                    if (provider.id == currentMedia.providerId) {
                                        foundMetadataProvider = true
                                        return@fastMapNotNull provider.metadata
                                    }

                                    if (!provider.isMediaLinkEnabled) return@fastMapNotNull null

                                    provider.metadata
                                }

                                if (!foundMetadataProvider) {
                                    val metadata = getProviderMetadata(id = currentMedia.providerId)

                                    return@mapLatest mappedList + listOfNotNull(metadata)
                                }

                                mappedList
                            }
                    }.catch { error ->
                        errorLog(error)
                        _providers.emit(Async.Success(emptyList()))
                    }.collectLatest {
                        _providers.emit(Async.Success(it))
                    }
            }

            launch {
                val userId = userSessionDataStore.currentUserId.filterNotNull().first()

                val cache = mediaLinksRepository.getLinksByProvider(
                    ownerId = userId,
                    mediaId = currentMedia.id,
                    providerId = _uiState.value.currentProvider,
                    episodeNumber = selectedEpisode.value?.number,
                    seasonNumber = selectedEpisode.value?.season
                )

                if (cache == null || cache.streams.isEmpty()) {
                    _playerErrors.emit(UiText.from(R.string.error_no_valid_servers_found))
                    return@launch
                }

                _servers.update { Async.Success(cache.streams.toPlayerServers()) }

                val nextEpisode = getNextEpisode(initialEpisode)
                _uiState.update { it.copy(nextEpisode = nextEpisode) }

                withContext(appDispatchers.main) {
                    player.prepare(
                        cache = cache,
                        startPositionMs = getSavedStartPositionMs(initialEpisode),
                        preferredServer = providerRequest?.serverToPlay(savedPlayback, cache.streams)
                    )
                }
            }

            launch {
                combine(
                    userSessionDataStore.currentUserId.filterNotNull(),
                    selectedEpisode.debounce(600.milliseconds),
                    _uiState
                        .mapNotNull { state -> state.currentProvider.takeIf { it.isNotEmpty() } }
                        .distinctUntilChanged()
                ) { userId, episode, providerId ->
                    Triple(userId, episode, providerId)
                }.flatMapLatest { (userId, episode, providerId) ->
                    mediaLinksRepository
                        .observeLinksByProvider(
                            ownerId = userId,
                            mediaId = currentMedia.id,
                            providerId = providerId,
                            episodeNumber = episode?.number,
                            seasonNumber = episode?.season
                        ).mapLatest {
                            it?.streams?.toPlayerServers() ?: emptyList()
                        }.catch { error ->
                            errorLog(error)
                            emit(emptyList())
                        }
                }.collectLatest {
                    _servers.emit(Async.Success(it))
                }
            }
        }
    }

    private suspend fun useHeldMetadata() {
        val userId = userSessionDataStore.currentUserId.filterNotNull().first()

        mediaMetadataHolder.get(ownerId = userId, media = currentMedia)?.let { _media.value = it }
    }

    private suspend fun loadMissingShow() {
        val partial = currentMedia as? PartialMedia ?: return
        if (!partial.isShow) return

        val userId = userSessionDataStore.currentUserId.filterNotNull().first()
        val canLoad = combine(
            providerRepository.getProviderAsFlow(id = partial.providerId, ownerId = userId),
            networkMonitor.isOnline,
        ) { provider, isOnline ->
            isOnline && provider?.plugin != null && provider.isMetadataEnabled
        }.catch { errorLog(it) }

        _media.value = awaitFullShow(media = partial, canLoad = canLoad) {
            (getMediaMetadata(it).last() as? Async.Success)?.data
        } ?: return

        val episode = _uiState.value.currentEpisode
        val nextEpisode = getNextEpisode(episode)
        _uiState.update {
            if (it.currentEpisode == episode) it.copy(nextEpisode = nextEpisode) else it
        }
    }

    /** Local playback never touches [mediaLinksRepository]'s link-cache methods,
     * [providerRepository], or [getProviderMetadata] — the file and its metadata are already
     * fully resolved in [localPlayback]. There is exactly one "server" (the file itself) and no
     * providers, mirroring that in [_servers]/[_providers]. */
    private suspend fun initializeLocalPlayback(request: PlaybackRequest.FromDownload) {
        _providers.update { Async.Success(emptyList()) }

        val playback = resolveLocalPlayback(request)
        if (playback == null) {
            _playerErrors.emit(UiText.from(R.string.error_no_valid_servers_found))
            return
        }

        localPlayback.value = playback
        _media.value = playback.media
        _uiState.update {
            it.copy(currentEpisode = playback.episode, currentSeason = playback.episode?.season)
        }

        val file = playback.file
        if (file == null) {
            _playerErrors.emit(UiText.from(R.string.error_no_valid_servers_found))
            return
        }

        val server = file.toPlayerServer(label = playback.item.mediaTitle)
        val subtitles = file.toPlayerSubtitles()

        _servers.update { Async.Success(listOf(server)) }

        val nextEpisode = getNextEpisode(playback.episode)
        _uiState.update { it.copy(currentServer = server.url, nextEpisode = nextEpisode) }

        withContext(appDispatchers.main) {
            player.prepare(
                server = server,
                subtitles = subtitles,
                startPositionMs = getSavedStartPositionMs(playback.episode),
            )
        }

        updateWatchProgress()
    }

    private suspend fun resolveLocalPlayback(request: PlaybackRequest.FromDownload): LocalPlayback? =
        withContext(appDispatchers.io) {
            val itemId = savedStateHandle[SAVED_DOWNLOAD_ITEM_ID_KEY] ?: request.downloadItemId
            val item = mediaDownloadRepository.getItem(itemId) ?: return@withContext null
            LocalPlayback(
                item = item,
                file = getCompletedDownloadFile(item),
                media = mediaLinksRepository.getMedia(item.mediaId) ?: item.toFallbackMedia(),
                episode = item.toEpisode(),
            )
        }

    private companion object {
        const val SAVED_PLAYBACK_KEY = "saved_playback"
        const val SAVED_DOWNLOAD_ITEM_ID_KEY = "saved_download_item_id"
    }
}

@Immutable
internal data class PlayerUiState(
    val currentProvider: String = "",
    val currentSeason: Int? = null,
    val currentEpisode: Episode? = null,
    val currentServer: String? = null,
    val nextEpisode: Episode? = null,
    val loadLinksState: LoadLinksState = LoadLinksState.Idle,
)
