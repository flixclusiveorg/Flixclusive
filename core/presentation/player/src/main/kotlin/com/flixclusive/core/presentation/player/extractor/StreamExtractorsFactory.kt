package com.flixclusive.core.presentation.player.extractor

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ForwardingExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor

@OptIn(UnstableApi::class)
internal class StreamExtractorsFactory : ForwardingExtractorsFactory(DefaultExtractorsFactory()) {
    override fun createExtractors(): Array<Extractor> = super.createExtractors().withLinkedCues()

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
    ): Array<Extractor> = super.createExtractors(uri, responseHeaders).withLinkedCues()

    private fun Array<Extractor>.withLinkedCues(): Array<Extractor> =
        map { if (it is MatroskaExtractor) LinkedCuesMatroskaExtractor() else it }.toTypedArray()
}
