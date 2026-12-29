package com.flixclusive.domain.provider.util.extensions

import com.flixclusive.core.testing.provider.ProviderTestDefaults
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.downloads.model.DownloadState
import com.flixclusive.data.downloads.model.DownloadStatus
import com.flixclusive.domain.downloads.usecase.CancelDownloadUseCase
import com.flixclusive.domain.provider.usecase.FakeDownloadFileUseCase
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.containsExactlyInAnyOrder
import strikt.assertions.isA
import strikt.assertions.isEqualTo
import strikt.assertions.isNotNull
import strikt.assertions.isNull
import java.io.File

class DownloadProviderTest {
    @get:Rule
    val logRule = LogRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val states = mutableListOf<DownloadState>()

    @Test
    fun `a cancelled updater file stops before the provider file is requested`() =
        runTest {
            val downloadFile = FakeDownloadFileUseCase { DownloadStatus.CANCELLED }

            val error = downloadFile.download("A")

            expectThat(error).isNotNull().isA<CancellationException>()
            expectThat(downloadFile.requests.map { it.fileName }).containsExactly("updater.json")
        }

    @Test
    fun `a cancelled provider file ends in cancellation`() =
        runTest {
            val downloadFile = FakeDownloadFileUseCase {
                if (it.fileName == "A.flx") DownloadStatus.CANCELLED else DownloadStatus.COMPLETED
            }

            expectThat(downloadFile.download("A")).isNotNull().isA<CancellationException>()
        }

    @Test
    fun `a failed updater file still reports its error`() =
        runTest {
            val downloadFile = FakeDownloadFileUseCase { DownloadStatus.FAILED }

            expectThat(downloadFile.download("A")).isNull()
            expectThat(states.first { it.status == DownloadStatus.FAILED }.error).isNotNull()
        }

    @Test
    fun `providers of one repository do not share the updater download`() =
        runTest {
            val downloadFile = FakeDownloadFileUseCase()

            downloadFile.download("A")
            downloadFile.download("B")

            val updaterIds = downloadFile.requests.filter { it.fileName == "updater.json" }.map { it.id }
            expectThat(updaterIds.distinct().size).isEqualTo(2)
        }

    @Test
    fun `both phases report the id of the provider download`() =
        runTest {
            val downloadFile = FakeDownloadFileUseCase()

            downloadFile.download("A")

            val providerId = downloadFile.requests.single { it.fileName == "A.flx" }.id
            expectThat(states.map { it.id }.distinct()).containsExactly(providerId)
        }

    @Test
    fun `cancelling waits for the install to stop and then cancels both downloads`() =
        runTest {
            val downloadFile = FakeDownloadFileUseCase()
            downloadFile.download("A")
            val events = mutableListOf<String>()
            val cancelDownload = mockk<CancelDownloadUseCase> {
                every { this@mockk.invoke(any()) } answers { events += firstArg<String>() }
            }
            val installJob = launch {
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { yield() }
                    events += "install stopped"
                }
            }
            runCurrent()

            val caller = launch(start = CoroutineStart.UNDISPATCHED) {
                cancelDownload.cancelProviderDownload(states.last().id, installJob)
            }
            caller.cancelAndJoin()

            expectThat(events.first()).isEqualTo("install stopped")
            expectThat(events.drop(1)).containsExactlyInAnyOrder(downloadFile.requests.map { it.id })
        }

    private suspend fun FakeDownloadFileUseCase.download(name: String) =
        runCatching {
            downloadProvider(
                file = File(folder.root, "$name.flx"),
                metadata = ProviderTestDefaults.getProviderMetadata(
                    id = name,
                    buildUrl = "https://example.com/builds/$name.flx",
                ),
                onStateChange = { states += it },
            )
        }.exceptionOrNull()
}
