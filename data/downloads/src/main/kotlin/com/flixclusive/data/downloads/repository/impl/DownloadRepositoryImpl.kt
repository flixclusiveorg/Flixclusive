package com.flixclusive.data.downloads.repository.impl

import com.flixclusive.core.common.dispatchers.AppDispatchers
import com.flixclusive.core.common.locale.UiText
import com.flixclusive.core.network.download.CoroutineDownloader
import com.flixclusive.core.util.log.errorLog
import com.flixclusive.data.downloads.model.DownloadState
import com.flixclusive.data.downloads.model.DownloadStatus
import com.flixclusive.data.downloads.repository.DownloadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DownloadRepositoryImpl @Inject constructor(
    private val coroutineDownloader: CoroutineDownloader,
    private val appDispatchers: AppDispatchers,
) : DownloadRepository {
    private val states = ConcurrentHashMap<String, MutableStateFlow<DownloadState>>()

    private val jobs = ConcurrentHashMap<String, Job>()

    private val scope by lazy { CoroutineScope(appDispatchers.io + SupervisorJob()) }

    override fun getDownloadState(id: String): Flow<DownloadState> {
        return stateOf(id)
            .asStateFlow()
            .transformWhile {
                emit(it)
                !it.status.isFinished
            }
    }

    override fun executeDownload(
        id: String,
        url: String,
        destinationFile: File,
    ) {
        val stateFlow = stateOf(id)

        jobs[id]?.cancel()
        jobs[id] = scope.launch {
            try {
                stateFlow.updateUnlessFinished { it.copy(status = DownloadStatus.DOWNLOADING) }

                coroutineDownloader
                    .download(url, destinationFile)
                    .collectLatest { progress ->
                        stateFlow.updateUnlessFinished {
                            it.copy(
                                progress = progress.progress,
                                bytesDownloaded = progress.bytesDownloaded,
                                totalBytes = progress.totalBytes,
                                file = destinationFile,
                                status = when {
                                    progress.isComplete -> DownloadStatus.COMPLETED
                                    else -> DownloadStatus.DOWNLOADING
                                },
                            )
                        }
                    }

                stateFlow.updateUnlessFinished { it.copy(status = DownloadStatus.COMPLETED) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                ensureActive()
                errorLog("Download failed for $id: ${e.message}")
                errorLog(e)
                stateFlow.updateUnlessFinished {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        error = UiText.from(e.message ?: "Unknown error occurred"),
                    )
                }
            } finally {
                if (jobs.remove(id, coroutineContext.job)) {
                    states.remove(id, stateFlow)
                }
            }
        }
    }

    override fun cancelDownload(id: String) {
        jobs.remove(id)?.cancel()
        states.remove(id)?.updateUnlessFinished {
            it.copy(status = DownloadStatus.CANCELLED)
        }
    }

    private fun stateOf(id: String): MutableStateFlow<DownloadState> =
        states.compute(id) { _, current ->
            current?.takeUnless { it.value.status.isFinished } ?: MutableStateFlow(DownloadState(id = id))
        }!!

    private inline fun MutableStateFlow<DownloadState>.updateUnlessFinished(
        transform: (DownloadState) -> DownloadState,
    ) = update { if (it.status.isFinished) it else transform(it) }
}
