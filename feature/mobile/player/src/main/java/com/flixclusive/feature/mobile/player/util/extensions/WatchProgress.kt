package com.flixclusive.feature.mobile.player.util.extensions

import com.flixclusive.core.database.entity.watched.WatchProgress
import com.flixclusive.data.database.repository.WatchProgressRepository
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode

internal suspend fun WatchProgressRepository.getSavedProgress(
    media: MediaMetadata,
    episode: Episode?,
    ownerId: String,
): WatchProgress? =
    when (media.type) {
        MediaType.MOVIE -> get(id = media.id, ownerId = ownerId, type = media.type)?.watchData

        MediaType.SHOW -> episode?.let {
            getEpisodeProgress(
                tvShowId = media.id,
                seasonNumber = it.season,
                episodeNumber = it.number,
                ownerId = ownerId,
            )
        }
    }
