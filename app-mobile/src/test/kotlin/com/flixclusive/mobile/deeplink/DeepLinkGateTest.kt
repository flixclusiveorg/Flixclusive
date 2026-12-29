package com.flixclusive.mobile.deeplink

import android.content.Intent
import com.flixclusive.domain.provider.usecase.startup.StartupState
import com.ramcosta.composedestinations.generated.appmobile.destinations.HomeCommonMediaScreenDestination
import com.ramcosta.composedestinations.generated.appupdates.destinations.AppUpdatesScreenDestination
import com.ramcosta.composedestinations.generated.home.destinations.HomeScreenDestination
import com.ramcosta.composedestinations.generated.onboarding.destinations.OnboardingScreenDestination
import com.ramcosta.composedestinations.generated.player.destinations.PlayerScreenDestination
import com.ramcosta.composedestinations.generated.player.destinations.PlayerSplashScreenDestination
import com.ramcosta.composedestinations.generated.splashscreen.destinations.SplashScreenDestination
import com.ramcosta.composedestinations.generated.useradd.destinations.AddUserScreenDestination
import com.ramcosta.composedestinations.generated.useredit.destinations.PinSetupScreenDestination
import com.ramcosta.composedestinations.generated.useredit.destinations.PinVerifyScreenDestination
import com.ramcosta.composedestinations.generated.useredit.destinations.UserAvatarSelectScreenDestination
import com.ramcosta.composedestinations.generated.useredit.destinations.UserEditScreenDestination
import com.ramcosta.composedestinations.generated.userprofiles.destinations.UserProfilesScreenDestination
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isFalse
import strikt.assertions.isTrue

class DeepLinkGateTest {
    @Test
    fun `links should open once ready on a regular screen`() {
        listOf(
            HomeScreenDestination,
            HomeCommonMediaScreenDestination,
            PlayerScreenDestination,
            PlayerSplashScreenDestination,
        ).forEach {
            expectThat(canOpenDeepLink(StartupState.Ready(USER_ID), it)).describedAs(it.route).isTrue()
        }
    }

    @Test
    fun `links should wait on startup and profile screens`() {
        listOf(
            SplashScreenDestination,
            OnboardingScreenDestination,
            AddUserScreenDestination,
            UserProfilesScreenDestination,
            UserEditScreenDestination,
            UserAvatarSelectScreenDestination,
            PinSetupScreenDestination,
            PinVerifyScreenDestination,
            AppUpdatesScreenDestination,
        ).forEach {
            expectThat(canOpenDeepLink(StartupState.Ready(USER_ID), it)).describedAs(it.route).isFalse()
        }
    }

    @Test
    fun `links should wait until startup is ready`() {
        listOf(
            StartupState.RestoringSession,
            StartupState.NeedsOnboarding,
            StartupState.NeedsProfile,
            StartupState.LoadingProviders(USER_ID),
        ).forEach {
            expectThat(canOpenDeepLink(it, HomeScreenDestination)).describedAs("$it").isFalse()
        }
    }

    @Test
    fun `provider settings should open when they are not showing`() {
        listOf(true, false).forEach {
            val link = PendingDeepLink(LOGIN_LINK, isConsumed = it)

            expectThat(shouldOpenProviderSettings(link, isShowing = false)).describedAs("$it").isTrue()
        }
    }

    @Test
    fun `showing provider settings should stay when they consumed the link`() {
        val link = PendingDeepLink(LOGIN_LINK, isConsumed = true)

        expectThat(shouldOpenProviderSettings(link, isShowing = true)).isFalse()
    }

    @Test
    fun `showing provider settings should reopen when they missed the link data`() {
        expectThat(shouldOpenProviderSettings(PendingDeepLink(LOGIN_LINK), isShowing = true)).isTrue()
        expectThat(shouldOpenProviderSettings(PendingDeepLink(SETTINGS_LINK), isShowing = true)).isFalse()
    }

    @Test
    fun `a view intent should be accepted`() {
        expectThat(shouldAcceptIntent(Intent.ACTION_VIEW, flags = 0, isRestored = false)).isTrue()
        expectThat(shouldAcceptIntent(Intent.ACTION_VIEW, Intent.FLAG_ACTIVITY_NEW_TASK, isRestored = false)).isTrue()
    }

    @Test
    fun `an intent of a restored activity should be ignored`() {
        expectThat(shouldAcceptIntent(Intent.ACTION_VIEW, flags = 0, isRestored = true)).isFalse()
    }

    @Test
    fun `an intent with another action should be ignored`() {
        expectThat(shouldAcceptIntent(Intent.ACTION_MAIN, flags = 0, isRestored = false)).isFalse()
        expectThat(shouldAcceptIntent(action = null, flags = 0, isRestored = false)).isFalse()
    }

    @Test
    fun `an intent replayed from recents should be ignored`() {
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY

        expectThat(shouldAcceptIntent(Intent.ACTION_VIEW, flags, isRestored = false)).isFalse()
    }
}

private const val USER_ID = "user"
private const val SETTINGS_LINK = "flixclusive://provider/p/settings"
private const val LOGIN_LINK = "$SETTINGS_LINK?code=c"
