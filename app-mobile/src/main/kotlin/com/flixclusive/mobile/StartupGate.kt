package com.flixclusive.mobile

import com.flixclusive.domain.provider.usecase.startup.StartupState

internal enum class StartupGate { HOLD, OPEN, OPEN_DISCARDING_STACK }

internal fun resolveStartupGate(isRestored: Boolean, state: StartupState): StartupGate {
    if (!isRestored) return StartupGate.OPEN

    return when (state) {
        StartupState.RestoringSession,
        is StartupState.LoadingProviders -> StartupGate.HOLD

        StartupState.NeedsOnboarding,
        StartupState.NeedsProfile -> StartupGate.OPEN_DISCARDING_STACK

        is StartupState.Ready -> StartupGate.OPEN
    }
}
