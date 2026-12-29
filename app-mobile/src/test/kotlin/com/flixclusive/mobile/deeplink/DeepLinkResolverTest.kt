package com.flixclusive.mobile.deeplink

import com.flixclusive.R
import com.flixclusive.core.common.domain.Async
import com.flixclusive.core.common.exception.ExceptionWithUiText
import com.flixclusive.core.common.locale.UiText
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.navigation.deeplink.DeepLink
import com.flixclusive.core.navigation.deeplink.SectionTarget
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.provider.repository.InstalledRepoRepository
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.data.provider.repository.ProviderResponseWrapper
import com.flixclusive.domain.provider.model.EpisodeWithProgress
import com.flixclusive.domain.provider.model.SeasonWithProgress
import com.flixclusive.domain.provider.usecase.get.GetMediaMetadataUseCase
import com.flixclusive.domain.provider.usecase.get.GetProviderFromRemoteUseCase
import com.flixclusive.domain.provider.usecase.get.GetRepositoryUseCase
import com.flixclusive.domain.provider.usecase.get.GetSeasonWithWatchProgressUseCase
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.model.provider.ProviderMetadata
import com.flixclusive.model.provider.Repository.Companion.toValidRepositoryLink
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isA
import strikt.assertions.isEqualTo
import strikt.assertions.isNull
import java.io.IOException
import com.flixclusive.core.strings.R as LocaleR
import com.flixclusive.domain.provider.R as ProviderR

class DeepLinkResolverTest {
    @get:Rule
    val logRule = LogRule()

    private val userSessionDataStore = mockk<UserSessionDataStore> {
        every { currentUserId } returns flowOf(USER_ID)
    }
    private val providerRepository = mockk<ProviderRepository> {
        coEvery { getProvider(any(), USER_ID) } returns null
        coEvery { getProvider(PROVIDER_ID, USER_ID) } returns provider()
    }
    private val installedRepoRepository = mockk<InstalledRepoRepository>(relaxUnitFun = true) {
        coEvery { isInstalled(any(), USER_ID) } returns false
    }
    private val getMediaMetadata = mockk<GetMediaMetadataUseCase>()
    private val getSeasonWithWatchProgress = mockk<GetSeasonWithWatchProgressUseCase>()
    private val getRepository = mockk<GetRepositoryUseCase>()
    private val getProviderFromRemote = mockk<GetProviderFromRemoteUseCase>()

    private val resolver = DeepLinkResolver(
        userSessionDataStore = userSessionDataStore,
        providerRepository = providerRepository,
        installedRepoRepository = installedRepoRepository,
        getMediaMetadata = getMediaMetadata,
        getSeasonWithWatchProgress = getSeasonWithWatchProgress,
        getRepository = getRepository,
        getProviderFromRemote = getProviderFromRemote,
    )

    private val repository = REPOSITORY_URL.toValidRepositoryLink()
    private val providerMetadata = mockk<ProviderMetadata>()

    @Test
    fun `links to a provider that is not installed should fail`() =
        runTest {
            val media = media(providerId = "missing")

            listOf(
                media,
                DeepLink.Play(media, season = null, episode = null),
                DeepLink.ProviderSettings("missing"),
            ).forEach {
                expectFailure(resolver.resolve(it), R.string.deep_link_provider_not_installed)
            }
        }

    @Test
    fun `media links should open the media built from the link`() =
        runTest {
            val action = resolver.resolve(media(type = MediaType.SHOW, season = 2))

            expectThat(action).isA<DeepLinkAction.OpenMedia>().and {
                get { season }.isEqualTo(2)
                get { media.type }.isEqualTo(MediaType.SHOW)
                get { media.id }.isEqualTo(MEDIA_ID)
                get { media.providerId }.isEqualTo(PROVIDER_ID)
                get { media.title }.isEqualTo("Title")
                get { media.posterImage }.isNull()
            }
        }

    @Test
    fun `media links should keep season zero`() =
        runTest {
            val action = resolver.resolve(media(type = MediaType.SHOW, season = 0))

            expectThat(action).isA<DeepLinkAction.OpenMedia>().get { season }.isEqualTo(0)
        }

    @Test
    fun `media links without a title should have a blank one`() =
        runTest {
            val action = resolver.resolve(media(title = null))

            expectThat(action).isA<DeepLinkAction.OpenMedia>().get { media.title }.isEqualTo("")
        }

