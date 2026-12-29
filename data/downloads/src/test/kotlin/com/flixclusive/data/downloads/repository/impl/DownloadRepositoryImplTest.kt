package com.flixclusive.data.downloads.repository.impl

import app.cash.turbine.test
import com.flixclusive.core.common.dispatchers.AppDispatchers
import com.flixclusive.core.network.download.CoroutineDownloader
import com.flixclusive.core.network.download.DownloadProgress
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.downloads.model.DownloadState
import com.flixclusive.data.downloads.model.DownloadStatus
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isNull
import java.io.File
import java.io.IOException

class DownloadRepositoryImplTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var coroutineDownloader: CoroutineDownloader
    private lateinit var downloadRepository: DownloadRepositoryImpl
    private lateinit var appDispatchers: AppDispatchers

    private val mockFile = mockk<File>()

    @get:Rule
    val logRule = LogRule()

    @Before
    fun setup() {
        coroutineDownloader = mockk()
        appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(testDispatcher)
        downloadRepository = DownloadRepositoryImpl(
            coroutineDownloader,
            appDispatchers
        )
    }

    @Test
    fun `when getting download state for new id then returns initial state`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"

            val stateFlow = downloadRepository.getDownloadState(downloadId)

            stateFlow.test {
                val initialState = awaitItem()
                expectThat(initialState.id).isEqualTo(downloadId)
                expectThat(initialState.status).isEqualTo(DownloadStatus.IDLE)
                expectThat(initialState.progress).isEqualTo(0f)
                expectThat(initialState.bytesDownloaded).isEqualTo(0L)
                expectThat(initialState.totalBytes).isEqualTo(0L)
                expectThat(initialState.error).isNull()
                cancelAndIgnoreRemainingEvents()
            }

            advanceUntilIdle()
        }

    @Test
    fun `when getting same download state multiple times then returns same flow`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"

            val stateFlow1 = downloadRepository.getDownloadState(downloadId).first()
            val stateFlow2 = downloadRepository.getDownloadState(downloadId).first()

            expectThat(stateFlow1).isEqualTo(stateFlow2)

            advanceUntilIdle()
        }

    @Test
    fun `when download succeeds with progress then updates state correctly`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"
            val url = "https://example.com/file.apk"
            val progressSteps = listOf(
                DownloadProgress(bytesDownloaded = 250L, totalBytes = 1000L, progress = 25f, isComplete = false),
                DownloadProgress(bytesDownloaded = 500L, totalBytes = 1000L, progress = 50f, isComplete = false),
                DownloadProgress(bytesDownloaded = 750L, totalBytes = 1000L, progress = 75f, isComplete = false),
                DownloadProgress(bytesDownloaded = 1000L, totalBytes = 1000L, progress = 100f, isComplete = true),
            )

            every { coroutineDownloader.download(url, mockFile) } returns flow {
                progressSteps.forEach { emit(it) }
            }

            val stateFlow = downloadRepository.getDownloadState(downloadId)

            stateFlow.test {
                val initialState = awaitItem()
                expectThat(initialState.status).isEqualTo(DownloadStatus.IDLE)

                downloadRepository.executeDownload(downloadId, url, mockFile)

                val downloadingState = awaitItem()
                expectThat(downloadingState.status).isEqualTo(DownloadStatus.DOWNLOADING)

                val progress25State = awaitItem()
                expectThat(progress25State.status).isEqualTo(DownloadStatus.DOWNLOADING)
                expectThat(progress25State.progress).isEqualTo(25f)
                expectThat(progress25State.bytesDownloaded).isEqualTo(250L)
                expectThat(progress25State.totalBytes).isEqualTo(1000L)

                val progress50State = awaitItem()
                expectThat(progress50State.status).isEqualTo(DownloadStatus.DOWNLOADING)
                expectThat(progress50State.progress).isEqualTo(50f)
                expectThat(progress50State.bytesDownloaded).isEqualTo(500L)

                val progress75State = awaitItem()
                expectThat(progress75State.status).isEqualTo(DownloadStatus.DOWNLOADING)
                expectThat(progress75State.progress).isEqualTo(75f)
                expectThat(progress75State.bytesDownloaded).isEqualTo(750L)

                val completedState = awaitItem()
                expectThat(completedState.status).isEqualTo(DownloadStatus.COMPLETED)
                expectThat(completedState.progress).isEqualTo(100f)
                expectThat(completedState.bytesDownloaded).isEqualTo(1000L)
                expectThat(completedState.totalBytes).isEqualTo(1000L)

                cancelAndIgnoreRemainingEvents()
            }

            advanceUntilIdle()
        }

    @Test
    fun `when download fails then updates state with error`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"
            val url = "https://example.com/file.apk"
            val errorMessage = "Network error"
            val exception = IOException(errorMessage)

            every { coroutineDownloader.download(url, mockFile) } throws exception

            val stateFlow = downloadRepository.getDownloadState(downloadId)

            stateFlow.test {
                val initialState = awaitItem()
                expectThat(initialState.status).isEqualTo(DownloadStatus.IDLE)

                downloadRepository.executeDownload(downloadId, url, mockFile)

                val downloadingState = awaitItem()
                expectThat(downloadingState.status).isEqualTo(DownloadStatus.DOWNLOADING)

                val failedState = awaitItem()
                expectThat(failedState.status).isEqualTo(DownloadStatus.FAILED)
                expectThat(failedState.error?.toString()).isEqualTo(errorMessage)

                cancelAndIgnoreRemainingEvents()
            }

            advanceUntilIdle()
        }

    @Test
    fun `when download is cancelled then updates state to cancelled`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"

            val stateFlow = downloadRepository.getDownloadState(downloadId)

            stateFlow.test {
                val initialState = awaitItem()
                expectThat(initialState.status).isEqualTo(DownloadStatus.IDLE)

                downloadRepository.cancelDownload(downloadId)

                val cancelledState = awaitItem()
                expectThat(cancelledState.status).isEqualTo(DownloadStatus.CANCELLED)

                cancelAndIgnoreRemainingEvents()
            }

            advanceUntilIdle()
        }

    @Test
    fun `when multiple downloads run concurrently then each maintains separate state`() =
        runTest(testDispatcher) {
            val downloadId1 = "test_download_1"
            val downloadId2 = "test_download_2"
            val url1 = "https://example.com/file1.apk"
            val url2 = "https://example.com/file2.apk"

            val progress1 = listOf(
                DownloadProgress(bytesDownloaded = 500L, totalBytes = 1000L, progress = 50f, isComplete = false),
                DownloadProgress(bytesDownloaded = 1000L, totalBytes = 1000L, progress = 100f, isComplete = true),
            )

            val progress2 = listOf(
                DownloadProgress(bytesDownloaded = 250L, totalBytes = 500L, progress = 50f, isComplete = false),
                DownloadProgress(bytesDownloaded = 500L, totalBytes = 500L, progress = 100f, isComplete = true),
            )

            every { coroutineDownloader.download(url1, any()) } returns flow {
                progress1.forEach { emit(it) }
            }

            every { coroutineDownloader.download(url2, any()) } returns flow {
                progress2.forEach { emit(it) }
            }

            val stateFlow1 = downloadRepository.getDownloadState(downloadId1)
            val stateFlow2 = downloadRepository.getDownloadState(downloadId2)

            stateFlow1.test {
                val initialState1 = awaitItem()
                expectThat(initialState1.id).isEqualTo(downloadId1)
                expectThat(initialState1.status).isEqualTo(DownloadStatus.IDLE)

                downloadRepository.executeDownload(downloadId1, url1, mockFile)

                skipItems(2) // Skip downloading and progress states
                val completedState1 = awaitItem()
                expectThat(completedState1.status).isEqualTo(DownloadStatus.COMPLETED)
                expectThat(completedState1.totalBytes).isEqualTo(1000L)

                cancelAndIgnoreRemainingEvents()
            }

            stateFlow2.test {
                val initialState2 = awaitItem()
                expectThat(initialState2.id).isEqualTo(downloadId2)
                expectThat(initialState2.status).isEqualTo(DownloadStatus.IDLE)

                downloadRepository.executeDownload(downloadId2, url2, mockFile)

                skipItems(2) // Skip downloading and progress states
                val completedState2 = awaitItem()
                expectThat(completedState2.status).isEqualTo(DownloadStatus.COMPLETED)
                expectThat(completedState2.totalBytes).isEqualTo(500L)

                cancelAndIgnoreRemainingEvents()
            }

            advanceUntilIdle()
        }

    @Test
    fun `when download progress has zero total bytes then handles gracefully`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"
            val url = "https://example.com/file.apk"
            val progressWithZeroTotal = DownloadProgress(
                bytesDownloaded = 100L,
                totalBytes = 0L,
                progress = 0f,
                isComplete = true,
            )

            every { coroutineDownloader.download(url, mockFile) } returns flowOf(progressWithZeroTotal)

            val stateFlow = downloadRepository.getDownloadState(downloadId)

            stateFlow.test {
                val initialState = awaitItem()
                expectThat(initialState.status).isEqualTo(DownloadStatus.IDLE)

                downloadRepository.executeDownload(downloadId, url, mockFile)

                val downloadingState = awaitItem()
                expectThat(downloadingState.status).isEqualTo(DownloadStatus.DOWNLOADING)

                val completedState = awaitItem()
                expectThat(completedState.status).isEqualTo(DownloadStatus.COMPLETED)
                expectThat(completedState.progress).isEqualTo(0f)
                expectThat(completedState.bytesDownloaded).isEqualTo(100L)
                expectThat(completedState.totalBytes).isEqualTo(0L)

                cancelAndIgnoreRemainingEvents()
            }

            advanceUntilIdle()
        }

    @Test
    fun `when download ends without a complete event then state is completed`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"
            val url = "https://example.com/provider.flx"
            val lastProgress = DownloadProgress(
                bytesDownloaded = 995L,
                totalBytes = 1000L,
                progress = 99.5f,
                isComplete = false,
            )

            every { coroutineDownloader.download(url, mockFile) } returns flowOf(lastProgress)

            downloadRepository.getDownloadState(downloadId).test {
                expectThat(awaitItem().status).isEqualTo(DownloadStatus.IDLE)

                downloadRepository.executeDownload(downloadId, url, mockFile)
                advanceUntilIdle()

                expectThat(expectMostRecentItem().status).isEqualTo(DownloadStatus.COMPLETED)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `when an observer leaves a running download then the next observer follows it to the end`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"
            val url = "https://example.com/provider.flx"
            val events = Channel<DownloadProgress>(Channel.UNLIMITED)

            every { coroutineDownloader.download(url, mockFile) } returns events.consumeAsFlow()

            val firstObserver = launch { downloadRepository.getDownloadState(downloadId).collect {} }
            advanceUntilIdle()
            downloadRepository.executeDownload(downloadId, url, mockFile)
            events.send(DownloadProgress(500L, 1000L, 50f, isComplete = false))
            advanceUntilIdle()

            firstObserver.cancelAndJoin()

            downloadRepository.getDownloadState(downloadId).test {
                expectThat(awaitItem().progress).isEqualTo(50f)

                events.send(DownloadProgress(1000L, 1000L, 100f, isComplete = true))
                events.close()

                expectThat(awaitItem().status).isEqualTo(DownloadStatus.COMPLETED)
                awaitComplete()
            }
        }

    @Test
    fun `when a cancelled download stops late then the state of the retry is kept`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"
            val url = "https://example.com/provider.flx"
            val oldTransferEnded = CompletableDeferred<Unit>()
            val retryProgress = DownloadProgress(1000L, 1000L, 100f, isComplete = true)

            every { coroutineDownloader.download(url, mockFile) } returnsMany listOf(
                flow { withContext(NonCancellable) { oldTransferEnded.await() } },
                flowOf(retryProgress),
            )

            downloadRepository.executeDownload(downloadId, url, mockFile)
            advanceUntilIdle()
            downloadRepository.cancelDownload(downloadId)

            downloadRepository.getDownloadState(downloadId).test {
                expectThat(awaitItem().status).isEqualTo(DownloadStatus.IDLE)

                oldTransferEnded.complete(Unit)
                advanceUntilIdle()
                downloadRepository.executeDownload(downloadId, url, mockFile)
                advanceUntilIdle()

                expectThat(expectMostRecentItem().status).isEqualTo(DownloadStatus.COMPLETED)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `when a running download is cancelled then observers end on cancelled without an error`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"
            val url = "https://example.com/provider.flx"

            every { coroutineDownloader.download(url, mockFile) } returns flow {
                emit(DownloadProgress(500L, 1000L, 50f, isComplete = false))
                awaitCancellation()
            }

            val lateStates = mutableListOf<DownloadState>()
            downloadRepository.getDownloadState(downloadId).test {
                downloadRepository.executeDownload(downloadId, url, mockFile)
                advanceUntilIdle()
                expectThat(expectMostRecentItem().status).isEqualTo(DownloadStatus.DOWNLOADING)

                val slowObserver = launch(start = CoroutineStart.UNDISPATCHED) {
                    downloadRepository.getDownloadState(downloadId).collect { lateStates += it }
                }
                downloadRepository.cancelDownload(downloadId)
                advanceUntilIdle()

                val lastState = awaitItem()
                expectThat(lastState.status).isEqualTo(DownloadStatus.CANCELLED)
                expectThat(lastState.error).isNull()
                awaitComplete()
                slowObserver.join()
            }

            expectThat(lateStates.last().status).isEqualTo(DownloadStatus.CANCELLED)
            expectThat(lateStates.last().error).isNull()
        }

    @Test
    fun `when a cancelled download fails while stopping then it stays cancelled`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"
            val url = "https://example.com/provider.flx"

            every { coroutineDownloader.download(url, mockFile) } returns flow {
                try {
                    awaitCancellation()
                } finally {
                    throw IOException("Canceled")
                }
            }

            val states = mutableListOf<DownloadState>()
            val observer = launch {
                downloadRepository.getDownloadState(downloadId).collect { states += it }
            }
            downloadRepository.executeDownload(downloadId, url, mockFile)
            advanceUntilIdle()
            downloadRepository.cancelDownload(downloadId)
            advanceUntilIdle()
            observer.join()

            expectThat(states.last().status).isEqualTo(DownloadStatus.CANCELLED)
            expectThat(states.last().error).isNull()
        }

    @Test
    fun `when progress arrives after a cancel then the download stays cancelled`() =
        runTest(testDispatcher) {
            val downloadId = "test_download_1"
            val url = "https://example.com/provider.flx"

            every { coroutineDownloader.download(url, mockFile) } returns flow {
                emit(DownloadProgress(500L, 1000L, 50f, isComplete = false))
                downloadRepository.cancelDownload(downloadId)
                emit(DownloadProgress(1000L, 1000L, 100f, isComplete = true))
            }

            val states = mutableListOf<DownloadState>()
            val observer = launch {
                downloadRepository.getDownloadState(downloadId).collect { states += it }
            }
            runCurrent()
            downloadRepository.executeDownload(downloadId, url, mockFile)
            advanceUntilIdle()
            observer.join()

            expectThat(states.last().status).isEqualTo(DownloadStatus.CANCELLED)
        }

    @Test
    fun `when one download is cancelled then the others complete`() =
        runTest(testDispatcher) {
            val cancelledUrl = "https://example.com/a.flx"
            val otherUrl = "https://example.com/b.flx"
            val otherGate = CompletableDeferred<Unit>()

            every { coroutineDownloader.download(cancelledUrl, mockFile) } returns flow { awaitCancellation() }
            every { coroutineDownloader.download(otherUrl, mockFile) } returns flow {
                otherGate.await()
                emit(DownloadProgress(1000L, 1000L, 100f, isComplete = true))
            }

            downloadRepository.getDownloadState("other").test {
                downloadRepository.executeDownload("cancelled", cancelledUrl, mockFile)
                downloadRepository.executeDownload("other", otherUrl, mockFile)
                advanceUntilIdle()

                downloadRepository.cancelDownload("cancelled")
                otherGate.complete(Unit)
                advanceUntilIdle()

                expectThat(expectMostRecentItem().status).isEqualTo(DownloadStatus.COMPLETED)
                cancelAndIgnoreRemainingEvents()
            }
        }
}
