package com.flixclusive.domain.provider.usecase.get.impl

import com.flixclusive.core.common.domain.Async
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.testing.database.DatabaseTestDefaults
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.provider.MediaMetadataHolder
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.data.provider.repository.ProviderResponseWrapper
import com.flixclusive.domain.provider.usecase.get.GetCrossMatchedMediaMetadataUseCase
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.capability.MediaMetadataProviderApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isA
import strikt.assertions.isSameInstanceAs

class GetMediaMetadataUseCaseImplTest {
    @get:Rule
    val logRule = LogRule()

    private val testDispatcher = StandardTestDispatcher()
    private val metadataApi = mockk<MediaMetadataProviderApi>()
    private val plugin = mockk<ProviderPlugin> {
        coEvery { getMetadataApi(any()) } returns metadataApi
    }
    private val providerRepository = mockk<ProviderRepository> {
        coEvery { getProvider("a", OWNER_ID) } returns wrapper("a", plugin)
        coEvery { getProviders(OWNER_ID) } returns listOf(wrapper("a", null), wrapper("b", null))
    }
    private val getCrossMatchedMediaMetadata = mockk<GetCrossMatchedMediaMetadataUseCase>()
    private val getMediaMetadata = GetMediaMetadataUseCaseImpl(
        context = mockk(relaxed = true),
        userSessionDataStore = mockk<UserSessionDataStore> {
            every { currentUserId } returns flowOf(OWNER_ID)
        },
        providerRepository = providerRepository,
        getCrossMatchedMediaMetadata = getCrossMatchedMediaMetadata,
        mediaMetadataHolder = MediaMetadataHolder(),
        appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(testDispatcher),
    )

    @Test
    fun `loaded metadata should be reused without another request`() = runTest(testDispatcher) {
        val show = show("a", "1")
        coEvery { metadataApi.getShow(any()) } returns show

        repeat(2) {
            expectThat(getMediaMetadata(partial("a", "1")).last())
                .isA<Async.Success<*>>()
                .get { data }
                .isSameInstanceAs(show)
        }

        coVerify(exactly = 1) { metadataApi.getShow(any()) }
    }

    @Test
    fun `a failure should not be reused`() = runTest(testDispatcher) {
        val show = show("a", "1")
        coEvery { metadataApi.getShow(any()) } throws IllegalStateException() andThen show

        expectThat(getMediaMetadata(partial("a", "1")).last()).isA<Async.Failure>()
        expectThat(getMediaMetadata(partial("a", "1")).last())
            .isA<Async.Success<*>>()
            .get { data }
            .isSameInstanceAs(show)
    }

    @Test
    fun `a cross-matched show should be reused under its own identity`() = runTest(testDispatcher) {
        val matched = show("b", "2")
        coEvery { providerRepository.getProvider("a", OWNER_ID) } returns wrapper("a", null)
        coEvery { getCrossMatchedMediaMetadata(media = any(), providerId = "b") } returns matched

        getMediaMetadata(partial("a", "1")).last()

        expectThat(getMediaMetadata(partial("b", "2")).last())
            .isA<Async.Success<*>>()
            .get { data }
            .isSameInstanceAs(matched)
        coVerify(exactly = 1) { getCrossMatchedMediaMetadata(media = any(), providerId = any()) }
    }

    private fun wrapper(id: String, plugin: ProviderPlugin?) = ProviderResponseWrapper(
        provider = DatabaseTestDefaults.getInstalledProvider(id = id, ownerId = OWNER_ID),
        plugin = plugin,
        metadata = null,
    )

    private fun partial(providerId: String, id: String) = PartialMedia(
        type = MediaType.SHOW,
        id = id,
        title = "Show",
        providerId = providerId,
        posterImage = null,
    )

    private fun show(providerId: String, id: String) = Show(
        id = id,
        title = "Show",
        providerId = providerId,
        posterImage = null,
        seasons = emptyList(),
        totalEpisodes = 0,
        totalSeasons = 0,
    )

    private companion object {
        const val OWNER_ID = "owner-1"
    }
}