    @Test
    fun `links without a title to a provider with disabled metadata should fail`() =
        runTest {
            coEvery { providerRepository.getProvider(PROVIDER_ID, USER_ID) } returns
                provider(isMetadataEnabled = false)

            val media = media(title = null)

            listOf(media, DeepLink.Play(media, season = null, episode = null)).forEach {
                expectFailure(resolver.resolve(it), R.string.deep_link_missing_title)
            }
        }

    @Test
    fun `links with a title to a provider with disabled metadata should be accepted`() =
        runTest {
            coEvery { providerRepository.getProvider(PROVIDER_ID, USER_ID) } returns
                provider(isMetadataEnabled = false)

            expectThat(resolver.resolve(media())).isA<DeepLinkAction.OpenMedia>()
        }

    @Test
    fun `play links without an episode should open the links sheet without fetching metadata`() =
        runTest {
            listOf(MediaType.MOVIE, MediaType.SHOW).forEach { type ->
                val action = resolver.resolve(DeepLink.Play(media(type = type), season = null, episode = null))

                expectThat(action).isA<DeepLinkAction.OpenLinksSheet>().and {
                    get { media }.isA<PartialMedia>().get { this.type }.isEqualTo(type)
                    get { episode }.isNull()
                }
            }

            verify(exactly = 0) { getMediaMetadata.invoke(any()) }
        }

    @Test
    fun `play links with an episode should open the links sheet with that episode`() =
        runTest {
            val episode = episode(season = 2, number = 3)
            givenSeason(2, listOf(episode(season = 2, number = 2), episode))

            val action = resolver.resolve(playEpisode(season = 2, episode = 3))

            expectThat(action).isA<DeepLinkAction.OpenLinksSheet>().and {
                get { this.episode }.isEqualTo(episode)
                get { media }.isA<PartialMedia>().get { id }.isEqualTo(MEDIA_ID)
            }
        }

    @Test
    fun `play links should keep season and episode zero`() =
        runTest {
            val episode = episode(season = 0, number = 0)
            givenSeason(0, listOf(episode))

            val action = resolver.resolve(playEpisode(season = 0, episode = 0))

            expectThat(action).isA<DeepLinkAction.OpenLinksSheet>().get { this.episode }.isEqualTo(episode)
            verify(exactly = 1) { getSeasonWithWatchProgress.invoke(any(), 0) }
        }

    @Test
    fun `play links to a missing episode should fail`() =
        runTest {
            givenSeason(1, listOf(episode(season = 1, number = 1)))

            expectFailure(
                resolver.resolve(playEpisode(season = 1, episode = 9)),
                LocaleR.string.failed_to_load_episode,
            )
        }

    @Test
    fun `play links to a missing season should fail with the season error`() =
        runTest {
            givenMetadata()
            every { getSeasonWithWatchProgress.invoke(any(), 9) } returns flow {
                emit(Async.Loading)
                emit(Async.Failure(UiText.from(ProviderR.string.failed_to_fetch_season_message, 9)))
            }

            expectFailure(
                resolver.resolve(playEpisode(season = 9, episode = 1)),
                ProviderR.string.failed_to_fetch_season_message,
            )
        }

    @Test
    fun `play links should fail with the metadata error when the show cannot be fetched`() =
        runTest {
            every { getMediaMetadata.invoke(any()) } returns flowOf(
                Async.Failure(UiText.from(ProviderR.string.get_media_metadata_error_no_provider_api, PROVIDER_ID)),
            )

            expectFailure(
                resolver.resolve(playEpisode(season = 1, episode = 1)),
                ProviderR.string.get_media_metadata_error_no_provider_api,
            )
        }

    @Test
    fun `repository links that are not from GitHub should fail`() =
        runTest {
            listOf(
                DeepLink.AddRepository("https://gitlab.com/owner/repo"),
                DeepLink.AddProvider("https://example.com/owner/repo", PROVIDER_ID),
            ).forEach {
                expectFailure(resolver.resolve(it), ProviderR.string.invalid_repository_url)
            }
        }

