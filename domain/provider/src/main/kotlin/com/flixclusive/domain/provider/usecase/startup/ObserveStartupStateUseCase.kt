package com.flixclusive.domain.provider.usecase.startup

import kotlinx.coroutines.flow.Flow

interface ObserveStartupStateUseCase {
    operator fun invoke(): Flow<StartupState>
}
