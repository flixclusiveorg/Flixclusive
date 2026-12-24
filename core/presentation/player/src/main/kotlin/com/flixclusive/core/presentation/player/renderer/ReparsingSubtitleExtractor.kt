package com.flixclusive.core.presentation.player.renderer

import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.text.SubtitleExtractor

// SubtitleExtractor parses only once, but reselecting a subtitle needs its cues again.
@UnstableApi
internal class ReparsingSubtitleExtractor(
    private val createExtractor: () -> SubtitleExtractor,
) : Extractor {
    private lateinit var output: ExtractorOutput
    private var extractor = createExtractor()

    override fun sniff(input: ExtractorInput): Boolean = extractor.sniff(input)

    override fun init(output: ExtractorOutput) {
        this.output = output
        extractor.init(output)
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int = extractor.read(input, seekPosition)

    override fun seek(position: Long, timeUs: Long) {
        extractor.release()
        extractor = createExtractor().also {
            it.init(output)
            it.seek(position, timeUs)
        }
    }

    override fun release() = extractor.release()
}
