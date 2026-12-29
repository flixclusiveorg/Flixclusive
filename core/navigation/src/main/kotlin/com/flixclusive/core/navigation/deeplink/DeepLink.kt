package com.flixclusive.core.navigation.deeplink

import com.flixclusive.model.media.common.MediaType

sealed interface DeepLink {
    data class Media(
        val type: MediaType,
        val providerId: String,
        val mediaId: String,
        val title: String?,
        val season: Int? = null,
    ) : DeepLink

    data class Play(
        val media: Media,
        val season: Int?,
        val episode: Int?,
    ) : DeepLink

    data class ProviderSettings(
        val providerId: String,
    ) : DeepLink

    data class AddProvider(
        val repositoryUrl: String,
        val providerId: String,
    ) : DeepLink

    data class AddRepository(
        val repositoryUrl: String,
    ) : DeepLink

    data class Search(
        val query: String?,
    ) : DeepLink

    data class Section(
        val target: SectionTarget,
    ) : DeepLink
}

enum class SectionTarget { HOME, LIBRARY, DOWNLOADS, SETTINGS }
