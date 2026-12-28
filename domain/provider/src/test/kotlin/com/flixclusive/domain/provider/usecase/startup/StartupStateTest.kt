package com.flixclusive.domain.provider.usecase.startup

import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class StartupStateTest {
    @Test
    fun `an unresolved session should be restoring even when a user exists`() {
        expectThat(resolve(isSessionResolved = false)).isEqualTo(StartupState.RestoringSession)
    }

    @Test
    fun `a first launch should need onboarding`() {
        expectThat(resolve(isFirstLaunch = true)).isEqualTo(StartupState.NeedsOnboarding)
    }

    @Test
    fun `no user should need a profile`() {
        expectThat(resolve(userId = null, initializedUserId = null)).isEqualTo(StartupState.NeedsProfile)
    }

    @Test
    fun `providers that are not initialized should still be loading`() {
        expectThat(resolve(initializedUserId = null)).isEqualTo(StartupState.LoadingProviders("a"))
    }

    @Test
    fun `providers initialized for another user should still be loading`() {
        expectThat(resolve(initializedUserId = "b")).isEqualTo(StartupState.LoadingProviders("a"))
    }

    @Test
    fun `providers initialized for the current user should be ready`() {
        expectThat(resolve()).isEqualTo(StartupState.Ready("a"))
    }

    private fun resolve(
        isSessionResolved: Boolean = true,
        isFirstLaunch: Boolean = false,
        userId: String? = "a",
        initializedUserId: String? = "a",
    ) = resolveStartupState(
        isSessionResolved = isSessionResolved,
        isFirstLaunch = isFirstLaunch,
        userId = userId,
        initializedUserId = initializedUserId,
    )
}
