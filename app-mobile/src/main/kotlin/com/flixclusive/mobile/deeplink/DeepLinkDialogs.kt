package com.flixclusive.mobile.deeplink

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.flixclusive.R
import com.flixclusive.core.presentation.common.components.GradientCircularProgressIndicator
import com.flixclusive.core.presentation.common.components.isLoadingWithDelay
import com.flixclusive.core.presentation.mobile.components.material3.dialog.CommonAlertDialog
import com.flixclusive.core.presentation.mobile.components.material3.dialog.TextAlertDialog
import com.flixclusive.model.provider.Repository
import com.flixclusive.core.strings.R as LocaleR

private const val PROGRESS_DIALOG_DELAY = 300L

@Composable
internal fun DeepLinkDialogs(
    state: DeepLinkState,
    onDismiss: (PendingDeepLink) -> Unit,
) {
    when (state) {
        is DeepLinkState.Loading -> DeepLinkProgressDialog(
            onCancel = { onDismiss(state.link) },
        )

        is DeepLinkState.Confirming -> ConfirmRepositoryDialog(
            repository = state.repository,
            onConfirm = { state.confirmation.complete() },
            onDismiss = { onDismiss(state.link) },
        )

        DeepLinkState.Idle,
        is DeepLinkState.Resolved -> Unit
    }
}

@Composable
private fun DeepLinkProgressDialog(onCancel: () -> Unit) {
    if (!isLoadingWithDelay(PROGRESS_DIALOG_DELAY)) return

    CommonAlertDialog(
        onDismiss = onCancel,
        dialogProperties = DialogProperties(dismissOnClickOutside = false),
        action = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
            ) {
                Text(text = stringResource(LocaleR.string.label_cancel))
            }
        },
    ) {
        GradientCircularProgressIndicator(
            size = 40.dp,
            colors = listOf(
                MaterialTheme.colorScheme.primary,
                MaterialTheme.colorScheme.tertiary,
            ),
            modifier = Modifier.padding(10.dp),
        )

        Text(
            text = stringResource(R.string.deep_link_opening),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(10.dp),
        )
    }
}

@Composable
private fun ConfirmRepositoryDialog(
    repository: Repository,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    TextAlertDialog(
        title = stringResource(R.string.deep_link_add_repository_title),
        message = stringResource(
            R.string.deep_link_add_repository_message,
            "${repository.owner}/${repository.name}",
        ),
        confirmButtonLabel = stringResource(LocaleR.string.add),
        dismissOnConfirm = false,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
