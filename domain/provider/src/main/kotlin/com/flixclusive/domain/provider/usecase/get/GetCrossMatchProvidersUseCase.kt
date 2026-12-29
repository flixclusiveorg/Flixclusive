package com.flixclusive.domain.provider.usecase.get

import com.flixclusive.model.provider.ProviderMetadata
import kotlinx.coroutines.flow.Flow

interface GetCrossMatchProvidersUseCase {
    operator fun invoke(): Flow<List<ProviderMetadata>>
}
