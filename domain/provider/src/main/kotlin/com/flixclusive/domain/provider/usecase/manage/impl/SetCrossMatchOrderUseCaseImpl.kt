package com.flixclusive.domain.provider.usecase.manage.impl

import com.flixclusive.core.datastore.DataStoreManager
import com.flixclusive.core.datastore.DataStoreManager.Companion.updateUserPrefs
import com.flixclusive.core.datastore.model.user.ProviderPreferences
import com.flixclusive.core.datastore.model.user.UserPreferences
import com.flixclusive.domain.provider.usecase.manage.SetCrossMatchOrderUseCase
import com.flixclusive.domain.provider.util.mergeCrossMatchOrder
import javax.inject.Inject

internal class SetCrossMatchOrderUseCaseImpl @Inject constructor(
    private val dataStoreManager: DataStoreManager,
) : SetCrossMatchOrderUseCase {
    override suspend fun invoke(providerIds: List<String>) {
        dataStoreManager.updateUserPrefs<ProviderPreferences>(UserPreferences.PROVIDER_PREFS_KEY) {
            it.copy(crossMatchOrder = mergeCrossMatchOrder(it.crossMatchOrder, providerIds))
        }
    }
}
