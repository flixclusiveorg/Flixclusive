package com.flixclusive.mobile.deeplink

import com.flixclusive.model.provider.Repository
import kotlinx.coroutines.CompletableJob

internal class PendingDeepLink(
    val uri: String,
    val isConsumed: Boolean = false,
)

internal sealed interface DeepLinkState {
    data object Idle : DeepLinkState

    class Loading(
        val link: PendingDeepLink,
    ) : DeepLinkState

    class Confirming(
        val link: PendingDeepLink,
        val repository: Repository,
        val confirmation: CompletableJob,
    ) : DeepLinkState

    class Resolved(
        val link: PendingDeepLink,
        val action: DeepLinkAction,
    ) : DeepLinkState
}
