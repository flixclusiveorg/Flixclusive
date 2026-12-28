package com.flixclusive.domain.provider.usecase.get.impl

import android.content.Context
import com.flixclusive.core.common.dispatchers.AppDispatchers
import com.flixclusive.core.datastore.DataStoreManager
import com.flixclusive.core.datastore.DataStoreManager.Companion.getUserPrefsAsFlow
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.datastore.model.user.ProviderPreferences
import com.flixclusive.core.datastore.model.user.UserPreferences
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.domain.provider.usecase.get.GetCrossMatchProvidersUseCase
import com.flixclusive.domain.provider.util.sortedByCrossMatchOrder
import com.flixclusive.domain.provider.util.toCrossMatchCandidate
import com.flixclusive.model.provider.ProviderMetadata
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import javax.inject.Inject

internal class GetCrossMatchProvidersUseCaseImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val providerRepository: ProviderRepository,
    private val userSessionDataStore: UserSessionDataStore,
    private val dataStoreManager: DataStoreManager,
    private val appDispatchers: AppDispatchers,
) : GetCrossMatchProvidersUseCase {
    override fun invoke(): Flow<List<ProviderMetadata>> {
        return userSessionDataStore.currentUserId
            .filterNotNull()
            .flatMapLatest { userId ->
                val streamProviders = providerRepository
                    .getProvidersAsFlow(userId)
                    .mapLatest { providers ->
                        providers
                            .mapNotNull { it.toCrossMatchCandidate(context) }
                            .filterNot { it.isSubtitlesOnly }
                            .map { it.metadata }
                    }

                val order = dataStoreManager
                    .getUserPrefsAsFlow<ProviderPreferences>(UserPreferences.PROVIDER_PREFS_KEY)
                    .map { it.crossMatchOrder }
                    .distinctUntilChanged()

                combine(streamProviders, order) { providers, savedOrder ->
                    providers.sortedByCrossMatchOrder(savedOrder) { it.id }
                }
            }.distinctUntilChanged()
            .flowOn(appDispatchers.io)
    }
}
