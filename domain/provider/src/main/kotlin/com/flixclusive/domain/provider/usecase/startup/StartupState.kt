package com.flixclusive.domain.provider.usecase.startup

sealed interface StartupState {
    data object RestoringSession : StartupState

    data object NeedsOnboarding : StartupState

    data object NeedsProfile : StartupState

    data class LoadingProviders(
        val userId: String,
    ) : StartupState

    data class Ready(
        val userId: String,
    ) : StartupState
}

fun resolveStartupState(
    isSessionResolved: Boolean,
    isFirstLaunch: Boolean,
    userId: String?,
    initializedUserId: String?,
): StartupState {
    return when {
        !isSessionResolved -> StartupState.RestoringSession
        isFirstLaunch -> StartupState.NeedsOnboarding
        userId == null -> StartupState.NeedsProfile
        initializedUserId != userId -> StartupState.LoadingProviders(userId)
        else -> StartupState.Ready(userId)
    }
}
