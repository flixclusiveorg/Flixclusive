package com.flixclusive.domain.provider.util

import android.content.Context
import com.flixclusive.core.util.exception.safeCall
import com.flixclusive.data.provider.repository.ProviderResponseWrapper
import com.flixclusive.model.provider.ProviderMetadata
import com.flixclusive.provider.capability.CrossMatchProviderApi
import com.flixclusive.provider.capability.MediaLinkProviderApi
import com.flixclusive.provider.capability.MediaLinkType

internal data class CrossMatchCandidate(
    val metadata: ProviderMetadata,
    val crossMatchApi: CrossMatchProviderApi,
    val mediaLinkApi: MediaLinkProviderApi,
    val isSubtitlesOnly: Boolean,
)

internal suspend fun ProviderResponseWrapper.toCrossMatchCandidate(context: Context): CrossMatchCandidate? {
    if (!isCrossMatchEnabled || !isMediaLinkEnabled) return null

    val plugin = plugin ?: return null
    val metadata = metadata ?: return null

    return safeCall {
        val crossMatchApi = plugin.getCrossMatchApi(context) ?: return@safeCall null
        val mediaLinkApi = plugin.getMediaLinkApi(context) ?: return@safeCall null

        CrossMatchCandidate(
            metadata = metadata,
            crossMatchApi = crossMatchApi,
            mediaLinkApi = mediaLinkApi,
            isSubtitlesOnly = mediaLinkApi.supportedLinkTypes == setOf(MediaLinkType.SUBTITLES),
        )
    }
}
