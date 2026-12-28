package com.flixclusive.domain.provider.usecase.get.impl

import android.content.Context
import com.flixclusive.core.common.dispatchers.AppDispatchers
import com.flixclusive.core.common.locale.UiText
import com.flixclusive.core.common.provider.LoadLinksState
import com.flixclusive.core.datastore.DataStoreManager
import com.flixclusive.core.datastore.DataStoreManager.Companion.getUserPrefs
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.datastore.model.user.ProviderPreferences
import com.flixclusive.core.datastore.model.user.UserPreferences
import com.flixclusive.core.util.coroutines.mapAsync
import com.flixclusive.core.util.exception.safeCall
import com.flixclusive.core.util.log.errorLog
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.data.provider.repository.MediaLinksRepository
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.data.provider.util.extensions.toCachedLink
import com.flixclusive.domain.provider.R
import com.flixclusive.domain.provider.usecase.get.GetMediaLinksUseCase
import com.flixclusive.domain.provider.util.extensions.sendCrossMatchingMessage
import com.flixclusive.domain.provider.util.extensions.sendExtractingLinksMessage
import com.flixclusive.domain.provider.util.sortedByCrossMatchOrder
import com.flixclusive.domain.provider.util.toCrossMatchCandidate
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.provider.capability.CrossMatchProviderApi
import com.flixclusive.provider.capability.MediaLinkProviderApi
import com.flixclusive.provider.capability.MediaMetadataProviderApi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class GetMediaLinksUseCaseImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val mediaLinksRepository: MediaLinksRepository,
    private val userSessionDataStore: UserSessionDataStore,
    private val dataStoreManager: DataStoreManager,
    private val providerRepository: ProviderRepository,
    private val appDispatchers: AppDispatchers,
) : GetMediaLinksUseCase {
    override operator fun invoke(
        media: MediaMetadata,
        episode: Episode?,
    ) = channelFlow {
        val userId = userSessionDataStore.currentUserId.filterNotNull().first()
        val providers = providerRepository.getProviders(ownerId = userId)

        val existingCache = mediaLinksRepository.getLinksByProvider(
            ownerId = userId,
            mediaId = media.id,
            providerId = media.providerId,
            episodeNumber = episode?.number,
            seasonNumber = episode?.season
        )

        val expiredUrls = existingCache
            ?.streams
            .orEmpty()
            .filter { it.isExpired }
            .map { it.url }
        if (expiredUrls.isNotEmpty()) {
            mediaLinksRepository.deleteLinks(expiredUrls, userId)
        }

        if (existingCache != null && existingCache.hasValidLinks) {
            send(LoadLinksState.Success)
            return@channelFlow
        }

        if (providers.isEmpty()) {
            send(
                LoadLinksState.Unavailable(
                    UiText.from(R.string.get_media_links_error_empty_provider_list)
                )
            )
            return@channelFlow
        }

        mediaLinksRepository.upsertMedia(media)

        val provider = providerRepository.getProvider(media.providerId, userId)
        if (provider == null) {
            warnLog("Failed to fetch media links: no provider plugin found for id: ${media.providerId}")
        }

        val preferences = dataStoreManager.getUserPrefs<ProviderPreferences>(UserPreferences.PROVIDER_PREFS_KEY)
        val timeout = preferences.linksTimeoutSeconds.seconds
        val hasValidLinks = suspend {
            hasValidLinks(
                ownerId = userId,
                providerId = media.providerId,
                mediaId = media.id,
                episode = episode,
            )
        }

        val mediaLinksApi = safeCall { provider?.plugin?.getMediaLinkApi(context) }
        if (mediaLinksApi != null && provider?.isMediaLinkEnabled == true) {
            sendExtractingLinksMessage(provider.metadata!!)

            val success = withProviderTimeout(timeout, onTimeout = hasValidLinks) {
                try {
                    processProvider(
                        ownerId = userId,
                        mediaId = media.id,
                        providerId = media.providerId,
                        media = media,
                        episode = episode,
                        mediaLinksApi = mediaLinksApi,
                    )
                } catch (e: Throwable) {
                    currentCoroutineContext().ensureActive()
                    errorLog(e)
                    send(LoadLinksState.Error(e))
                    false
                }
            }

            if (success) {
                send(LoadLinksState.Success)
                return@channelFlow
            }
        }

        if (media.externalIds.isEmpty()) {
            send(
                LoadLinksState.Unavailable(
                    UiText.from(R.string.no_links_loaded_format_message, provider?.name ?: media.providerId),
                ),
            )
            return@channelFlow
        }

        send(LoadLinksState.Fetching(R.string.label_check_cross_match_providers))
        val providersMap = providers.associateBy { it.id }
        val candidates = providers
            .filter { it.id != media.providerId }
            .mapNotNull { it.toCrossMatchCandidate(context) }
            .sortedByCrossMatchOrder(preferences.crossMatchOrder) { it.metadata.id }

        if (candidates.isEmpty()) {
            warnLog("Failed to fetch media links: no cross-matcher API found among enabled providers")
            send(
                LoadLinksState.Unavailable(
                    if (provider == null) {
                        UiText.from(R.string.get_media_links_error_no_provider_plugin, media.providerId)
                    } else {
                        null
                    }
                )
            )
            return@channelFlow
        }

        val (subtitleProviders, streamProviders) = candidates.partition { it.isSubtitlesOnly }

        val subtitlesFetchJob = async {
            subtitleProviders.mapAsync { (providerMeta, crossMatcherApi, mediaLinkApi) ->
                val success = withProviderTimeout(timeout, onTimeout = hasValidLinks) {
                    val crossMatchedMedia = getCrossMatchedMedia(media, crossMatcherApi)
                    if (crossMatchedMedia == null) {
                        warnLog(
                            "Cross-matching failed for subtitle-only provider ${providerMeta.name} with media ${media.title} (${media.id})"
                        )
                        return@withProviderTimeout false
                    }

                    val crossMatchedEpisode = if (crossMatchedMedia is Show && episode != null) {
                        val provider = providersMap[providerMeta.id] ?: return@withProviderTimeout false
                        val plugin = provider.plugin ?: return@withProviderTimeout false
                        val metadataApi = safeCall { plugin.getMetadataApi(context) }
                            ?: return@withProviderTimeout false

                        getCrossMatchedEpisode(
                            crossMatchedShow = crossMatchedMedia,
                            referenceEpisode = episode,
                            metadataApi = metadataApi
                        )
                    } else {
                        null
                    }

                    try {
                        processProvider(
                            ownerId = userId,
                            mediaId = media.id,
                            providerId = media.providerId,
                            media = crossMatchedMedia,
                            episode = crossMatchedEpisode,
                            mediaLinksApi = mediaLinkApi,
                        )
                    } catch (e: Throwable) {
                        errorLog(e)
                        false
                    }
                }

                if (!success) {
                    warnLog(
                        "Failed to fetch subtitles from provider ${providerMeta.name} for media ${media.title} (${media.id})"
                    )
                }
            }
        }

        val streamsFetchJob = async {
            streamProviders.forEach { (providerMeta, crossMatcherApi, mediaLinkApi) ->
                sendCrossMatchingMessage(providerMeta)

                val success = withProviderTimeout(timeout, onTimeout = hasValidLinks) {
                    val crossMatchedMedia = getCrossMatchedMedia(media, crossMatcherApi)
                    if (crossMatchedMedia == null) {
                        warnLog(
                            "Cross-matching failed for stream links provider ${providerMeta.name} with media ${media.title} (${media.id})"
                        )
                        return@withProviderTimeout false
                    }

                    var crossMatchedEpisode: Episode? = null
                    if (crossMatchedMedia is Show && episode != null) {
                        val provider = providersMap[providerMeta.id] ?: return@withProviderTimeout false
                        val plugin = provider.plugin ?: return@withProviderTimeout false
                        val metadataApi = safeCall { plugin.getMetadataApi(context) }
                            ?: return@withProviderTimeout false

                        crossMatchedEpisode = getCrossMatchedEpisode(
                            crossMatchedShow = crossMatchedMedia,
                            referenceEpisode = episode,
                            metadataApi = metadataApi
                        )
                    }

                    if (crossMatchedMedia is Show && crossMatchedEpisode == null) {
                        send(LoadLinksState.Unavailable())
                        return@withProviderTimeout false
                    }

                    try {
                        processProvider(
                            ownerId = userId,
                            mediaId = media.id,
                            providerId = media.providerId,
                            media = crossMatchedMedia,
                            episode = crossMatchedEpisode,
                            mediaLinksApi = mediaLinkApi,
                        )
                    } catch (e: Throwable) {
                        errorLog(e)
                        false
                    }
                }

                if (success) {
                    return@async
                }
            }
        }

        awaitAll(subtitlesFetchJob, streamsFetchJob)

        val finalCache = mediaLinksRepository.getLinksByProvider(
            ownerId = userId,
            providerId = media.providerId,
            mediaId = media.id,
            episodeNumber = episode?.number,
            seasonNumber = episode?.season
        )
        if (finalCache != null && finalCache.hasValidLinks) {
            send(LoadLinksState.Success)
        } else {
            send(LoadLinksState.Unavailable())
        }
    }.flowOn(appDispatchers.io)

    private suspend fun processProvider(
        ownerId: String,
        providerId: String,
        mediaId: String,
        media: MediaMetadata,
        episode: Episode?,
        mediaLinksApi: MediaLinkProviderApi,
    ): Boolean {
        coroutineScope {
            mediaLinksApi.getLinks(
                media = media,
                episode = episode,
                onLinkFound = { link ->
                    launch {
                        mediaLinksRepository.upsertLink(
                            link.toCachedLink(
                                ownerId = ownerId,
                                mediaId = mediaId,
                                providerId = providerId,
                                episodeNumber = episode?.number,
                                seasonNumber = episode?.season
                            )
                        )
                    }
                },
            )
        }

        return hasValidLinks(
            ownerId = ownerId,
            providerId = providerId,
            mediaId = mediaId,
            episode = episode,
        )
    }

    private suspend fun hasValidLinks(
        ownerId: String,
        providerId: String,
        mediaId: String,
        episode: Episode?,
    ): Boolean {
        val links = mediaLinksRepository.getLinksByProvider(
            ownerId = ownerId,
            providerId = providerId,
            mediaId = mediaId,
            episodeNumber = episode?.number,
            seasonNumber = episode?.season
        )
        return links != null && links.hasValidLinks
    }

    private suspend fun withProviderTimeout(
        timeout: Duration,
        onTimeout: suspend () -> Boolean,
        block: suspend () -> Boolean,
    ): Boolean {
        if (!timeout.isPositive()) return block()

        val attempt = appDispatchers.ioScope.async { block() }
        return try {
            withTimeoutOrNull(timeout) { attempt.await() } ?: onTimeout()
        } finally {
            attempt.cancel()
        }
    }

    private suspend fun getCrossMatchedMedia(
        media: MediaMetadata,
        crossMatcherApi: CrossMatchProviderApi,
    ): MediaMetadata? {
        try {
            var crossMatchedMedia = crossMatcherApi.getById(
                mediaType = media.type,
                sourceIds = media.externalIds
            )

            if (crossMatchedMedia == null) {
                crossMatchedMedia = crossMatcherApi.getByFuzzy(media)
            }

            return crossMatchedMedia
        } catch (e: Throwable) {
            errorLog("Cross-matching failed for media ${media.title} (${media.id})}")
            errorLog(e)
            return null
        }
    }

    private suspend fun getCrossMatchedEpisode(
        crossMatchedShow: Show,
        referenceEpisode: Episode,
        metadataApi: MediaMetadataProviderApi
    ): Episode? {
        try {
            val season = crossMatchedShow.getSeason(referenceEpisode.season)
            if (season == null) {
                warnLog(
                    "Cross-matching failed to find season ${referenceEpisode.season} for show ${crossMatchedShow.title} (${crossMatchedShow.id})"
                )
                return null
            }

            if (season is Season.Full) {
                return season.getEpisode(referenceEpisode.number)
            }

            val fullSeasonData = metadataApi.getSeason(
                show = crossMatchedShow,
                season = season as Season.Partial,
            ) ?: return null

            return fullSeasonData.getEpisode(referenceEpisode.number)
        } catch (e: Throwable) {
            errorLog(
                "Cross-matching failed for episode S${referenceEpisode.season}E${referenceEpisode.number} of media ${referenceEpisode.title} (${referenceEpisode.id})}"
            )
            errorLog(e)
            return null
        }
    }
}
