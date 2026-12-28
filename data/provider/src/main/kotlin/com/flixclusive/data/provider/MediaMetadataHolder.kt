package com.flixclusive.data.provider

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.MediaType
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration

@Singleton
class MediaMetadataHolder internal constructor(
    private val currentTimeMs: () -> Long,
) {
    @Inject
    constructor() : this(currentTimeMs = System::currentTimeMillis)

    private val entries = object : LinkedHashMap<Key, Entry>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Key, Entry>): Boolean = size > MAX_ENTRIES
    }

    fun put(ownerId: String, media: MediaMetadata) {
        if (media is PartialMedia) return

        synchronized(entries) {
            entries[media.toKey(ownerId)] = Entry(media = media, heldAtMs = currentTimeMs())
        }
    }

    fun get(
        ownerId: String,
        media: MediaMetadata,
        maxAge: Duration = Duration.INFINITE,
    ): MediaMetadata? {
        val entry = synchronized(entries) { entries[media.toKey(ownerId)] } ?: return null
        if (maxAge.isInfinite()) return entry.media

        val ageMs = currentTimeMs() - entry.heldAtMs
        return entry.media.takeIf { ageMs in 0..maxAge.inWholeMilliseconds }
    }

    fun removeProvider(providerId: String) {
        synchronized(entries) {
            entries.keys.removeAll { it.providerId == providerId }
        }
    }

    fun clear() {
        synchronized(entries) { entries.clear() }
    }

    private fun MediaMetadata.toKey(ownerId: String) = Key(
        ownerId = ownerId,
        providerId = providerId,
        mediaId = id,
        type = type,
    )

    private data class Key(
        val ownerId: String,
        val providerId: String,
        val mediaId: String,
        val type: MediaType,
    )

    private class Entry(
        val media: MediaMetadata,
        val heldAtMs: Long,
    )

    internal companion object {
        const val MAX_ENTRIES = 10
    }
}
