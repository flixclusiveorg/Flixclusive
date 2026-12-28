package com.flixclusive.domain.provider.usecase.get.impl

import com.flixclusive.core.datastore.DataStoreManager
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.datastore.model.user.ProviderPreferences
import com.flixclusive.core.datastore.model.user.UserPreferences
import com.flixclusive.core.testing.database.DatabaseTestDefaults
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.data.provider.repository.ProviderResponseWrapper
import com.flixclusive.model.provider.Language
import com.flixclusive.model.provider.ProviderMetadata
import com.flixclusive.model.provider.ProviderStatus
import com.flixclusive.model.provider.ProviderType
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.capability.MediaLinkType
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class GetCrossMatchProvidersUseCaseImplTest {
    private val testDispatcher = StandardTestDispatcher()
    private val preferences = MutableStateFlow(ProviderPreferences())
    private val providers = MutableStateFlow(emptyList<ProviderResponseWrapper>())
    private val useCase = GetCrossMatchProvidersUseCaseImpl(
        context = mockk(),
        providerRepository = mockk<ProviderRepository> {
            every { getProvidersAsFlow(OWNER_ID) } returns providers
        },
        userSessionDataStore = mockk<UserSessionDataStore> {
            every { currentUserId } returns flowOf(OWNER_ID)
        },
        dataStoreManager = mockk<DataStoreManager> {
            every {
                getUserPrefsAsFlow(UserPreferences.PROVIDER_PREFS_KEY, ProviderPreferences::class)
            } returns preferences
        },
        appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(testDispatcher),
    )

    @Test
    fun `providers should follow the saved order`() =
        runTest(testDispatcher) {
            providers.value = listOf(provider("a"), provider("b"), provider("c"))
            preferences.value = ProviderPreferences(crossMatchOrder = listOf("c", "a"))

            expectThat(useCase().first().map { it.id }).isEqualTo(listOf("c", "a", "b"))
        }

    @Test
    fun `providers that cannot supply fallback streams should be excluded`() =
        runTest(testDispatcher) {
            providers.value = listOf(
                provider("a"),
                provider("subtitles", types = setOf(MediaLinkType.SUBTITLES)),
                provider("no-cross-match", isCrossMatchEnabled = false),
                provider("no-links", isMediaLinkEnabled = false),
            )

            expectThat(useCase().first().map { it.id }).isEqualTo(listOf("a"))
        }

    @Test
    fun `providers should update when the saved order changes`() =
        runTest(testDispatcher) {
            providers.value = listOf(provider("a"), provider("b"))
            val emissions = mutableListOf<List<ProviderMetadata>>()
            backgroundScope.launch { useCase().toList(emissions) }
            runCurrent()

            preferences.value = ProviderPreferences(crossMatchOrder = listOf("b", "a"))
            runCurrent()

            expectThat(emissions.map { list -> list.map { it.id } })
                .isEqualTo(listOf(listOf("a", "b"), listOf("b", "a")))
        }

    private fun provider(
        id: String,
        types: Set<MediaLinkType> = setOf(MediaLinkType.STREAMS),
        isCrossMatchEnabled: Boolean = true,
        isMediaLinkEnabled: Boolean = true,
    ) = ProviderResponseWrapper(
        provider = DatabaseTestDefaults.getInstalledProvider(
            id = id,
            ownerId = OWNER_ID,
            isCrossMatchEnabled = isCrossMatchEnabled,
            isMediaLinkEnabled = isMediaLinkEnabled,
        ),
        plugin = mockk<ProviderPlugin> {
            coEvery { getCrossMatchApi(any()) } returns mockk()
            coEvery { getMediaLinkApi(any()) } returns mockk { every { supportedLinkTypes } returns types }
        },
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

    private companion object {
        const val OWNER_ID = "owner-1"
    }
}
