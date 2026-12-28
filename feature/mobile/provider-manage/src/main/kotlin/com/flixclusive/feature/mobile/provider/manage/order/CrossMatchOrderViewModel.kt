package com.flixclusive.feature.mobile.provider.manage.order

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flixclusive.core.common.dispatchers.AppDispatchers
import com.flixclusive.domain.provider.usecase.get.GetCrossMatchProvidersUseCase
import com.flixclusive.domain.provider.usecase.manage.InitializeProvidersUseCase
import com.flixclusive.domain.provider.usecase.manage.SetCrossMatchOrderUseCase
import com.flixclusive.model.provider.ProviderMetadata
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class CrossMatchOrderViewModel @Inject constructor(
    initializeProviders: InitializeProvidersUseCase,
    getCrossMatchProviders: GetCrossMatchProvidersUseCase,
    private val setCrossMatchOrder: SetCrossMatchOrderUseCase,
    private val appDispatchers: AppDispatchers,
) : ViewModel() {
    private var saveJob: Job? = null

    val providers: StateFlow<List<ProviderMetadata>?> = initializeProviders.isInitializing
        .flatMapLatest { isInitializing ->
            if (isInitializing) flowOf(null) else getCrossMatchProviders()
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    fun onReorder(providerIds: List<String>) {
        val previousSave = saveJob
        saveJob = appDispatchers.ioScope.launch {
            previousSave?.join()
            setCrossMatchOrder(providerIds)
        }
    }
}
