package com.flixclusive.mobile

import androidx.compose.runtime.Stable
import androidx.compose.ui.util.fastFilteredMap
import androidx.compose.ui.util.fastMap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flixclusive.core.common.dispatchers.AppDispatchers
import com.flixclusive.core.common.provider.ProviderWithThrowable
import com.flixclusive.core.datastore.DataStoreManager
import com.flixclusive.core.datastore.model.user.ProviderPreferences
import com.flixclusive.core.datastore.model.user.UserPreferences
import com.flixclusive.core.navigation.deeplink.SearchRequests
import com.flixclusive.core.navigation.deeplink.parseDeepLink
import com.flixclusive.core.network.monitor.NetworkMonitor
import com.flixclusive.core.presentation.player.PlayerCache
import com.flixclusive.core.util.log.errorLog
import com.flixclusive.core.util.log.infoLog
import com.flixclusive.core.util.webview.WebViewDriverManager
import com.flixclusive.domain.downloads.controller.MediaDownloadController
import com.flixclusive.domain.provider.usecase.manage.InitializeProvidersUseCase
import com.flixclusive.domain.provider.usecase.manage.ProviderResult
import com.flixclusive.domain.provider.usecase.startup.ObserveStartupStateUseCase
import com.flixclusive.domain.provider.usecase.startup.StartupState
import com.flixclusive.domain.provider.usecase.updater.CheckOutdatedProviderResult
import com.flixclusive.domain.provider.usecase.updater.CheckOutdatedProviderUseCase
import com.flixclusive.domain.provider.usecase.updater.UpdateProviderUseCase
import com.flixclusive.mobile.deeplink.DeepLinkAction
import com.flixclusive.mobile.deeplink.DeepLinkResolver
import com.flixclusive.mobile.deeplink.DeepLinkState
import com.flixclusive.mobile.deeplink.PendingDeepLink
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

internal sealed class ProviderUpdateInfo {
    data class Updated(
        val providerNames: List<String>
    ) : ProviderUpdateInfo()

    data class Outdated(
        val providerNames: List<String>
    ) : ProviderUpdateInfo()
}

@HiltViewModel
internal class MobileAppViewModel @Inject constructor(
    private val dataStoreManager: DataStoreManager,
    private val appDispatchers: AppDispatchers,
    private val playerCache: PlayerCache,
    private val mediaDownloadController: MediaDownloadController,
    private val initializeProviders: InitializeProvidersUseCase,
    private val checkOutdatedProviders: CheckOutdatedProviderUseCase,
    private val updateProvider: UpdateProviderUseCase,
    private val savedStateHandle: SavedStateHandle,
    private val deepLinkResolver: DeepLinkResolver,
    private val searchRequests: SearchRequests,
    observeStartupState: ObserveStartupStateUseCase,
    networkMonitor: NetworkMonitor,
) : ViewModel() {
    private val isRestored = savedStateHandle.get<Boolean>(HAS_LAUNCHED_KEY) == true

    val startupState: StateFlow<StartupState> = observeStartupState()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = StartupState.RestoringSession,
        )

    private val _gate = MutableStateFlow(resolveStartupGate(isRestored, StartupState.RestoringSession))
    val gate: StateFlow<StartupGate> = _gate.asStateFlow()

    val stackGeneration: Int
        get() = savedStateHandle[STACK_GENERATION_KEY] ?: 0

    private val pendingDeepLink = MutableStateFlow(
        savedStateHandle.get<String>(PENDING_DEEP_LINK_KEY)?.let(::PendingDeepLink),
    )
    private val canOpenDeepLinks = MutableStateFlow(false)

    private val _deepLinkState = MutableStateFlow<DeepLinkState>(DeepLinkState.Idle)
    val deepLinkState: StateFlow<DeepLinkState> = _deepLinkState.asStateFlow()

    private val _uiState = MutableStateFlow(MobileAppUiState())
    val uiState: StateFlow<MobileAppUiState> = _uiState.asStateFlow()

    private val _providerUpdateInfo = MutableSharedFlow<ProviderUpdateInfo?>()
    val providerUpdateInfo = _providerUpdateInfo.asSharedFlow()

    /**
     * A WebView driver instance that is shared across the app.
     *
     * This is initialized by providers that require a WebView to fetch media links.
     * It is destroyed when the user leaves the app or when it's no longer needed to free up resources.
     * */
    val webViewDriver = WebViewDriverManager.webView
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    /**
     * A StateFlow to check if user is connected to the internet.
     * */
    val hasInternet = networkMonitor.isOnline
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = true,
        )

