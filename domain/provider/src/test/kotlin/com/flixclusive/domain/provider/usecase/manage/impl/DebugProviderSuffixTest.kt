package com.flixclusive.domain.provider.usecase.manage.impl

import com.flixclusive.core.common.provider.ProviderFile
import com.flixclusive.core.database.entity.provider.InstalledProvider
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.testing.database.DatabaseTestDefaults
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.data.provider.repository.ProviderResponseWrapper
import com.flixclusive.model.provider.Language
import com.flixclusive.model.provider.ProviderMetadata
import com.flixclusive.model.provider.ProviderStatus
import com.flixclusive.model.provider.ProviderType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import java.io.File

class DebugProviderSuffixTest {
    @get:Rule
    val logRule = LogRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val installed = slot<InstalledProvider>()
    private val providerRepository = mockk<ProviderRepository>(relaxed = true) {
        coEvery { getProvider(any(), OWNER_ID) } returns null
        coEvery { getProviders(OWNER_ID) } returns emptyList()
        coEvery { install(capture(installed), any()) } returns Unit
    }
    private val initializeProviders = InitializeProvidersUseCaseImpl(
        userSessionDataStore = mockk<UserSessionDataStore> {
            every { currentUserId } returns flowOf(OWNER_ID)
        },
        loadProviderUseCase = mockk(),
        providerRepository = providerRepository,
        installedRepoRepository = mockk(relaxed = true),
        appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(testDispatcher),
    )

    private lateinit var providerFile: File

    @Before
    fun setUp() {
        val repositoryDir = folder.newFolder("owner-repo")
        providerFile = File(repositoryDir, "Test.flx").apply { writeText("") }
        File(repositoryDir, "updater.json").writeText(Json.encodeToString(listOf(metadata)))

        mockkObject(ProviderFile)
        every { ProviderFile.getDebugProvidersDirPath() } returns folder.root.absolutePath
    }

    @After
    fun tearDown() {
        unmockkObject(ProviderFile)
    }

    @Test
    fun `debug providers should always get the suffix`() =
        runTest(testDispatcher) {
            initializeProviders().toList()

            expectThat(installed.captured.id).isEqualTo("test-debug")
        }

    @Test
    fun `a debug provider installed without the suffix should be replaced`() =
        runTest(testDispatcher) {
            val old = existing(isDebug = true, filePath = providerFile.absolutePath)

            initializeProviders().toList()

            coVerify(exactly = 1) { providerRepository.uninstall(old) }
            expectThat(installed.captured) {
                get { id }.isEqualTo("test-debug")
                get { isSearchEnabled }.isFalse()
            }
        }

    @Test
    fun `the regular version of a debug provider should be kept`() =
        runTest(testDispatcher) {
            existing(isDebug = false, filePath = "/regular/Test.flx")

            initializeProviders().toList()

            coVerify(exactly = 0) { providerRepository.uninstall(any()) }
        }

    private fun existing(isDebug: Boolean, filePath: String): InstalledProvider {
        val provider = DatabaseTestDefaults.getInstalledProvider(
            id = metadata.id,
            ownerId = OWNER_ID,
            filePath = filePath,
            isDebug = isDebug,
            isSearchEnabled = false,
        )
        coEvery { providerRepository.getProvider(metadata.id, OWNER_ID) } returns
            ProviderResponseWrapper(provider = provider, plugin = null, metadata = metadata)
        return provider
    }

    private companion object {
        const val OWNER_ID = "owner-1"

        val metadata = ProviderMetadata(
            id = "test",
            name = "Test",
            repositoryUrl = "https://github.com/owner/repo",
            buildUrl = "https://example.com/Test.flx",
            versionName = "1.0.0",
            versionCode = 1,
            language = Language.Multiple,
            providerType = ProviderType.All,
            status = ProviderStatus.Working,
        )
    }
}
