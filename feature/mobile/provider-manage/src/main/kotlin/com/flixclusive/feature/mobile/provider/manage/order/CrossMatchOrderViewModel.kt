package com.flixclusive.feature.mobile.provider.manage.order

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flixclusive.core.common.dispatchers.AppDispatchers
import com.flixclusive.domain.provider.usecase.get.GetCrossMatchProvidersUseCase
import com.flixclusive.domain.provider.usecase.manage.SetCrossMatchOrderUseCase
import com.flixclusive.model.provider.ProviderMetadata
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class CrossMatchOrderViewModel @Inject constructor(
    getCrossMatchProviders: GetCrossMatchProvidersUseCase,
    private val setCrossMatchOrder: SetCrossMatchOrderUseCase,
    private val appDispatchers: AppDispatchers,
) : ViewModel() {
    val providers: StateFlow<List<ProviderMetadata>?> = getCrossMatchProviders()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    fun onReorder(providerIds: List<String>) {
        appDispatchers.ioScope.launch {
            setCrossMatchOrder(providerIds)
        }
    }
}
