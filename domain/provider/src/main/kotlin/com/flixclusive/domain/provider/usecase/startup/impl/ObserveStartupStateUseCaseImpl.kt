package com.flixclusive.domain.provider.usecase.startup.impl

import com.flixclusive.core.datastore.DataStoreManager
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.data.database.repository.UserAuthRepository
import com.flixclusive.domain.provider.usecase.manage.InitializeProvidersUseCase
import com.flixclusive.domain.provider.usecase.startup.ObserveStartupStateUseCase
import com.flixclusive.domain.provider.usecase.startup.StartupState
import com.flixclusive.domain.provider.usecase.startup.resolveStartupState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class ObserveStartupStateUseCaseImpl @Inject constructor(
    private val userAuthRepository: UserAuthRepository,
    private val dataStoreManager: DataStoreManager,
    private val userSessionDataStore: UserSessionDataStore,
    private val initializeProviders: InitializeProvidersUseCase,
) : ObserveStartupStateUseCase {
    override fun invoke(): Flow<StartupState> {
        return combine(
            userAuthRepository.isSessionResolved,
            dataStoreManager.getSystemPrefs().map { it.isFirstTimeUserLaunch },
            userSessionDataStore.currentUserId,
            initializeProviders.initializedUserId,
            userAuthRepository.isSessionRejected,
        ) { isSessionResolved, isFirstLaunch, userId, initializedUserId, _ ->
            resolveStartupState(
                isSessionResolved = isSessionResolved,
                isFirstLaunch = isFirstLaunch,
                userId = userId.takeUnless { userAuthRepository.isSessionRejected.value },
                initializedUserId = initializedUserId,
            )
        }.distinctUntilChanged()
    }
}
