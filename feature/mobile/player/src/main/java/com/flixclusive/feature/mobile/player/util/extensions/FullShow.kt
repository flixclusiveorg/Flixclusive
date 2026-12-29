package com.flixclusive.feature.mobile.player.util.extensions

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.tv.Season
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration.Companion.seconds

private val LoadDelays = listOf(0.seconds, 5.seconds, 30.seconds)

internal fun MediaMetadata?.releasedSeasons(): List<Season> =
    (this as? Show)?.seasons?.filter { it.isReleased }.orEmpty()

internal suspend fun awaitFullShow(
    media: PartialMedia,
    canLoad: Flow<Boolean>,
    load: suspend (PartialMedia) -> MediaMetadata?,
): Show? = canLoad
    .distinctUntilChanged()
    .transformLatest { isPossible ->
        if (!isPossible) return@transformLatest

        for (loadDelay in LoadDelays) {
            delay(loadDelay)

            val show = load(media) as? Show ?: continue
            if (show.id != media.id || show.providerId != media.providerId) continue

            emit(show)
            return@transformLatest
        }
    }.firstOrNull()
