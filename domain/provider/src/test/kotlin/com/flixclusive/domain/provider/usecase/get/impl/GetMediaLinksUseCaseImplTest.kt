package com.flixclusive.domain.provider.usecase.get.impl

import com.flixclusive.core.common.provider.LoadLinksState
import com.flixclusive.core.database.entity.media.DBMedia
import com.flixclusive.core.database.entity.provider.CachedStream
import com.flixclusive.core.database.entity.provider.MediaLinksWithData
import com.flixclusive.core.datastore.DataStoreManager
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.datastore.model.user.ProviderPreferences
import com.flixclusive.core.datastore.model.user.UserPreferences
import com.flixclusive.core.testing.database.DatabaseTestDefaults
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.provider.repository.MediaLinksRepository
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.data.provider.repository.ProviderResponseWrapper
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.provider.Language
import com.flixclusive.model.provider.ProviderMetadata
import com.flixclusive.model.provider.ProviderStatus
import com.flixclusive.model.provider.ProviderType
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.capability.CrossMatchProviderApi
import com.flixclusive.provider.capability.MediaLinkProviderApi
import com.flixclusive.provider.capability.MediaLinkType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isA
import strikt.assertions.isEqualTo
import strikt.assertions.last
import strikt.assertions.none
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class GetMediaLinksUseCaseImplTest {
    @get:Rule
    val logRule = LogRule()

    private val testDispatcher = StandardTestDispatcher()
    private val mediaLinksRepository = mockk<MediaLinksRepository>(relaxed = true)
    private val providerRepository = mockk<ProviderRepository> {
        coEvery { getProviders(OWNER_ID) } returns emptyList()
    }
    private val userSessionDataStore = mockk<UserSessionDataStore> {
        every { currentUserId } returns flowOf(OWNER_ID)
    }
    private var crossMatchOrder = emptyList<String>()
    private var linksTimeoutSeconds = 0
    private val dataStoreManager = mockk<DataStoreManager> {
        every {
            getUserPrefsAsFlow(UserPreferences.PROVIDER_PREFS_KEY, ProviderPreferences::class)
        } answers {
            flowOf(
                ProviderPreferences(
                    crossMatchOrder = crossMatchOrder,
                    linksTimeoutSeconds = linksTimeoutSeconds,
                )
            )
        }
    }
    private val useCase = GetMediaLinksUseCaseImpl(
        context = mockk(),
        mediaLinksRepository = mediaLinksRepository,
        userSessionDataStore = userSessionDataStore,
        dataStoreManager = dataStoreManager,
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

    @Test
    fun `fallback should try providers in the saved order`() =
        runTest(testDispatcher) {
            val a = FakeProvider("a")
            val b = FakeProvider("b")
            install(FakeProvider(movie.providerId, links = null), a, b)
            crossMatchOrder = listOf("b", "a")

            useCase(fallbackMovie, null).toList()

            coVerifyOrder {
                b.crossMatch.getByFuzzy(any())
                a.crossMatch.getByFuzzy(any())
            }
        }

    @Test
    fun `fallback should use install order when nothing is saved`() =
        runTest(testDispatcher) {
            val a = FakeProvider("a")
            val b = FakeProvider("b")
            install(FakeProvider(movie.providerId, links = null), a, b)

            useCase(fallbackMovie, null).toList()

            coVerifyOrder {
                a.crossMatch.getByFuzzy(any())
                b.crossMatch.getByFuzzy(any())
            }
        }

    @Test
    fun `fallback should stop at the first provider with links`() =
        runTest(testDispatcher) {
            val a = FakeProvider("a")
            val b = FakeProvider("b")
            install(FakeProvider(movie.providerId, links = null), a, b)
            crossMatchOrder = listOf("b", "a")
            coEvery { b.crossMatch.getById(any(), any()) } returns fallbackMovie
            coEvery { b.links!!.getLinks(any(), any(), any()) } answers {
                cache(stream("valid", expiresOn = Long.MAX_VALUE))
            }

            val states = useCase(fallbackMovie, null).toList()

            expectThat(states).last().isA<LoadLinksState.Success>()
            coVerify(exactly = 0) { a.crossMatch.getById(any(), any()) }
        }

    @Test
    fun `the title's own provider should still go first`() =
        runTest(testDispatcher) {
            val own = FakeProvider(movie.providerId)
            val a = FakeProvider("a")
            install(own, a)
            crossMatchOrder = listOf("a", movie.providerId)

            useCase(fallbackMovie, null).toList()

            coVerifyOrder {
                own.links!!.getLinks(any(), any(), any())
                a.crossMatch.getById(any(), any())
            }
        }

    @Test
    fun `a provider that throws while exposing its api should be skipped`() =
        runTest(testDispatcher) {
            val a = FakeProvider("a")
            val b = FakeProvider("b")
            install(FakeProvider(movie.providerId, links = null), a, b)
            crossMatchOrder = listOf("b", "a")
            coEvery { b.plugin.getCrossMatchApi(any()) } throws IllegalStateException()

            useCase(fallbackMovie, null).toList()

            coVerify(exactly = 1) { a.crossMatch.getByFuzzy(any()) }
        }

    @Test
    fun `fallback should still run when the title's own provider throws while exposing its api`() =
        runTest(testDispatcher) {
            val own = FakeProvider(movie.providerId)
            val a = FakeProvider("a")
            install(own, a)
            coEvery { own.plugin.getMediaLinkApi(any()) } throws IllegalStateException()

            useCase(fallbackMovie, null).toList()

            coVerify(exactly = 1) { a.crossMatch.getByFuzzy(any()) }
        }

    @Test
    fun `fallback should move on when a provider ignores cancellation past the timeout`() =
        runTest(testDispatcher, timeout = 5.seconds) {
            val gate = CompletableDeferred<Unit>()
            val a = FakeProvider("a")
            val b = FakeProvider("b")
            install(FakeProvider(movie.providerId, links = null), a, b)
            linksTimeoutSeconds = 30
            coEvery { a.crossMatch.getById(any(), any()) } coAnswers {
                withContext(NonCancellable) { gate.await() }
                null
            }

            launch {
                delay(1.minutes)
                gate.complete(Unit)
            }
            useCase(fallbackMovie, null).toList()

            coVerify(exactly = 1) { b.crossMatch.getByFuzzy(any()) }
            expectThat(currentTime).isEqualTo(30_000L)
        }

    @Test
    fun `fallback should run when the title's own provider passes the timeout`() =
        runTest(testDispatcher, timeout = 5.seconds) {
            val own = FakeProvider(movie.providerId)
            val a = FakeProvider("a")
            install(own, a)
            linksTimeoutSeconds = 30
            coEvery { own.links!!.getLinks(any(), any(), any()) } coAnswers { awaitCancellation() }

            val states = useCase(fallbackMovie, null).toList()

            expectThat(states).none { isA<LoadLinksState.Error>() }
            coVerify(exactly = 1) { a.crossMatch.getByFuzzy(any()) }
        }

    @Test
    fun `links found before the timeout should still be used`() =
        runTest(testDispatcher, timeout = 5.seconds) {
            val own = FakeProvider(movie.providerId)
            val a = FakeProvider("a")
            install(own, a)
            linksTimeoutSeconds = 30
            coEvery { own.links!!.getLinks(any(), any(), any()) } coAnswers {
                cache(stream("valid", expiresOn = Long.MAX_VALUE))
                awaitCancellation()
            }

            val states = useCase(fallbackMovie, null).toList()

            expectThat(states).last().isA<LoadLinksState.Success>()
            coVerify(exactly = 0) { a.crossMatch.getById(any(), any()) }
        }

    @Test
    fun `a slow provider should not be cut off when the timeout is zero or negative`() =
        runTest(testDispatcher) {
            val a = FakeProvider("a")
            val b = FakeProvider("b")
            install(FakeProvider(movie.providerId, links = null), a, b)
            coEvery { a.crossMatch.getById(any(), any()) } coAnswers {
                delay(10.minutes)
                null
            }

            listOf(0, -1).forEach {
                linksTimeoutSeconds = it
                useCase(fallbackMovie, null).toList()
            }

            coVerify(exactly = 2) { a.crossMatch.getByFuzzy(any()) }
        }

    @Test
    fun `fallback should run when the title's own provider is not installed`() =
        runTest(testDispatcher) {
            val own = FakeProvider(movie.providerId)
            val a = FakeProvider("a")
            install(own, a)
            coEvery { providerRepository.getProvider(movie.providerId, OWNER_ID) } returns null
            coEvery { providerRepository.getProviders(OWNER_ID) } returns listOf(a.wrapper)

            useCase(fallbackMovie, null).toList()

            coVerify(exactly = 1) { a.crossMatch.getByFuzzy(any()) }
        }

    @Test
    fun `fallback should use fuzzy matching when the title has no external ids`() =
        runTest(testDispatcher) {
            val a = FakeProvider("a")
            install(FakeProvider(movie.providerId), a)

            useCase(movie, null).toList()

            coVerify(exactly = 1) { a.crossMatch.getByFuzzy(movie) }
            coVerify(exactly = 0) { a.crossMatch.getById(any(), any()) }
        }

    private val fallbackMovie = movie.copy(externalIds = mapOf(MediaIdSource.TMDB to "1"))

    private fun install(own: FakeProvider, vararg others: FakeProvider) {
        coEvery {
            mediaLinksRepository.getLinksByProvider(OWNER_ID, movie.providerId, movie.id, null, null)
        } returns null
        coEvery { providerRepository.getProvider(movie.providerId, OWNER_ID) } returns own.wrapper
        coEvery { providerRepository.getProviders(OWNER_ID) } returns
            listOf(own.wrapper) + others.map { it.wrapper }
    }

    private class FakeProvider(
        id: String,
        val links: MediaLinkProviderApi? = mockk(relaxed = true) {
            every { supportedLinkTypes } returns setOf(MediaLinkType.STREAMS)
        },
    ) {
        val crossMatch: CrossMatchProviderApi = mockk {
            coEvery { getById(any(), any()) } returns null
            coEvery { getByFuzzy(any()) } returns null
        }
        val plugin = mockk<ProviderPlugin> {
            coEvery { getMediaLinkApi(any()) } returns links
            coEvery { getCrossMatchApi(any()) } returns crossMatch
        }
        val wrapper = ProviderResponseWrapper(
            provider = DatabaseTestDefaults.getInstalledProvider(id = id, ownerId = OWNER_ID),
            plugin = plugin,
            metadata = ProviderMetadata(
                id = id,
                name = id,
                repositoryUrl = "",
                buildUrl = "",
                versionName = "1.0.0",
                versionCode = 1,
                language = Language.Multiple,
                providerType = ProviderType.All,
                status = ProviderStatus.Working,
            ),
        )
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