    @Test
    fun `repository links with misleading names should fail`() =
        runTest {
            listOf(
                "https://github.com/own er/repo",
                "https://github.com/owner/repo?tab=1",
                "https://github.com/owner/repo#readme",
                "https://github.com/owner/re\u202Epo",
                "https://github.com/\u043Ewner/repo",
                "https://github.com/owner/repo\n",
                "https://github.com/./repo",
                "https://github.com/owner/..",
                "https://github.com/owner@evil.com/repo",
            ).forEach {
                expectFailure(resolver.resolve(DeepLink.AddRepository(it)), ProviderR.string.invalid_repository_url)
            }

            coVerify(exactly = 0) { installedRepoRepository.isInstalled(any(), any()) }
        }

    @Test
    fun `unknown repositories should need confirmation without any request`() =
        runTest {
            val action = resolver.resolve(DeepLink.AddProvider("$REPOSITORY_URL/tree/main", PROVIDER_ID))

            expectThat(action).isEqualTo(DeepLinkAction.ConfirmRepository(repository, PROVIDER_ID))
            coVerify(exactly = 0) { getRepository.invoke(any()) }
            coVerify(exactly = 0) { getProviderFromRemote.invoke(any()) }
            coVerify(exactly = 0) { getProviderFromRemote.invoke(any(), any()) }
            coVerify(exactly = 0) { installedRepoRepository.insert(any()) }
        }

    @Test
    fun `installed repositories should be opened without confirmation`() =
        runTest {
            coEvery { installedRepoRepository.isInstalled(repository.url, USER_ID) } returns true
            coEvery { getProviderFromRemote.invoke(repository, PROVIDER_ID) } returns providerMetadata

            expectThat(resolver.resolve(DeepLink.AddRepository(REPOSITORY_URL)))
                .isEqualTo(DeepLinkAction.OpenAddProvider(repository, null))
            expectThat(resolver.resolve(DeepLink.AddProvider(REPOSITORY_URL, PROVIDER_ID)))
                .isEqualTo(DeepLinkAction.OpenAddProvider(repository, providerMetadata))
            coVerify(exactly = 0) { installedRepoRepository.insert(any()) }
        }

    @Test
    fun `a provider missing from the repository should fail`() =
        runTest {
            coEvery { installedRepoRepository.isInstalled(repository.url, USER_ID) } returns true
            givenMissingRemoteProvider()

            expectFailure(
                resolver.resolve(DeepLink.AddProvider(REPOSITORY_URL, PROVIDER_ID)),
                ProviderR.string.provider_not_found_message,
            )
        }

    @Test
    fun `adding a confirmed repository should insert it once`() =
        runTest {
            coEvery { getRepository.invoke(repository.url) } returns repository
            coEvery { getProviderFromRemote.invoke(repository, PROVIDER_ID) } returns providerMetadata

            val action = resolver.addRepository(DeepLinkAction.ConfirmRepository(repository, PROVIDER_ID))

            expectThat(action).isEqualTo(DeepLinkAction.OpenAddProvider(repository, providerMetadata))
            coVerify(exactly = 1) {
                installedRepoRepository.insert(
                    match {
                        it.url == repository.url &&
                            it.userId == USER_ID &&
                            it.owner == repository.owner &&
                            it.name == repository.name &&
                            it.rawLinkFormat == repository.rawLinkFormat
                    },
                )
            }
        }

    @Test
    fun `adding an installed repository should not validate or insert it`() =
        runTest {
            coEvery { installedRepoRepository.isInstalled(repository.url, USER_ID) } returns true

            val action = resolver.addRepository(DeepLinkAction.ConfirmRepository(repository, null))

            expectThat(action).isEqualTo(DeepLinkAction.OpenAddProvider(repository, null))
            coVerify(exactly = 0) { getRepository.invoke(any()) }
            coVerify(exactly = 0) { installedRepoRepository.insert(any()) }
        }

    @Test
    fun `an invalid repository should not be inserted`() =
        runTest {
            coEvery { getRepository.invoke(repository.url) } throws
                ExceptionWithUiText(UiText.from(ProviderR.string.invalid_repository))

            expectFailure(
                resolver.addRepository(DeepLinkAction.ConfirmRepository(repository, null)),
                ProviderR.string.invalid_repository,
            )
            coVerify(exactly = 0) { installedRepoRepository.insert(any()) }
        }

    @Test
    fun `a repository without the linked provider should not be inserted`() =
        runTest {
            coEvery { getRepository.invoke(repository.url) } returns repository
            givenMissingRemoteProvider()

            expectFailure(
                resolver.addRepository(DeepLinkAction.ConfirmRepository(repository, PROVIDER_ID)),
                ProviderR.string.provider_not_found_message,
            )
            coVerify(exactly = 0) { installedRepoRepository.insert(any()) }
        }

