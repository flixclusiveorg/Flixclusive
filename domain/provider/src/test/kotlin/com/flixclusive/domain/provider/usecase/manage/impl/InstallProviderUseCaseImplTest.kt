package com.flixclusive.domain.provider.usecase.manage.impl

import android.content.Context
import com.flixclusive.core.database.dao.provider.InstalledRepositoryDao
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.testing.database.DatabaseTestDefaults
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.core.testing.provider.ProviderTestDefaults
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.downloads.model.DownloadStatus
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.domain.provider.usecase.FakeDownloadFileUseCase
import com.flixclusive.domain.provider.usecase.manage.DownloadProviderResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import strikt.api.expectThat
import strikt.assertions.isA
import strikt.assertions.isEqualTo
import strikt.assertions.isNotNull
import strikt.assertions.isNull
import strikt.assertions.none

class InstallProviderUseCaseImplTest {
    @get:Rule
    val logRule = LogRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val metadata = ProviderTestDefaults.getProviderMetadata()
    private val providerRepository = mockk<ProviderRepository>(relaxUnitFun = true) {
        coEvery { getProvider(any(), any()) } returns null
    }
    private val installedRepositoryDao = mockk<InstalledRepositoryDao> {
        coEvery { get(any(), any()) } returns DatabaseTestDefaults.getInstalledRepository()
    }
    private val results = mutableListOf<DownloadProviderResult>()

    @Test
    fun `a cancelled provider file is not registered and is not a failure`() =
        runTest(testDispatcher) {
            val error = install { if (it == "updater.json") DownloadStatus.COMPLETED else DownloadStatus.CANCELLED }

            expectThat(error).isNotNull().isA<CancellationException>()
            expectNotRegistered()
            expectThat(results).none { isA<DownloadProviderResult.Failure>() }
        }

    @Test
    fun `a cancelled updater file is not registered and is not a failure`() =
        runTest(testDispatcher) {
            val error = install { DownloadStatus.CANCELLED }

            expectThat(error).isNotNull().isA<CancellationException>()
            expectNotRegistered()
            expectThat(results).none { isA<DownloadProviderResult.Failure>() }
        }

    @Test
    fun `a failed download is reported and not registered`() =
        runTest(testDispatcher) {
            val error = install { if (it == "updater.json") DownloadStatus.COMPLETED else DownloadStatus.FAILED }

            expectThat(error).isNull()
            expectNotRegistered()
            expectThat(results.last()).isA<DownloadProviderResult.Failure>()
        }

    @Test
    fun `an install after a cancelled one is registered`() =
        runTest(testDispatcher) {
            install { DownloadStatus.CANCELLED }

            expectThat(install { DownloadStatus.COMPLETED }).isNull()
            expectThat(results.last()).isEqualTo(DownloadProviderResult.Success)
            coVerify(exactly = 1) { providerRepository.install(any(), metadata) }
        }

    private suspend fun install(lastStatus: (String) -> DownloadStatus): Throwable? {
        val useCase = InstallProviderUseCaseImpl(
            context = mockk<Context>(relaxed = true) {
                every { getExternalFilesDir(null) } returns folder.root
            },
            userSessionDataStore = mockk<UserSessionDataStore> { every { currentUserId } returns flowOf("user") },
            providerRepository = providerRepository,
            installedRepositoryDao = installedRepositoryDao,
            downloadFile = FakeDownloadFileUseCase { lastStatus(it.fileName) },
            appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(testDispatcher),
        )

        return runCatching { useCase(metadata).collect { results += it } }.exceptionOrNull()
    }

    private fun expectNotRegistered() = coVerify(exactly = 0) { providerRepository.install(any(), any()) }
}
