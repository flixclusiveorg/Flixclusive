package com.flixclusive.core.presentation.player.extractor

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.ForwardingExtractorInput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import java.nio.ByteBuffer

private const val ID_SEEK_HEAD = 0x114D9B74
private const val ID_SEEK_ID = 0x53AB
private const val ID_CLUSTER = 0x1F43B675
private const val ID_CUES = 0x1C53BB6B
private const val MAX_LINKS = 10

@OptIn(UnstableApi::class)
internal class LinkedCuesMatroskaExtractor private constructor(
    private val matroska: LinkFollowingExtractor,
) : ForwardingExtractor(matroska) {
    private var playbackPosition = C.INDEX_UNSET.toLong()
    private var isAtLink = false

    constructor() : this(LinkFollowingExtractor())

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (isAtLink) {
            isAtLink = false
            if (!input.startsWithSeekHead()) return resumeWithoutCues(seekPosition)
        }

        val result = super.read(input, seekPosition)
        if (result == Extractor.RESULT_END_OF_INPUT && matroska.isFollowingLink) {
            return resumeWithoutCues(seekPosition)
        }
        if (result != Extractor.RESULT_SEEK) return result

        val hasPlaybackPosition = playbackPosition != C.INDEX_UNSET.toLong()
        if (matroska.isResolved && hasPlaybackPosition) {
            seekPosition.position = playbackPosition
            playbackPosition = C.INDEX_UNSET.toLong()
        } else if (matroska.isFollowingLink) {
            if (!hasPlaybackPosition) playbackPosition = input.position
            if (input.length in 0..seekPosition.position) return resumeWithoutCues(seekPosition)
            isAtLink = true
        }
        return result
    }

    override fun seek(position: Long, timeUs: Long) {
        super.seek(position, timeUs)
        isAtLink = false
        if (!matroska.isResolved) {
            playbackPosition = C.INDEX_UNSET.toLong()
        }
    }

    private fun ExtractorInput.startsWithSeekHead(): Boolean {
        val id = ByteArray(Int.SIZE_BYTES)
        val hasId = peekFully(id, 0, id.size, true)
        resetPeekPosition()
        return hasId && ByteBuffer.wrap(id).getInt() == ID_SEEK_HEAD
    }

    private fun resumeWithoutCues(seekPosition: PositionHolder): Int {
        matroska.resolveWithoutCues()
        matroska.seek(playbackPosition, 0)
        seekPosition.position = playbackPosition
        return Extractor.RESULT_SEEK
    }
}

@OptIn(UnstableApi::class)
private class LinkFollowingExtractor : MatroskaExtractor(DefaultSubtitleParserFactory()) {
    var isResolved = false
        private set
    var isFollowingLink = false
        private set
    private var hasCues = false
    private var hasLink = false
    private var linksFollowed = 0

    override fun seek(position: Long, timeUs: Long) {
        super.seek(position, timeUs)
        isFollowingLink = false
        hasCues = false
        hasLink = false
        linksFollowed = 0
    }

    override fun startMasterElement(id: Int, contentPosition: Long, contentSize: Long) {
        when {
            isResolved -> Unit
            id == ID_SEEK_HEAD && isFollowingLink -> hasLink = false
            id == ID_CLUSTER && isFollowingLink -> return resolveWithoutCues()
            id == ID_CLUSTER && hasCues -> Unit
            id == ID_CLUSTER && hasLink -> isFollowingLink = true
            id == ID_CLUSTER -> isResolved = true
        }
        super.startMasterElement(id, contentPosition, contentSize)
    }

    override fun endMasterElement(id: Int) {
        super.endMasterElement(id)
        when {
            id == ID_CUES -> {
                isResolved = true
                isFollowingLink = false
            }

            id == ID_SEEK_HEAD && isFollowingLink -> followNextLink()
        }
    }

    override fun binaryElement(id: Int, contentSize: Int, input: ExtractorInput) {
        val isLinkCandidate = id == ID_SEEK_ID && contentSize == Int.SIZE_BYTES && !isResolved && !hasCues
        super.binaryElement(id, contentSize, if (isLinkCandidate) LinkAsCuesInput(input) else input)
    }

    fun resolveWithoutCues() = endMasterElement(ID_CUES)

    private fun followNextLink() {
        linksFollowed++
        if (!hasCues && (!hasLink || linksFollowed >= MAX_LINKS)) return resolveWithoutCues()

        isFollowingLink = !hasCues
        super.startMasterElement(ID_CLUSTER, 0, 0)
    }

    private inner class LinkAsCuesInput(
        input: ExtractorInput,
    ) : ForwardingExtractorInput(input) {
        override fun readFully(target: ByteArray, offset: Int, length: Int) {
            super.readFully(target, offset, length)
            val id = ByteBuffer.wrap(target, offset, length)
            when (id.getInt(offset)) {
                ID_CUES -> hasCues = true

                ID_SEEK_HEAD -> {
                    hasLink = true
                    id.putInt(offset, ID_CUES)
                }
            }
        }
    }
}
