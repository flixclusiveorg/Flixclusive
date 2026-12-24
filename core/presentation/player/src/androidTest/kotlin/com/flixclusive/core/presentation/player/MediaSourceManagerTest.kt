package com.flixclusive.core.presentation.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.flixclusive.core.presentation.player.extractor.MkvLayout
import com.flixclusive.core.presentation.player.extractor.SyntheticMkv
import com.flixclusive.core.presentation.player.model.CueWithTiming
import com.flixclusive.core.presentation.player.model.track.PlayerServer
import com.flixclusive.core.presentation.player.model.track.PlayerSubtitle
import com.flixclusive.core.presentation.player.model.track.TrackSource
import com.flixclusive.core.presentation.player.renderer.CustomSubtitleParserFactory
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isTrue
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MediaSourceManagerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val server = MockWebServer()
    private val requestedSubtitles = CopyOnWriteArrayList<String>()
    private val ready = CountDownLatch(1)
    private val cues = RecordedCues()

    @Volatile
    private var shownCue: String? = null
    private lateinit var player: ExoPlayer

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path == "/video.wav") return MockResponse().setBody(Buffer().write(silentWav(seconds = 10)))

                if (path == "/video.mkv") {
                    return MockResponse().setBody(
                        Buffer().write(SyntheticMkv.create(MkvLayout.LINKED_CUES, seconds = 60))
                    )
                }

                requestedSubtitles += path
                return MockResponse().setBody("WEBVTT\n\n00:00.000 --> 00:10.000\n$path\n")
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        onMain { player.release() }
        server.shutdown()
    }

    @Test
    fun onlyTheSelectedSubtitleIsLoaded() {
        prepare()

        expectThat(ready.await(10, TimeUnit.SECONDS)).isTrue()
        expectThat(requestedSubtitles).isEmpty()

        select(1)

        awaitCues("/1.vtt")
        expectThat(requestedSubtitles).containsExactly("/1.vtt")
    }

    @Test
    fun cuesAreProvidedAgainWhenASubtitleIsReselected() {
        prepare()
        expectThat(ready.await(10, TimeUnit.SECONDS)).isTrue()

        select(1)
        awaitCues("/1.vtt")
        select(2)
        awaitCues("/2.vtt")
        select(1)
        awaitCues("/1.vtt")
    }

    @Test
    fun mkvWithLinkedCuesSeeksToTheRequestedPosition() {
        prepare(video = "/video.mkv")
        expectThat(ready.await(10, TimeUnit.SECONDS)).isTrue()

        var isSeekable = false
        var position = 0L
        onMain {
            isSeekable = player.isCurrentMediaItemSeekable
            player.seekTo(40_000)
        }
        SystemClock.sleep(1_000)
        onMain { position = player.currentPosition }

        expectThat(isSeekable).isTrue()
        expectThat(position).isEqualTo(40_000)
    }

    private fun prepare(video: String = "/video.wav") = onMain {
        player = ExoPlayer.Builder(instrumentation.targetContext).build()
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        player.addListener(
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) ready.countDown()
                }

                override fun onCues(cueGroup: CueGroup) {
                    shownCue = cueGroup.cues
                        .firstOrNull()
                        ?.text
                        ?.toString()
                }
            }
        )
        player.setMediaSource(
            MediaSourceManager(HttpDataSources(), CustomSubtitleParserFactory(cues)).createMediaSource(
                server = PlayerServer(
                    label = "Video",
                    url = server.url(video).toString(),
                    headers = null,
                    source = TrackSource.REMOTE,
                    isDead = false,
                ),
                subtitles = List(3) {
                    PlayerSubtitle(
                        label = "Subtitle $it",
                        url = server.url("/$it.vtt").toString(),
                        source = TrackSource.REMOTE,
                        isDead = false,
                    )
                },
            )
        )
        player.prepare()
    }

    private fun select(index: Int) = onMain {
        cues.clearCues()
        val subtitles = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(subtitles[index].mediaTrackGroup, 0))
            .build()
    }

    private fun awaitCues(text: String) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline && (shownCue != text || cues.provided != listOf(text))) {
            SystemClock.sleep(50)
        }

        expectThat(shownCue).isEqualTo(text)
        expectThat(cues.provided.toList()).containsExactly(text)
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun silentWav(seconds: Int): ByteArray {
        val sampleRate = 8_000
        val dataSize = sampleRate * 2 * seconds
        return ByteBuffer
            .allocate(44 + dataSize)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray())
            .putInt(36 + dataSize)
            .put("WAVEfmt ".toByteArray())
            .putInt(16)
            .putShort(1)
            .putShort(1)
            .putInt(sampleRate)
            .putInt(sampleRate * 2)
            .putShort(2)
            .putShort(16)
            .put("data".toByteArray())
            .putInt(dataSize)
            .array()
    }

    private class HttpDataSources : AppDataSourceFactory {
        override val remote: DataSource.Factory = OkHttpDataSource.Factory(OkHttpClient())
        override val local = remote

        override fun setRequestProperties(properties: Map<String, String>) = Unit
    }

    private class RecordedCues : CuesProvider {
        val provided = CopyOnWriteArrayList<String>()

        override fun addCue(cue: CueWithTiming) {
            provided += cue.cue
        }

        override fun clearCues() = provided.clear()
    }
}
