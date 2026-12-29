package com.flixclusive.core.network.download.impl

import com.flixclusive.core.network.download.DownloadProgress
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.core.util.log.LogRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isA
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isNotNull
import strikt.assertions.isTrue
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

class CoroutineDownloaderImplTest {
    @get:Rule
    val logRule = LogRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val callFailed = CompletableDeferred<IOException>()
    private val downloader = CoroutineDownloaderImpl(
        client = OkHttpClient
            .Builder()
            .eventListener(
                object : EventListener() {
                    override fun callFailed(call: Call, ioe: IOException) {
                        callFailed.complete(ioe)
                    }
                }
            ).build(),
        appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(Dispatchers.IO),
    )

    private val destination by lazy { File(folder.root, "Provider.flx") }

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `cancelling stops the transfer and leaves no file behind`() =
        runBlocking<Unit> {
            server.enqueue(slowResponse())

            startSlowDownload { job ->
                withTimeout(3.seconds) { job.cancelAndJoin() }
                withTimeout(3.seconds) { callFailed.await() }
            }

            expectThat(filesInFolder()).isEmpty()
        }

    @Test
    fun `cancelling does not touch the file of a finished retry`() =
        runBlocking<Unit> {
            server.enqueue(slowResponse())
            server.enqueue(MockResponse().setBody("retry"))

            startSlowDownload { job ->
                downloader.download(url(), destination).toList()
                expectThat(destination.readText()).isEqualTo("retry")

                withTimeout(3.seconds) { job.cancelAndJoin() }
            }

            expectThat(filesInFolder()).containsExactly("Provider.flx")
            expectThat(destination.readText()).isEqualTo("retry")
        }

    @Test
    fun `completion is reported once the whole file is in place`() =
        runBlocking<Unit> {
            val content = "a".repeat(917_999)
            server.enqueue(MockResponse().setBody(content))
            var lengthOnComplete = 0L

            val events = downloader
                .download(url(), destination)
                .onEach { if (it.isComplete) lengthOnComplete = destination.length() }
                .toList()

            expectThat(events.last()).isEqualTo(
                DownloadProgress(
                    bytesDownloaded = 917_999L,
                    totalBytes = 917_999L,
                    progress = 100f,
                    isComplete = true,
                )
            )
            expectThat(events.count { it.isComplete }).isEqualTo(1)
            expectThat(lengthOnComplete).isEqualTo(917_999L)
            expectThat(filesInFolder()).containsExactly("Provider.flx")
        }

    @Test
    fun `a finished download replaces an existing file`() =
        runBlocking<Unit> {
            destination.writeText("old")
            server.enqueue(MockResponse().setBody("new"))

            downloader.download(url(), destination).toList()

            expectThat(destination.readText()).isEqualTo("new")
        }

    @Test
    fun `an http error fails and leaves no file`() =
        runBlocking<Unit> {
            server.enqueue(MockResponse().setResponseCode(500))

            val error = runCatching { downloader.download(url(), destination).toList() }.exceptionOrNull()

            expectThat(error).isNotNull().isA<IOException>()
            expectThat(filesInFolder()).isEmpty()
        }

    @Test
    fun `a dropped connection fails and leaves no partial file`() =
        runBlocking<Unit> {
            server.enqueue(
                MockResponse()
                    .setBody("a".repeat(100_000))
                    .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
            )

            val error = runCatching { downloader.download(url(), destination).toList() }.exceptionOrNull()

            expectThat(error).isNotNull().isA<IOException>()
            expectThat(filesInFolder()).isEmpty()
        }

    private suspend fun startSlowDownload(block: suspend (Job) -> Unit) =
        supervisorScope {
            val started = CompletableDeferred<Unit>()
            val job = launch {
                downloader.download(url(), destination).collect { started.complete(Unit) }
            }
            withTimeout(5.seconds) { started.await() }
            expectThat(job.isActive).isTrue()
            block(job)
        }

    private fun slowResponse() =
        MockResponse()
            .setBody(Buffer().write(ByteArray(100_000)))
            .throttleBody(20_000, 2, TimeUnit.SECONDS)

    private fun url() = server.url("/Provider.flx").toString()

    private fun filesInFolder(): List<String> {
        val names = folder.root.list()
        return names.orEmpty().toList()
    }
}
