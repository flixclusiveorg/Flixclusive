package com.flixclusive.domain.provider.usecase

import com.flixclusive.core.common.locale.UiText
import com.flixclusive.data.downloads.model.DownloadState
import com.flixclusive.data.downloads.model.DownloadStatus
import com.flixclusive.domain.downloads.model.DownloadRequest
import com.flixclusive.domain.downloads.usecase.DownloadFileUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File

internal class FakeDownloadFileUseCase(
    private val lastStatus: (DownloadRequest) -> DownloadStatus = { DownloadStatus.COMPLETED },
) : DownloadFileUseCase {
    val requests = mutableListOf<DownloadRequest>()

    override fun invoke(request: DownloadRequest): Flow<DownloadState> {
        requests += request
        val file = File(request.destinationPath, request.fileName)

        return flow {
            emit(DownloadState(id = request.id, status = DownloadStatus.DOWNLOADING, progress = 50f))

            val status = lastStatus(request)
            if (status == DownloadStatus.COMPLETED) {
                file.parentFile?.mkdirs()
                file.writeText("new")
            }

            emit(
                DownloadState(
                    id = request.id,
                    status = status,
                    progress = if (status == DownloadStatus.COMPLETED) 100f else 50f,
                    error = if (status == DownloadStatus.FAILED) UiText.from("HTTP 500") else null,
                    file = file,
                )
            )
        }
    }
}
