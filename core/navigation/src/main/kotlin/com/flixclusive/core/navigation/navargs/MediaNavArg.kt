package com.flixclusive.core.navigation.navargs

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.PartialMedia

fun MediaMetadata.toNavArg(): PartialMedia {
    if (this is PartialMedia) return this

    return PartialMedia(
        type = type,
        id = id,
        title = title,
        providerId = providerId,
        posterImage = posterImage,
        adult = adult,
        externalIds = externalIds,
        customProperties = customProperties,
        genres = genres,
        homePage = homePage,
        backdropImage = backdropImage,
        logoImage = logoImage,
        releaseDate = releaseDate,
        rating = rating,
        language = language,
        overview = overview,
        certification = certification,
    )
}

fun PlaybackRequest.toNavArg(): PlaybackRequest = when (this) {
    is PlaybackRequest.FromProvider -> copy(media = media.toNavArg())
    is PlaybackRequest.FromDownload -> this
}
