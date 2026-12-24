package com.flixclusive.core.presentation.player.extractor

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

internal enum class MkvLayout {
    DIRECT_CUES,
    LINKED_CUES,
    TWICE_LINKED_CUES,
    LINKED_WITHOUT_CUES,
    LINKED_IN_A_LOOP,
    LINKED_PAST_THE_END,
    LINKED_TO_GARBAGE,
    NO_CUES,
}

internal object SyntheticMkv {
    private const val EBML = 0x1A45DFA3L
    private const val SEGMENT = 0x18538067L
    private const val SEEK_HEAD = 0x114D9B74L
    private const val INFO = 0x1549A966L
    private const val TRACKS = 0x1654AE6BL
    private const val CLUSTER = 0x1F43B675L
    private const val CUES = 0x1C53BB6BL
    private const val SAMPLE_RATE = 8_000
    private const val BLOCK_MS = 100

    fun create(layout: MkvLayout, seconds: Int): ByteArray {
        val info = element(INFO, uint(0x2AD7B1, 1_000_000), float(0x4489, seconds * 1_000.0))
        val tracks = element(TRACKS, audioTrack())
        val clusters = List(seconds) { cluster(it) }

        val infoAt = seekHead(INFO to 0, TRACKS to 0, CUES to 0).size.toLong()
        val tracksAt = infoAt + info.size
        val clustersAt = clusters.runningFold(tracksAt + tracks.size) { at, cluster -> at + cluster.size }
        val cuesAt = clustersAt.last()
        val cues = cues(clustersAt.dropLast(1))
        val secondAt = cuesAt + cues.size
        val thirdAt = secondAt + seekHead(CUES to 0).size

        val link = when (layout) {
            MkvLayout.DIRECT_CUES -> CUES to cuesAt
            MkvLayout.NO_CUES -> TRACKS to tracksAt
            MkvLayout.LINKED_PAST_THE_END -> SEEK_HEAD to thirdAt * 2
            MkvLayout.LINKED_TO_GARBAGE -> SEEK_HEAD to clustersAt[1] + 100
            else -> SEEK_HEAD to secondAt
        }
        val trailing = when (layout) {
            MkvLayout.LINKED_CUES -> arrayOf(seekHead(CUES to cuesAt))
            MkvLayout.TWICE_LINKED_CUES -> arrayOf(seekHead(SEEK_HEAD to thirdAt), seekHead(CUES to cuesAt))
            MkvLayout.LINKED_WITHOUT_CUES -> arrayOf(seekHead(INFO to infoAt))
            MkvLayout.LINKED_IN_A_LOOP -> arrayOf(seekHead(SEEK_HEAD to secondAt))
            else -> emptyArray()
        }

        val header = element(EBML, uint(0x42F7, 1), string(0x4282, "matroska"), uint(0x4285, 2))
        val firstSeekHead = seekHead(INFO to infoAt, TRACKS to tracksAt, link)
        return header + element(SEGMENT, firstSeekHead, info, tracks, *clusters.toTypedArray(), cues, *trailing)
    }

    private fun audioTrack() = element(
        0xAE,
        uint(0xD7, 1),
        uint(0x73C5, 1),
        uint(0x83, 2),
        string(0x86, "A_PCM/INT/LIT"),
        element(0xE1, float(0xB5, SAMPLE_RATE.toDouble()), uint(0x9F, 1), uint(0x6264, 16)),
    )

    private fun cluster(second: Int): ByteArray {
        val blocks = List(1_000 / BLOCK_MS) { index ->
            val header = ByteBuffer
                .allocate(4)
                .put(0x81.toByte())
                .putShort((index * BLOCK_MS).toShort())
                .put(0x80.toByte())
                .array()
            element(0xA3, header, ByteArray(SAMPLE_RATE * 2 * BLOCK_MS / 1_000))
        }
        return element(CLUSTER, uint(0xE7, second * 1_000L), *blocks.toTypedArray())
    }

    private fun cues(clustersAt: List<Long>) = element(
        CUES,
        *clustersAt
            .mapIndexed { second, at ->
                element(0xBB, uint(0xB3, second * 1_000L), element(0xB7, uint(0xF7, 1), uint(0xF1, at)))
            }.toTypedArray(),
    )

    private fun seekHead(vararg entries: Pair<Long, Long>) = element(
        SEEK_HEAD,
        *entries
            .map { (id, at) -> element(0x4DBB, element(0x53AB, idBytes(id)), uint(0x53AC, at)) }
            .toTypedArray(),
    )

    private fun uint(id: Long, value: Long) = element(id, long(value))

    private fun float(id: Long, value: Double) = element(id, long(value.toRawBits()))

    private fun string(id: Long, value: String) = element(id, value.toByteArray())

    private fun element(id: Long, vararg content: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        output.write(idBytes(id))
        output.write(long(content.sumOf { it.size.toLong() } or (1L shl 56)))
        content.forEach(output::write)
        return output.toByteArray()
    }

    private fun idBytes(id: Long) = long(id).dropWhile { it == 0.toByte() }.toByteArray()

    private fun long(value: Long) = ByteBuffer.allocate(Long.SIZE_BYTES).putLong(value).array()
}
