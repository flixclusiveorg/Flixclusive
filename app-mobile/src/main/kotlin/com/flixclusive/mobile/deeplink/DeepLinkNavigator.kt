package com.flixclusive.mobile.deeplink

import androidx.navigation.NavController
import com.flixclusive.core.navigation.deeplink.SectionTarget
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.navigation.extensions.bottomBarNavigate
import com.ramcosta.composedestinations.generated.appmobile.destinations.HomeCommonMediaScreenDestination
import com.ramcosta.composedestinations.generated.appmobile.destinations.LibraryCommonMediaScreenDestination
import com.ramcosta.composedestinations.generated.appmobile.destinations.SearchCommonMediaScreenDestination
import com.ramcosta.composedestinations.generated.appmobile.destinations.SettingsCommonMediaScreenDestination
import com.ramcosta.composedestinations.generated.appmobile.navgraphs.HomeGraph
import com.ramcosta.composedestinations.generated.appmobile.navgraphs.LibraryGraph
import com.ramcosta.composedestinations.generated.appmobile.navgraphs.SearchGraph
import com.ramcosta.composedestinations.generated.appmobile.navgraphs.SettingsGraph
import com.ramcosta.composedestinations.generated.media.destinations.MediaLinksBottomSheetDestination
import com.ramcosta.composedestinations.generated.player.destinations.PlayerScreenDestination
import com.ramcosta.composedestinations.generated.player.destinations.PlayerSplashScreenDestination
import com.ramcosta.composedestinations.generated.provideradd.destinations.AddProviderScreenDestination
import com.ramcosta.composedestinations.generated.providerdetails.destinations.ProviderDetailsBottomSheetDestination
import com.ramcosta.composedestinations.generated.providersettings.destinations.ProviderSettingsScreenDestination
import com.ramcosta.composedestinations.generated.settings.destinations.DownloadsTweakScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import com.ramcosta.composedestinations.spec.DestinationSpec
import com.ramcosta.composedestinations.spec.DirectionNavGraphSpec
import com.ramcosta.composedestinations.utils.destination
import com.ramcosta.composedestinations.utils.startDestination

internal class DeepLinkNavigator(
    private val navController: NavController,
    private val navigator: DestinationsNavigator,
    private val onLeavePlayer: () -> Unit,
    private val onSearch: (String) -> Unit,
    private val onDeliverUri: (String) -> Unit,
) {
    private val currentScreen: DestinationSpec?
        get() = navController.currentBackStackEntry?.destination()

    private val currentTab: DirectionNavGraphSpec
        get() = listOf(LibraryGraph, SearchGraph, SettingsGraph)
            .find { navigator.getBackStackEntry(it.startDestination) != null }
            ?: HomeGraph

    fun open(action: DeepLinkAction, link: PendingDeepLink) {
        leavePlayer()

        when (action) {
            is DeepLinkAction.OpenMedia -> openMedia(action.media, action.season)

            is DeepLinkAction.OpenLinksSheet -> {
                openMedia(action.media, season = action.episode?.season)
                navigator.navigate(
                    MediaLinksBottomSheetDestination(media = action.media, episode = action.episode),
                )
            }

            is DeepLinkAction.OpenProviderSettings -> openProviderSettings(action.providerId, link)

            is DeepLinkAction.OpenAddProvider -> {
                navigator.navigate(
                    AddProviderScreenDestination(initialSelectedRepositoryFilter = action.repository),
                )
                action.provider?.let {
                    navigator.navigate(ProviderDetailsBottomSheetDestination(metadata = it))
                }
            }

            is DeepLinkAction.OpenSearch -> openSearch(action.query)

            is DeepLinkAction.OpenSection -> openSection(action.target)

            is DeepLinkAction.ConfirmRepository,
            is DeepLinkAction.Fail -> Unit
        }
    }

    private fun leavePlayer() {
        if (currentScreen != PlayerScreenDestination && currentScreen != PlayerSplashScreenDestination) return

        while (
            currentScreen == PlayerScreenDestination ||
            currentScreen == PlayerSplashScreenDestination ||
            currentScreen == MediaLinksBottomSheetDestination
        ) {
            if (!navigator.popBackStack()) break
        }

        onLeavePlayer()
    }

    private fun openMedia(media: MediaMetadata, season: Int?) {
        val direction = when (currentTab) {
            LibraryGraph -> LibraryCommonMediaScreenDestination(
                media = media,
                isTogglingLibrary = false,
                initialSeason = season,
            )

            SearchGraph -> SearchCommonMediaScreenDestination(
                media = media,
                isTogglingLibrary = false,
                initialSeason = season,
            )

            SettingsGraph -> SettingsCommonMediaScreenDestination(
                media = media,
                isTogglingLibrary = false,
                initialSeason = season,
            )

            else -> HomeCommonMediaScreenDestination(
                media = media,
                isTogglingLibrary = false,
                initialSeason = season,
            )
        }

        navigator.navigate(direction)
    }

    private fun openProviderSettings(providerId: String, link: PendingDeepLink) {
        val isShowing = currentScreen == ProviderSettingsScreenDestination &&
            navController.currentBackStackEntry
                ?.let { ProviderSettingsScreenDestination.argsFrom(it.arguments).id } == providerId

        if (!shouldOpenProviderSettings(link, isShowing)) return

        onDeliverUri(link.uri)
        navigator.navigate(ProviderSettingsScreenDestination(id = providerId)) {
            if (isShowing) {
                popUpTo(ProviderSettingsScreenDestination) {
                    inclusive = true
                }
            }
        }
    }

    private fun openSearch(query: String?) {
        openTab(SearchGraph)

        query?.let(onSearch)
    }

    private fun openSection(target: SectionTarget) {
        when (target) {
            SectionTarget.HOME -> openTab(HomeGraph)

            SectionTarget.LIBRARY -> openTab(LibraryGraph)

            SectionTarget.SETTINGS -> openTab(SettingsGraph)

            SectionTarget.DOWNLOADS -> {
                openTab(SettingsGraph)
                navigator.navigate(DownloadsTweakScreenDestination) {
                    launchSingleTop = true
                }
            }
        }
    }

    private fun openTab(tab: DirectionNavGraphSpec) {
        navigator.bottomBarNavigate(
            screen = tab,
            currentSelectedScreen = currentScreen ?: return,
            currentNavGraph = currentTab,
        )
        navigator.popBackStack(tab.startDestination, inclusive = false)
    }
}
