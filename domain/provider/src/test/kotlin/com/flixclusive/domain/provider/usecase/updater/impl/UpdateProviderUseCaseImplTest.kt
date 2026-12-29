package com.flixclusive.domain.provider.usecase.updater.impl

import android.content.Context
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.testing.database.DatabaseTestDefaults
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.core.testing.provider.ProviderTestDefaults
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.downloads.model.DownloadStatus
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.data.provider.repository.ProviderResponseWrapper
import com.flixclusive.domain.provider.usecase.FakeDownloadFileUseCase
import com.flixclusive.domain.provider.usecase.get.GetProviderFromRemoteUseCase
import com.flixclusive.domain.provider.usecase.manage.DownloadProviderResult
import com.flixclusive.domain.provider.usecase.manage.LoadProviderUseCase
import com.flixclusive.domain.provider.usecase.manage.ProviderResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import strikt.api.expectThat
import strikt.assertions.contains
import strikt.assertions.isA
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isNotNull
import java.io.File

class UpdateProviderUseCaseImplTest {
    @get:Rule
    val logRule = LogRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val metadata = ProviderTestDefaults.getProviderMetadata()
    private val directory by lazy {
        File(folder.root, "providers/user-user/flixclusiveorg-providers-template").apply { mkdirs() }
    }
    private val file by lazy { File(directory, "BasicDummyProvider.flx") }
    private val providerRepository = mockk<ProviderRepository>(relaxUnitFun = true)

    @Before
    fun setUp() {
        file.writeText("old")
        File(directory, "updater.json").writeText("old")

        coEvery { providerRepository.getProvider(any(), any()) } returns ProviderResponseWrapper(
            provider = DatabaseTestDefaults.getInstalledProvider(
                id = metadata.id,
                ownerId = "user",
                filePath = file.absolutePath,
            ),
            plugin = null,
            metadata = metadata,
        )
    }

    @Test
    fun `a cancelled update keeps the installed file and is not registered`() =
        runTest(testDispatcher) {
            val useCase = createUseCase {
                if (it == "updater.json") DownloadStatus.COMPLETED else DownloadStatus.CANCELLED
            }

            val error = runCatching { useCase(metadata).toList() }.exceptionOrNull()

            expectThat(error).isNotNull().isA<CancellationException>()
            expectThat(file.readText()).isEqualTo("old")
            coVerify(exactly = 0) { providerRepository.install(any(), any()) }
        }

    @Test
    fun `a cancelled update is neither updated nor failed in a batch`() =
        runTest(testDispatcher) {
            val result = createUseCase { DownloadStatus.CANCELLED }(listOf(metadata))

            expectThat(result.success).isEmpty()
            expectThat(result.failed).isEmpty()
        }

    @Test
    fun `a failed update keeps the installed file and reports a failure`() =
        runTest(testDispatcher) {
            val results = createUseCase { DownloadStatus.FAILED }(metadata).toList()

            expectThat(results.last()).isA<DownloadProviderResult.Failure>()
            expectThat(file.readText()).isEqualTo("old")
        }

    @Test
    fun `a finished update replaces the installed file`() =
        runTest(testDispatcher) {
            val results = createUseCase { DownloadStatus.COMPLETED }(metadata).toList()

            expectThat(results).contains(DownloadProviderResult.Success)
            expectThat(file.readText()).isEqualTo("new")
        }

    private fun createUseCase(lastStatus: (String) -> DownloadStatus) =
        UpdateProviderUseCaseImpl(
            context = mockk<Context>(relaxed = true) {
                every { getExternalFilesDir(null) } returns folder.root
            },
            userSessionDataStore = mockk<UserSessionDataStore> { every { currentUserId } returns flowOf("user") },
            providerRepository = providerRepository,
            loadProvider = mockk<LoadProviderUseCase> {
                every { this@mockk.invoke(any()) } returns flowOf(ProviderResult.Success(metadata))
            },
            unloadProvider = mockk(relaxed = true),
            downloadFile = FakeDownloadFileUseCase { lastStatus(it.fileName) },
            getProviderFromRemoteUseCase = mockk<GetProviderFromRemoteUseCase> {
                coEvery { this@mockk.invoke(any(), any<String>()) } returns metadata
            },
            appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(testDispatcher),
        )
}
