package com.flixclusive.domain.provider.usecase.manage.impl

import android.content.Context
import com.flixclusive.core.common.provider.ProviderFile
import com.flixclusive.core.database.entity.provider.InstalledProvider
import com.flixclusive.core.datastore.DataStoreManager
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.datastore.model.user.ProviderPreferences
import com.flixclusive.core.datastore.model.user.UserPreferences
import com.flixclusive.core.testing.database.DatabaseTestDefaults
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.data.provider.repository.ProviderResponseWrapper
import com.flixclusive.domain.provider.usecase.manage.LoadProviderUseCase
import com.flixclusive.domain.provider.usecase.manage.ProviderResult
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import strikt.api.expectThat
import strikt.assertions.isA
import strikt.assertions.isEqualTo
import strikt.assertions.single
import java.io.File
import java.io.FileNotFoundException

class UnreadableDebugProviderTest {
    @get:Rule
    val logRule = LogRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(testDispatcher)
    private val providerRepository = mockk<ProviderRepository>()
    private val userSessionDataStore = mockk<UserSessionDataStore> {
        every { currentUserId } returns flowOf(OWNER_ID)
    }

    private lateinit var debugProvider: InstalledProvider

    @Before
    fun setUp() {
        val repositoryDir = folder.newFolder("owner-repo")
        File(repositoryDir, "updater.json").apply {
            writeText("[]")
            setReadable(false)
        }

        debugProvider = DatabaseTestDefaults.getInstalledProvider(
            ownerId = OWNER_ID,
            filePath = File(repositoryDir, "Test.flx").absolutePath,
            isDebug = true,
        )

        mockkObject(ProviderFile)
        every { ProviderFile.getDebugProvidersDirPath() } returns folder.root.absolutePath
    }

    @After
    fun tearDown() {
        unmockkObject(ProviderFile)
    }

    @Test
    fun `initializing should still load the other providers`() =
        runTest(testDispatcher) {
            val other = DatabaseTestDefaults.getInstalledProvider(id = "other", ownerId = OWNER_ID)
            val loaded = ProviderResult.Success(provider = mockk())
            val loadProvider = mockk<LoadProviderUseCase> {
                every { this@mockk.invoke(other) } returns flowOf(loaded)
            }
            val dataStoreManager = mockk<DataStoreManager> {
                every {
                    getUserPrefsAsFlow(UserPreferences.PROVIDER_PREFS_KEY, ProviderPreferences::class)
                } returns flowOf(ProviderPreferences())
            }
            coEvery { providerRepository.getProviders(OWNER_ID) } returns
                listOf(ProviderResponseWrapper(provider = other, plugin = null, metadata = null))

            val initializeProviders = InitializeProvidersUseCaseImpl(
                dataStoreManager = dataStoreManager,
                userSessionDataStore = userSessionDataStore,
                loadProviderUseCase = loadProvider,
                providerRepository = providerRepository,
                installedRepoRepository = mockk(),
                appDispatchers = appDispatchers,
            )

            expectThat(initializeProviders().toList()).single().isEqualTo(loaded)
        }

    @Test
    fun `loading should fail with the read error`() =
        runTest(testDispatcher) {
            coEvery { providerRepository.getProvider(debugProvider.id, OWNER_ID) } returns null

            val loadProvider = LoadProviderUseCaseImpl(
                context = mockk<Context>(relaxed = true),
                userSessionDataStore = userSessionDataStore,
                providerRepository = providerRepository,
                appDispatchers = appDispatchers,
            )

            expectThat(loadProvider(debugProvider).toList())
                .single()
                .isA<ProviderResult.Failure>()
                .get { error }
                .isA<FileNotFoundException>()
        }

    private companion object {
        const val OWNER_ID = "owner-1"
    }
}
