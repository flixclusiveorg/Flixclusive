package com.flixclusive.core.presentation.player.extractor

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import strikt.assertions.isTrue

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class StreamExtractorsFactoryTest {
    @Test
    fun directCuesAreSeekable() = expectSeekable(MkvLayout.DIRECT_CUES)

    @Test
    fun linkedCuesAreSeekable() = expectSeekable(MkvLayout.LINKED_CUES)

    @Test
    fun twiceLinkedCuesAreSeekable() = expectSeekable(MkvLayout.TWICE_LINKED_CUES)

    @Test
    fun missingCuesStillPlay() = expectPlayableOnly(MkvLayout.NO_CUES)

    @Test
    fun linkWithoutCuesStillPlays() = expectPlayableOnly(MkvLayout.LINKED_WITHOUT_CUES)

    @Test
    fun loopedLinksStillPlay() = expectPlayableOnly(MkvLayout.LINKED_IN_A_LOOP)

    @Test
    fun linkPastTheEndStillPlays() = expectPlayableOnly(MkvLayout.LINKED_PAST_THE_END)

    @Test
    fun linkToGarbageStillPlays() = expectPlayableOnly(MkvLayout.LINKED_TO_GARBAGE)

    private fun expectSeekable(layout: MkvLayout) {
        val extraction = Extraction(SyntheticMkv.create(layout, SECONDS))

        expectThat(extraction.readAll()).isEqualTo(ALL_SAMPLES)
        expectThat(extraction.seekMap.isSeekable).isTrue()
        expectThat(extraction.seekTo(40_000_000L)).isEqualTo(ALL_SAMPLES.filter { it >= 40_000_000L })
    }

    private fun expectPlayableOnly(layout: MkvLayout) {
        val extraction = Extraction(SyntheticMkv.create(layout, SECONDS))

        expectThat(extraction.readAll()).isEqualTo(ALL_SAMPLES)
        expectThat(extraction.seekMap.isSeekable).isFalse()
    }

    private class Extraction(
        private val file: ByteArray,
    ) : ExtractorOutput {
        private val samples = mutableListOf<Long>()
        private val extractor: Extractor = StreamExtractorsFactory()
            .createExtractors(Uri.EMPTY, emptyMap())
            .first { runCatching { it.sniff(inputAt(0)) }.getOrDefault(false) }
        lateinit var seekMap: SeekMap

        init {
            extractor.init(this)
        }

        fun readAll(from: Long = 0): List<Long> {
            samples.clear()
            val next = PositionHolder()
            var input = inputAt(from)
            var jumps = 0
            while (true) {
                when (extractor.read(input, next)) {
                    Extractor.RESULT_END_OF_INPUT -> return samples.toList()
                    Extractor.RESULT_SEEK -> {
                        check(++jumps < 50) { "Too many jumps" }
                        input = inputAt(next.position)
                    }
                }
            }
        }

        fun seekTo(timeUs: Long): List<Long> {
            val position = seekMap.getSeekPoints(timeUs).first.position
            extractor.seek(position, timeUs)
            return readAll(position)
        }

        private fun inputAt(position: Long): DefaultExtractorInput {
            check(position <= file.size) { "Position out of range" }
            var at = position.toInt()
            val reader = DataReader { buffer, offset, length ->
                val count = minOf(length, file.size - at)
                if (count == 0) {
                    C.RESULT_END_OF_INPUT
                } else {
                    file.copyInto(buffer, offset, at, at + count)
                    at += count
                    count
                }
            }
            return DefaultExtractorInput(reader, position, file.size.toLong())
        }

        override fun track(id: Int, type: Int): TrackOutput =
            object : ForwardingTrackOutput(DiscardingTrackOutput()) {
                override fun sampleMetadata(
                    timeUs: Long,
                    flags: Int,
                    size: Int,
                    offset: Int,
                    cryptoData: TrackOutput.CryptoData?,
                ) {
                    samples += timeUs
                }
            }

        override fun endTracks() = Unit

        override fun seekMap(seekMap: SeekMap) {
            this.seekMap = seekMap
        }
    }

    private companion object {
        const val SECONDS = 60
        val ALL_SAMPLES = List(SECONDS * 10) { it * 100_000L }
    }
}
