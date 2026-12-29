package com.flixclusive.mobile

import com.flixclusive.domain.provider.usecase.startup.StartupState
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class StartupGateTest {
    @Test
    fun `opens for every state when the launch is not restored`() {
        val states = listOf(
            StartupState.RestoringSession,
            StartupState.NeedsOnboarding,
            StartupState.NeedsProfile,
            StartupState.LoadingProviders(USER_ID),
            StartupState.Ready(USER_ID),
        )

        states.forEach { state ->
            expectThat(resolveStartupGate(isRestored = false, state = state)).isEqualTo(StartupGate.OPEN)
        }
    }

    @Test
    fun `holds a restored launch while the session is being restored`() {
        expectRestoredGate(StartupState.RestoringSession, StartupGate.HOLD)
    }

    @Test
    fun `holds a restored launch while providers are loading`() {
        expectRestoredGate(StartupState.LoadingProviders(USER_ID), StartupGate.HOLD)
    }

    @Test
    fun `opens a restored launch once it is ready`() {
        expectRestoredGate(StartupState.Ready(USER_ID), StartupGate.OPEN)
    }

    @Test
    fun `discards the restored stack when a profile is needed`() {
        expectRestoredGate(StartupState.NeedsProfile, StartupGate.OPEN_DISCARDING_STACK)
    }

    @Test
    fun `discards the restored stack when onboarding is needed`() {
        expectRestoredGate(StartupState.NeedsOnboarding, StartupGate.OPEN_DISCARDING_STACK)
    }

    private fun expectRestoredGate(state: StartupState, expected: StartupGate) {
        expectThat(resolveStartupGate(isRestored = true, state = state)).isEqualTo(expected)
    }

    private companion object {
        const val USER_ID = "user-id"
    }
}
