package com.flixclusive.core.network.download.impl

import com.flixclusive.core.common.dispatchers.AppDispatchers
import com.flixclusive.core.network.download.CoroutineDownloader
import com.flixclusive.core.network.download.DownloadProgress
import com.flixclusive.core.network.util.ProgressInterceptor.Companion.addProgressListener
import com.flixclusive.core.network.util.ProgressListener
import com.flixclusive.core.util.log.errorLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.BufferedSource
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

internal class CoroutineDownloaderImpl @Inject constructor(
    client: OkHttpClient,
    private val appDispatchers: AppDispatchers,
) : CoroutineDownloader {
    private val client by lazy {
        client
            .newBuilder()
            .cache(null)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
            .addProgressListener()
    }

    override fun download(
        url: String,
        destinationFile: File,
    ): Flow<DownloadProgress> =
        channelFlow {
            val request = Request
                .Builder()
                .url(url)
                .tag<ProgressListener>(
                    tag = object : ProgressListener {
                        override fun update(
                            bytesRead: Long,
                            contentLength: Long,
                            done: Boolean,
                        ) {
                            if (done) return

                            val progress = if (contentLength != -1L) {
                                (bytesRead * 100) / contentLength.toFloat()
                            } else {
                                -1f
                            }

                            try {
                                trySend(
                                    DownloadProgress(
                                        bytesDownloaded = bytesRead,
                                        totalBytes = contentLength,
                                        progress = progress,
                                        isComplete = false,
                                    ),
                                )
                            } catch (_: CancellationException) {
                                // Flow collector might be closed, ignore
                            } catch (e: Throwable) {
                                // Log the error but don't crash the downloader
                                e.printStackTrace()
                                errorLog(e)
                            }
                        }
                    }
                ).build()

            val call = client.newCall(request)
            val callCanceller = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }

            val partialFile = File(destinationFile.parentFile, "${destinationFile.name}.${UUID.randomUUID()}.part")
            try {
                call.execute().use { res ->
                    if (!res.isSuccessful) {
                        throw IOException("Failed to download file: ${res.code}")
                    }

                    destinationFile.parentFile?.mkdirs()
                    res.body.source().saveTo(partialFile)
                }

                currentCoroutineContext().ensureActive()
                val size = partialFile.length()
                if (!partialFile.renameTo(destinationFile)) {
                    throw IOException("Failed to move the downloaded file to ${destinationFile.path}")
                }

                send(
                    DownloadProgress(
                        bytesDownloaded = size,
                        totalBytes = size,
                        progress = 100f,
                        isComplete = true,
                    ),
                )
            } catch (e: Throwable) {
                currentCoroutineContext().ensureActive()
                throw e
            } finally {
                partialFile.delete()
                callCanceller.cancel()
            }
        }.flowOn(appDispatchers.io)

    private fun BufferedSource.saveTo(file: File) {
        file.outputStream().sink().buffer().use { sink ->
            sink.writeAll(this)
            sink.flush()
        }
    }
}
