package com.flixclusive.mobile.deeplink

import com.flixclusive.core.common.locale.UiText
import com.flixclusive.core.navigation.deeplink.SectionTarget
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.provider.ProviderMetadata
import com.flixclusive.model.provider.Repository

internal sealed interface DeepLinkAction {
    data class OpenMedia(
        val media: PartialMedia,
        val season: Int?,
    ) : DeepLinkAction

    data class OpenLinksSheet(
        val media: MediaMetadata,
        val episode: Episode?,
    ) : DeepLinkAction

    data class OpenProviderSettings(
        val providerId: String,
    ) : DeepLinkAction

    data class ConfirmRepository(
        val repository: Repository,
        val providerId: String?,
    ) : DeepLinkAction

    data class OpenAddProvider(
        val repository: Repository,
        val provider: ProviderMetadata?,
    ) : DeepLinkAction

    data class OpenSearch(
        val query: String?,
    ) : DeepLinkAction

    data class OpenSection(
        val target: SectionTarget,
    ) : DeepLinkAction

    data class Fail(
        val message: UiText,
    ) : DeepLinkAction
}