//    val hasNotSeenNewChangelogs = dataStoreManager
//        .getSystemPrefs()
//        .mapLatest { BuildConfig.VERSION_CODE > it.lastSeenChangelogs }
//        .distinctUntilChanged()
//        .stateIn(
//            scope = viewModelScope,
//            started = SharingStarted.Eagerly,
//            initialValue = true,
//        )

    init {
        savedStateHandle[HAS_LAUNCHED_KEY] = true

        viewModelScope.launch { openGate() }

        viewModelScope.launch {
            initializeProviders.isLoading.collect { isLoading ->
                _uiState.update { it.copy(isLoadingProviders = isLoading) }
            }
        }

        viewModelScope.launch { loadProvidersOnSignIn() }

        viewModelScope.launch { resolveDeepLinks() }
    }

    private suspend fun openGate() {
        val openedGate = startupState
            .map { resolveStartupGate(isRestored, it) }
            .first { it != StartupGate.HOLD }

        if (openedGate == StartupGate.OPEN_DISCARDING_STACK) {
            savedStateHandle[STACK_GENERATION_KEY] = stackGeneration + 1
        }

        _gate.value = openedGate
    }

    private suspend fun loadProvidersOnSignIn() {
        var isFirstLoad = true

        startupState.collect { state ->
            when (state) {
                is StartupState.LoadingProviders -> loadProviders(
                    userId = state.userId,
                    skipLoading = !isFirstLoad,
                )

                is StartupState.Ready -> Unit

                StartupState.RestoringSession,
                StartupState.NeedsOnboarding,
                StartupState.NeedsProfile -> return@collect
            }

            if (isFirstLoad) {
                isFirstLoad = false
                viewModelScope.launch { updateProviders() }
            }
        }
    }

    private suspend fun loadProviders(userId: String, skipLoading: Boolean) {
        if (initializeProviders.initializedUserId.value == userId) return

        infoLog("Loading $userId's providers...")
        try {
            initProviders(skipLoading)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorLog("Failed to load $userId's providers")
            errorLog(e)
        }
    }

    private suspend fun initProviders(skipLoading: Boolean) {
        initializeProviders(skipLoading = skipLoading)
            .onEach { result ->
                if (result !is ProviderResult.Failure) return@onEach

                _uiState.update { state ->
                    val pair = result.provider.id to ProviderWithThrowable(
                        provider = result.provider,
                        throwable = result.error,
                    )

                    state.copy(providerErrors = state.providerErrors + pair)
                }
            }.collect()
    }

    private suspend fun updateProviders() {
        val providerPrefs = dataStoreManager
            .getUserPrefsAsFlow(
                key = UserPreferences.PROVIDER_PREFS_KEY,
                type = ProviderPreferences::class
            ).first()

        val outdatedProviders = checkOutdatedProviders()
            .fastFilteredMap(
                predicate = { it is CheckOutdatedProviderResult.Outdated },
                transform = { it.metadata }
            )

        if (outdatedProviders.isEmpty()) return
        if (!providerPrefs.isAutoUpdateEnabled) {
            val names = outdatedProviders.fastMap { it.name }
            _providerUpdateInfo.emit(ProviderUpdateInfo.Outdated(names))
            return
        }

        val results = updateProvider(outdatedProviders)

        // Remove providers that were updated successfully from the errors list in the ui state
        results.success.forEach {
            _uiState.update { state ->
                state.copy(providerErrors = state.providerErrors - it.id)
            }
        }

        // Add providers that failed to update to the errors list in the ui state
        results.failed.forEach { (provider, throwable) ->
            val pair = provider.id to ProviderWithThrowable(
                provider = provider,
                throwable = throwable ?: Error("Failed to update provider"),
            )

            _uiState.update { state ->
                state.copy(providerErrors = state.providerErrors + pair)
            }
        }

        if (results.success.isNotEmpty()) {
            val names = results.success.fastMap { it.name }
            _providerUpdateInfo.emit(ProviderUpdateInfo.Updated(names))
        }
    }

    private suspend fun resolveDeepLinks() {
        combine(pendingDeepLink, startupState) { link, state ->
            link to (state as? StartupState.Ready)?.userId
        }.distinctUntilChanged()
            .collectLatest { (link, userId) ->
                _deepLinkState.value = DeepLinkState.Idle

                if (link != null && userId != null) {
                    resolveDeepLink(link)
                }
            }
    }

    private suspend fun resolveDeepLink(link: PendingDeepLink) {
        canOpenDeepLinks.first { it }

        val deepLink = parseDeepLink(link.uri)
        if (deepLink == null) {
            onFinishDeepLink(link)
            return
        }

        _deepLinkState.value = DeepLinkState.Loading(link)
        val action = deepLinkResolver.resolve(deepLink)

        _deepLinkState.value = DeepLinkState.Resolved(
            link = link,
            action = if (action is DeepLinkAction.ConfirmRepository) addRepository(link, action) else action,
        )
    }

    private suspend fun addRepository(
        link: PendingDeepLink,
        action: DeepLinkAction.ConfirmRepository,
    ): DeepLinkAction {
        val confirmation = Job()
        _deepLinkState.value = DeepLinkState.Confirming(link, action.repository, confirmation)
        confirmation.join()

        _deepLinkState.value = DeepLinkState.Loading(link)
        return deepLinkResolver.addRepository(action)
    }

    private fun setPendingDeepLink(link: PendingDeepLink?) {
        savedStateHandle[PENDING_DEEP_LINK_KEY] = link?.uri
        pendingDeepLink.value = link
    }

    fun onReceiveDeepLink(uri: String, isConsumed: Boolean) {
        if (pendingDeepLink.value?.uri == uri) return

        setPendingDeepLink(PendingDeepLink(uri, isConsumed))
    }

    fun onDeepLinkAvailabilityChange(canOpen: Boolean) {
        canOpenDeepLinks.value = canOpen
    }

    fun onFinishDeepLink(link: PendingDeepLink): Boolean {
        if (pendingDeepLink.value !== link) return false

        setPendingDeepLink(null)
        return true
    }

    fun onRequestSearch(query: String) {
        searchRequests.request(query)
    }

    fun onConsumeProviderErrors() {
        _uiState.update { state ->
            state.copy(providerErrors = emptyMap())
        }
    }

    fun hideWebViewDriver() {
        WebViewDriverManager.destroy()
    }

    fun onSaveLastSeenChangelogs(version: Long) {
        appDispatchers.ioScope.launch {
            dataStoreManager.updateSystemPrefs {
                it.copy(lastSeenChangelogs = version)
            }
        }
    }

    /**
     * Restarts any download the app was force-closed in the middle of. Driven from the activity's
     * STARTED lifecycle rather than from here or the application, because the sweep ends up
     * starting a foreground service — which Android 12+ only permits while the app is actually in
     * the foreground.
     */
    fun onResumeInterruptedDownloads() {
        mediaDownloadController.resumeInterrupted()
    }

    fun onReleasePlayerCache() {
        appDispatchers.ioScope.launch {
            playerCache.release()
        }
    }
}

private const val HAS_LAUNCHED_KEY = "has_launched"
private const val STACK_GENERATION_KEY = "stack_generation"
private const val PENDING_DEEP_LINK_KEY = "pending_deep_link"

@Stable
internal data class MobileAppUiState(
    val isLoadingProviders: Boolean = false,
    val providerErrors: Map<String, ProviderWithThrowable> = emptyMap(),
)
