package com.flixclusive.feature.mobile.player.util

import com.flixclusive.core.database.entity.provider.CachedStream
import com.flixclusive.core.navigation.navargs.PlaybackRequest
import com.flixclusive.model.media.common.tv.Episode
import java.io.Serializable

internal data class SavedPlayback(
    val episode: Episode?,
    val providerId: String,
    val serverUrl: String?,
) : Serializable

internal fun PlaybackRequest.FromProvider.episodeToPlay(saved: SavedPlayback?): Episode? =
    if (saved == null) episode else saved.episode

internal fun PlaybackRequest.FromProvider.providerToPlay(saved: SavedPlayback?): String =
    saved?.providerId ?: media.providerId

internal fun PlaybackRequest.FromProvider.serverToPlay(
    saved: SavedPlayback?,
    streams: List<CachedStream>,
): String? {
    if (saved == null) return preferredStreamUrl

    return saved.serverUrl?.takeIf { url -> streams.any { it.url == url && it.isValid } }
}
