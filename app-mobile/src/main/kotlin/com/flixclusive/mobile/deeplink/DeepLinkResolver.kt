package com.flixclusive.mobile.deeplink

import com.flixclusive.R
import com.flixclusive.core.common.domain.Async
import com.flixclusive.core.common.exception.ExceptionWithUiText
import com.flixclusive.core.common.locale.UiText
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.navigation.deeplink.DeepLink
import com.flixclusive.core.util.log.errorLog
import com.flixclusive.data.provider.repository.InstalledRepoRepository
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.domain.provider.usecase.get.GetMediaMetadataUseCase
import com.flixclusive.domain.provider.usecase.get.GetProviderFromRemoteUseCase
import com.flixclusive.domain.provider.usecase.get.GetRepositoryUseCase
import com.flixclusive.domain.provider.usecase.get.GetSeasonWithWatchProgressUseCase
import com.flixclusive.domain.provider.util.extensions.toInstalledRepository
import com.flixclusive.domain.provider.util.toGithubUrl
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.provider.Repository
import com.flixclusive.model.provider.Repository.Companion.toValidRepositoryLink
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import com.flixclusive.core.strings.R as LocaleR
import com.flixclusive.domain.provider.R as ProviderR

private val REPOSITORY_NAME_PATTERN = Regex("[A-Za-z0-9._-]+")

internal class DeepLinkResolver @Inject constructor(
    private val userSessionDataStore: UserSessionDataStore,
    private val providerRepository: ProviderRepository,
    private val installedRepoRepository: InstalledRepoRepository,
    private val getMediaMetadata: GetMediaMetadataUseCase,
    private val getSeasonWithWatchProgress: GetSeasonWithWatchProgressUseCase,
    private val getRepository: GetRepositoryUseCase,
    private val getProviderFromRemote: GetProviderFromRemoteUseCase,
) {
    suspend fun resolve(link: DeepLink): DeepLinkAction =
        failOnError {
            when (link) {
                is DeepLink.Media -> resolveMedia(link)
                is DeepLink.Play -> resolvePlay(link)
                is DeepLink.ProviderSettings -> resolveProviderSettings(link.providerId)
                is DeepLink.AddProvider -> resolveRepository(link.repositoryUrl, link.providerId)
                is DeepLink.AddRepository -> resolveRepository(link.repositoryUrl, providerId = null)
                is DeepLink.Search -> DeepLinkAction.OpenSearch(link.query)
                is DeepLink.Section -> DeepLinkAction.OpenSection(link.target)
            }
        }

    suspend fun addRepository(confirmed: DeepLinkAction.ConfirmRepository): DeepLinkAction =
        failOnError {
            val userId = getUserId()

            if (installedRepoRepository.isInstalled(confirmed.repository.url, userId)) {
                return@failOnError openAddProvider(confirmed.repository, confirmed.providerId)
            }

            val repository = getRepository(confirmed.repository.url)
            val action = openAddProvider(repository, confirmed.providerId)
            installedRepoRepository.insert(repository.toInstalledRepository(userId))

            action
        }

    private suspend fun resolveMedia(link: DeepLink.Media): DeepLinkAction =
        withMedia(link) { DeepLinkAction.OpenMedia(it, link.season) }

    private suspend fun resolvePlay(link: DeepLink.Play): DeepLinkAction =
        withMedia(link.media) { media ->
            val season = link.season
            val episode = link.episode

            if (media.type == MediaType.MOVIE || season == null || episode == null) {
                DeepLinkAction.OpenLinksSheet(media, episode = null)
            } else {
                resolveEpisode(media, season, episode)
            }
        }

    private suspend fun resolveEpisode(media: PartialMedia, season: Int, number: Int): DeepLinkAction {
        val metadata = getMediaMetadata(media).last()
        if (metadata is Async.Failure) return DeepLinkAction.Fail(metadata.message)

        val show = (metadata as? Async.Success)?.data as? Show
            ?: return fail(LocaleR.string.media_data_fetch_failed)

        return when (val result = getSeasonWithWatchProgress(show, season).first { !it.isLoading }) {
            is Async.Success ->
                result.data.season
                    .getEpisode(number)
                    ?.let { DeepLinkAction.OpenLinksSheet(media, it) }
                    ?: fail(LocaleR.string.failed_to_load_episode)

            is Async.Failure -> DeepLinkAction.Fail(result.message)

            Async.Loading -> fail(LocaleR.string.failed_to_load_episode)
        }
    }

    private suspend fun withMedia(
        link: DeepLink.Media,
        action: suspend (PartialMedia) -> DeepLinkAction,
    ): DeepLinkAction {
        val provider = providerRepository.getProvider(link.providerId, getUserId())
            ?: return fail(R.string.deep_link_provider_not_installed)

        if (link.title.isNullOrBlank() && !provider.isMetadataEnabled) {
            return fail(R.string.deep_link_missing_title)
        }

        return action(
            PartialMedia(
                type = link.type,
                id = link.mediaId,
                title = link.title.orEmpty(),
                providerId = link.providerId,
                posterImage = null,
            ),
        )
    }

    private suspend fun resolveProviderSettings(providerId: String): DeepLinkAction {
        providerRepository.getProvider(providerId, getUserId())
            ?: return fail(R.string.deep_link_provider_not_installed)

        return DeepLinkAction.OpenProviderSettings(providerId)
    }

    private suspend fun resolveRepository(url: String, providerId: String?): DeepLinkAction {
        val repository = url.toTrustedRepository()
            ?: return fail(ProviderR.string.invalid_repository_url)

        return if (installedRepoRepository.isInstalled(repository.url, getUserId())) {
            openAddProvider(repository, providerId)
        } else {
            DeepLinkAction.ConfirmRepository(repository, providerId)
        }
    }

    private fun String.toTrustedRepository(): Repository? =
        toGithubUrl()
            ?.toValidRepositoryLink()
            ?.takeIf { it.owner.isTrustedName() && it.name.isTrustedName() }

    private fun String.isTrustedName(): Boolean = matches(REPOSITORY_NAME_PATTERN) && this != "." && this != ".."

    private suspend fun openAddProvider(repository: Repository, providerId: String?) =
        DeepLinkAction.OpenAddProvider(
            repository = repository,
            provider = providerId?.let { getProviderFromRemote(repository, it) },
        )

    private suspend fun getUserId(): String = userSessionDataStore.currentUserId.filterNotNull().first()

    private fun fail(messageId: Int) = DeepLinkAction.Fail(UiText.from(messageId))

    private suspend fun failOnError(block: suspend () -> DeepLinkAction): DeepLinkAction =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ExceptionWithUiText) {
            e.uiText?.let(DeepLinkAction::Fail) ?: fail(LocaleR.string.something_went_wrong)
        } catch (e: Throwable) {
            errorLog(e)
            fail(LocaleR.string.something_went_wrong)
        }
}
