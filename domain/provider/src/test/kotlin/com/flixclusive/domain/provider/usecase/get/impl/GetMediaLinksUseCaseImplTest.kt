package com.flixclusive.domain.provider.usecase.get.impl

import com.flixclusive.core.common.provider.LoadLinksState
import com.flixclusive.core.database.entity.media.DBMedia
import com.flixclusive.core.database.entity.provider.CachedStream
import com.flixclusive.core.database.entity.provider.MediaLinksWithData
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.data.provider.repository.MediaLinksRepository
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.common.MediaType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isA
import strikt.assertions.last

class GetMediaLinksUseCaseImplTest {
    private val testDispatcher = StandardTestDispatcher()
    private val mediaLinksRepository = mockk<MediaLinksRepository>(relaxed = true)
    private val providerRepository = mockk<ProviderRepository> {
        coEvery { getProviders(OWNER_ID) } returns emptyList()
    }
    private val userSessionDataStore = mockk<UserSessionDataStore> {
        every { currentUserId } returns flowOf(OWNER_ID)
    }
    private val useCase = GetMediaLinksUseCaseImpl(
        context = mockk(),
        mediaLinksRepository = mediaLinksRepository,
        userSessionDataStore = userSessionDataStore,
        providerRepository = providerRepository,
        appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(testDispatcher),
    )

    private val movie = Movie(id = "movie-1", title = "Test Movie", providerId = "test-provider", posterImage = null)

    @Test
    fun `invoke should delete expired links before loading new ones`() =
        runTest(testDispatcher) {
            cache(stream("expired", expiresOn = 1))

            val states = useCase(movie, null).toList()

            expectThat(states).last().isA<LoadLinksState.Unavailable>()
            coVerify(exactly = 1) { mediaLinksRepository.deleteLinks(listOf("expired"), OWNER_ID) }
        }

    @Test
    fun `invoke should delete only the expired links when others are still valid`() =
        runTest(testDispatcher) {
            cache(
                stream("expired", expiresOn = 1),
                stream("valid", expiresOn = Long.MAX_VALUE),
                stream("dead", expiresOn = null).copy(isDead = true),
            )

            val states = useCase(movie, null).toList()

            expectThat(states).last().isA<LoadLinksState.Success>()
            coVerify(exactly = 1) { mediaLinksRepository.deleteLinks(listOf("expired"), OWNER_ID) }
        }

    private fun cache(vararg streams: CachedStream) {
        coEvery {
            mediaLinksRepository.getLinksByProvider(OWNER_ID, movie.providerId, movie.id, null, null)
        } returns MediaLinksWithData(
            media = DBMedia(
                id = movie.id,
                title = movie.title,
                providerId = movie.providerId,
                adult = false,
                type = MediaType.MOVIE,
                overview = null,
                posterImage = null,
                language = null,
                rating = null,
                backdropImage = null,
                releaseDate = null,
            ),
            streams = streams.toList(),
        )
    }

    private fun stream(url: String, expiresOn: Long?) = CachedStream(
        url = url,
        label = "480p",
        providerId = movie.providerId,
        ownerId = OWNER_ID,
        mediaId = movie.id,
        expiresOn = expiresOn,
    )

    private companion object {
        const val OWNER_ID = "owner-1"
    }
}
