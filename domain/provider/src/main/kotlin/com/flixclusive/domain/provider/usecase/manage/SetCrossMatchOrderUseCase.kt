package com.flixclusive.domain.provider.usecase.manage

interface SetCrossMatchOrderUseCase {
    suspend operator fun invoke(providerIds: List<String>)
}
