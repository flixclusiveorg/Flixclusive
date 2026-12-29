package com.flixclusive.mobile.deeplink

import android.content.Intent
import com.flixclusive.domain.provider.usecase.startup.StartupState
import com.ramcosta.composedestinations.generated.appupdates.destinations.AppUpdatesScreenDestination
import com.ramcosta.composedestinations.generated.onboarding.destinations.OnboardingScreenDestination
import com.ramcosta.composedestinations.generated.splashscreen.destinations.SplashScreenDestination
import com.ramcosta.composedestinations.generated.useradd.destinations.AddUserScreenDestination
import com.ramcosta.composedestinations.generated.useredit.destinations.PinSetupScreenDestination
import com.ramcosta.composedestinations.generated.useredit.destinations.PinVerifyScreenDestination
import com.ramcosta.composedestinations.generated.useredit.destinations.UserAvatarSelectScreenDestination
import com.ramcosta.composedestinations.generated.useredit.destinations.UserEditScreenDestination
import com.ramcosta.composedestinations.generated.userprofiles.destinations.UserProfilesScreenDestination
import com.ramcosta.composedestinations.spec.Route

private val blockingRoutes = setOf<Route>(
    SplashScreenDestination,
    OnboardingScreenDestination,
    AddUserScreenDestination,
    UserProfilesScreenDestination,
    UserEditScreenDestination,
    UserAvatarSelectScreenDestination,
    PinSetupScreenDestination,
    PinVerifyScreenDestination,
    AppUpdatesScreenDestination,
)

internal fun canOpenDeepLink(state: StartupState, currentRoute: Route): Boolean =
    state is StartupState.Ready && currentRoute !in blockingRoutes

internal fun shouldOpenProviderSettings(link: PendingDeepLink, isShowing: Boolean): Boolean =
    !isShowing || (!link.isConsumed && '?' in link.uri)

internal fun shouldAcceptIntent(action: String?, flags: Int, isRestored: Boolean): Boolean =
    !isRestored &&
        action == Intent.ACTION_VIEW &&
        flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