    @Test
    fun `unexpected errors should fail with a generic message`() =
        runTest {
            coEvery { getRepository.invoke(repository.url) } throws IOException("offline")

            expectFailure(
                resolver.addRepository(DeepLinkAction.ConfirmRepository(repository, null)),
                LocaleR.string.something_went_wrong,
            )

            coEvery { providerRepository.getProvider(PROVIDER_ID, USER_ID) } throws IllegalStateException()

            expectFailure(resolver.resolve(media()), LocaleR.string.something_went_wrong)
            coVerify(exactly = 0) { installedRepoRepository.insert(any()) }
        }

    @Test
    fun `cancellation should be rethrown`() =
        runTest {
            coEvery { providerRepository.getProvider(PROVIDER_ID, USER_ID) } throws CancellationException()
            coEvery { getRepository.invoke(repository.url) } throws CancellationException()

            val resolved = runCatching { resolver.resolve(media()) }
            val added = runCatching {
                resolver.addRepository(DeepLinkAction.ConfirmRepository(repository, null))
            }

            expectThat(resolved.exceptionOrNull()).isA<CancellationException>()
            expectThat(added.exceptionOrNull()).isA<CancellationException>()
        }

    @Test
    fun `search and section links should need no lookup`() =
        runTest {
            expectThat(resolver.resolve(DeepLink.Search("query")))
                .isEqualTo(DeepLinkAction.OpenSearch("query"))
            expectThat(resolver.resolve(DeepLink.Section(SectionTarget.LIBRARY)))
                .isEqualTo(DeepLinkAction.OpenSection(SectionTarget.LIBRARY))
        }

    @Test
    fun `settings links should open the settings of an installed provider`() =
        runTest {
            expectThat(resolver.resolve(DeepLink.ProviderSettings(PROVIDER_ID)))
                .isEqualTo(DeepLinkAction.OpenProviderSettings(PROVIDER_ID))
        }

    private fun provider(isMetadataEnabled: Boolean = true) =
        mockk<ProviderResponseWrapper> {
            every { this@mockk.isMetadataEnabled } returns isMetadataEnabled
        }

    private fun media(
        type: MediaType = MediaType.MOVIE,
        providerId: String = PROVIDER_ID,
        title: String? = "Title",
        season: Int? = null,
    ) = DeepLink.Media(type, providerId, MEDIA_ID, title, season)

    private fun playEpisode(season: Int, episode: Int) =
        DeepLink.Play(media(type = MediaType.SHOW), season, episode)

    private fun episode(season: Int, number: Int) =
        Episode(id = "$season-$number", number = number, season = season, isReleased = true)

    private fun givenMetadata() {
        val show = Show(
            id = MEDIA_ID,
            title = "Title",
            providerId = PROVIDER_ID,
            posterImage = null,
            seasons = emptyList(),
            totalEpisodes = 0,
            totalSeasons = 0,
        )

        every { getMediaMetadata.invoke(any()) } returns flow {
            emit(Async.Failure(UiText.from(LocaleR.string.something_went_wrong)))
            emit(Async.Success(show))
        }
    }

    private fun givenSeason(number: Int, episodes: List<Episode>) {
        givenMetadata()

        val season = Season.Full(id = "s", number = number, isReleased = true, episodes = episodes)

        every { getSeasonWithWatchProgress.invoke(any(), number) } returns flow {
            emit(Async.Loading)
            emit(Async.Success(SeasonWithProgress(season, episodes.map { EpisodeWithProgress(it, null) })))
            awaitCancellation()
        }
    }

    private fun givenMissingRemoteProvider() {
        coEvery { getProviderFromRemote.invoke(repository, PROVIDER_ID) } throws
            ExceptionWithUiText(UiText.from(ProviderR.string.provider_not_found_message))
    }

    private fun expectFailure(action: DeepLinkAction, stringId: Int) {
        expectThat(action)
            .isA<DeepLinkAction.Fail>()
            .get { (message as UiText.StringResource).stringId }
            .isEqualTo(stringId)
    }

    private companion object {
        const val USER_ID = "user-id"
        const val PROVIDER_ID = "provider-id"
        const val MEDIA_ID = "media-id"
        const val REPOSITORY_URL = "https://github.com/owner/repo"
    }
}
