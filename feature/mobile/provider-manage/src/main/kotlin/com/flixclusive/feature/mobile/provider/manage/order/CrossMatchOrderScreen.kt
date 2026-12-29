package com.flixclusive.feature.mobile.provider.manage.order

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flixclusive.core.common.domain.Async
import com.flixclusive.core.navigation.navigator.NavigateBack
import com.flixclusive.core.presentation.common.util.DummyDataForPreview
import com.flixclusive.core.presentation.mobile.components.EmptyDataMessage
import com.flixclusive.core.presentation.mobile.components.material3.topbar.CommonTopBar
import com.flixclusive.core.presentation.mobile.theme.FlixclusiveTheme
import com.flixclusive.core.presentation.mobile.util.LocalGlobalScaffoldPadding
import com.flixclusive.feature.mobile.provider.manage.R
import com.flixclusive.model.provider.ProviderMetadata
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.ExternalModuleGraph
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import com.flixclusive.core.strings.R as LocaleR

private const val LOADING_ITEMS = 6

@Destination<ExternalModuleGraph>
@Composable
internal fun CrossMatchOrderScreen(
    navigator: NavigateBack,
    viewModel: CrossMatchOrderViewModel = hiltViewModel(),
) {
    val providers by viewModel.providers.collectAsStateWithLifecycle()

    CrossMatchOrderScreenContent(
        providers = providers,
        onReorder = viewModel::onReorder,
        onNavigateBack = navigator::navigateBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CrossMatchOrderScreenContent(
    providers: Async<List<ProviderMetadata>>,
    onReorder: (List<String>) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            CommonTopBar(
                title = stringResource(LocaleR.string.cross_match_order),
                onNavigate = onNavigateBack,
                scrollBehavior = scrollBehavior,
            )
        },
        modifier = Modifier
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .padding(LocalGlobalScaffoldPadding.current),
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)

        when (providers) {
            is Async.Loading -> LoadingProviders(modifier = contentModifier)

            is Async.Failure -> {
                EmptyDataMessage(
                    description = providers.message.asString(),
                    modifier = contentModifier,
                )
            }

            is Async.Success -> {
                if (providers.data.isEmpty()) {
                    EmptyDataMessage(
                        description = stringResource(R.string.cross_match_order_empty),
                        modifier = contentModifier,
                    )
                } else {
                    ReorderableProviders(
                        providers = providers.data,
                        onReorder = onReorder,
                        modifier = contentModifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReorderableProviders(
    providers: List<ProviderMetadata>,
    onReorder: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var items by remember { mutableStateOf(providers) }

    LaunchedEffect(providers) {
        items = items.updatedWith(providers)
    }

    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val reorderableState = rememberReorderableLazyListState(listState) { from, to ->
        val fromIndex = items.indexOfFirst { it.id == from.key }
        val toIndex = items.indexOfFirst { it.id == to.key }

        if (fromIndex != -1 && toIndex != -1) {
            items = items.move(fromIndex, toIndex)
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
    }

    val moveAndSave = { from: Int, to: Int ->
        items = items.move(from, to)
        onReorder(items.map { it.id })
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier,
    ) {
        item {
            OrderExplanation()
        }

        itemsIndexed(
            items = items,
            key = { _, provider -> provider.id },
        ) { index, provider ->
            ReorderableItem(
                state = reorderableState,
                key = provider.id,
            ) { isDragging ->
                CrossMatchOrderItem(
                    provider = provider,
                    position = index + 1,
                    isDragging = isDragging,
                    onMoveUp = if (index > 0) {
                        { moveAndSave(index, index - 1) }
                    } else {
                        null
                    },
                    onMoveDown = if (index < items.lastIndex) {
                        { moveAndSave(index, index + 1) }
                    } else {
                        null
                    },
                    dragHandleModifier = Modifier.draggableHandle(
                        onDragStarted = {
                            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        },
                        onDragStopped = {
                            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                            onReorder(items.map { it.id })
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun LoadingProviders(modifier: Modifier = Modifier) {
    LazyColumn(
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false,
        modifier = modifier,
    ) {
        item {
            OrderExplanation()
        }

        items(LOADING_ITEMS) {
            CrossMatchOrderItemPlaceholder()
        }
    }
}

@Composable
private fun OrderExplanation() {
    Text(
        text = stringResource(R.string.cross_match_order_explanation),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalContentColor.current.copy(0.6f),
        modifier = Modifier.padding(horizontal = 5.dp),
    )
}

private fun <T> List<T>.move(from: Int, to: Int): List<T> =
    toMutableList().apply { add(to, removeAt(from)) }

@Preview
@Composable
private fun CrossMatchOrderScreenPreview() {
    FlixclusiveTheme {
        Surface {
            CrossMatchOrderScreenContent(
                providers = Async.Success(
                    List(5) {
                        DummyDataForPreview.getProviderMetadata(
                            id = it.toString(),
                            name = "Provider #$it",
                        )
                    },
                ),
                onReorder = {},
                onNavigateBack = {},
            )
        }
    }
}

@Preview
@Composable
private fun CrossMatchOrderScreenEmptyPreview() {
    FlixclusiveTheme {
        Surface {
            CrossMatchOrderScreenContent(
                providers = Async.Success(emptyList()),
                onReorder = {},
                onNavigateBack = {},
            )
        }
    }
}

@Preview
@Composable
private fun CrossMatchOrderScreenLoadingPreview() {
    FlixclusiveTheme {
        Surface {
            CrossMatchOrderScreenContent(
                providers = Async.Loading,
                onReorder = {},
                onNavigateBack = {},
            )
        }
    }
}
