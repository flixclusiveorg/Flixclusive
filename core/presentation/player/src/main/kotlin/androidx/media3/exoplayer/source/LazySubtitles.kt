package androidx.media3.exoplayer.source

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.SubtitleExtractor

// Lives in Media3's package because enableLazyLoadingWithSingleTrack is package-private.
@OptIn(UnstableApi::class)
internal fun ProgressiveMediaSource.Factory.loadWhenSelected(format: Format): ProgressiveMediaSource.Factory =
    enableLazyLoadingWithSingleTrack(SubtitleExtractor.TRACK_ID, format)
