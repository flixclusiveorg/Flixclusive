package com.flixclusive.domain.provider.util.extensions

import com.flixclusive.core.common.provider.ProviderConstants
import com.flixclusive.data.downloads.model.DownloadState
import com.flixclusive.data.downloads.model.DownloadStatus
import com.flixclusive.domain.downloads.model.DownloadRequest
import com.flixclusive.domain.downloads.usecase.CancelDownloadUseCase
import com.flixclusive.domain.downloads.usecase.DownloadFileUseCase
import com.flixclusive.model.provider.ProviderMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext
import java.io.File

suspend fun DownloadFileUseCase.downloadProvider(
    file: File,
    metadata: ProviderMetadata,
    onStateChange: (DownloadState) -> Unit,
) {
    val providerDownloadRequest = DownloadRequest.from(
        url = metadata.buildUrl,
        destinationPath = file.parent!!,
        fileName = file.name,
    )

    val slashIndex = metadata.buildUrl.lastIndexOf('/')
    val updaterUrl = if (slashIndex != -1) {
        metadata.buildUrl.substring(0, slashIndex + 1) + ProviderConstants.UPDATER_JSON_FILE
    } else {
        metadata.buildUrl + ProviderConstants.UPDATER_JSON_FILE
    }

    val updaterJsonDownloadRequest = DownloadRequest(
        id = getUpdaterDownloadId(providerDownloadRequest.id),
        url = updaterUrl,
        destinationPath = file.parent!!,
        fileName = ProviderConstants.UPDATER_JSON_FILE,
    )

    invoke(updaterJsonDownloadRequest).collect {
        it.throwIfCancelled()
        onStateChange(
            it.copy(
                id = providerDownloadRequest.id,
                status = if (it.status == DownloadStatus.COMPLETED) DownloadStatus.DOWNLOADING else it.status,
                progress = it.progress * 0.2f
            )
        )
    }

    invoke(providerDownloadRequest).collect {
        it.throwIfCancelled()
        onStateChange(
            it.copy(
                progress = (it.progress * 0.8f) + 20f
            )
        )
    }
}

suspend fun CancelDownloadUseCase.cancelProviderDownload(
    downloadId: String,
    installJob: Job?,
) = withContext(NonCancellable) {
    installJob?.cancelAndJoin()
    invoke(getUpdaterDownloadId(downloadId))
    invoke(downloadId)
}

private fun getUpdaterDownloadId(providerDownloadId: String) = "$providerDownloadId-updater"

private fun DownloadState.throwIfCancelled() {
    if (status == DownloadStatus.CANCELLED) throw CancellationException("Download $id was cancelled")
}
