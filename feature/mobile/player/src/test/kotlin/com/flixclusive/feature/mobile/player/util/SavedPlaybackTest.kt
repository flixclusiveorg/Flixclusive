package com.flixclusive.feature.mobile.player.util

import com.flixclusive.core.database.entity.provider.CachedStream
import com.flixclusive.core.navigation.navargs.PlaybackRequest
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

class SavedPlaybackTest {
    private val opened = Episode(id = "s1e1", number = 1, season = 1, isReleased = true)
    private val watched = Episode(id = "s2e1", number = 1, season = 2, isReleased = true)
    private val request = PlaybackRequest.FromProvider(
        media = PartialMedia(
            type = MediaType.SHOW,
            id = "show-1",
            title = "Show",
            providerId = "provider-1",
            posterImage = null,
        ),
        episode = opened,
        preferredStreamUrl = "opened-url",
    )
    private val saved = SavedPlayback(episode = watched, providerId = "provider-2", serverUrl = "watched-url")

    @Test
    fun `a first open should use the request`() {
        expectThat(request.episodeToPlay(null)).isEqualTo(opened)
        expectThat(request.providerToPlay(null)).isEqualTo("provider-1")
        expectThat(request.serverToPlay(null, emptyList())).isEqualTo("opened-url")
    }

    @Test
    fun `a restore should use the saved episode provider and server`() {
        val streams = listOf(stream("other-url"), stream("watched-url"))

        expectThat(request.episodeToPlay(saved)).isEqualTo(watched)
        expectThat(request.providerToPlay(saved)).isEqualTo("provider-2")
        expectThat(request.serverToPlay(saved, streams)).isEqualTo("watched-url")
    }

    @Test
    fun `the requested stream should not be used for a saved playback`() {
        val streams = listOf(stream("opened-url"))

        expectThat(request.serverToPlay(saved.copy(serverUrl = null), streams)).isNull()
    }

    @Test
    fun `a saved server that is gone or no longer valid should not be used`() {
        expectThat(request.serverToPlay(saved, listOf(stream("other-url")))).isNull()
        expectThat(request.serverToPlay(saved, listOf(stream("watched-url", isDead = true)))).isNull()
    }

    @Test
    fun `a restored movie should have no episode`() {
        val movie = request.copy(episode = null)

        expectThat(movie.episodeToPlay(saved.copy(episode = null))).isNull()
    }

    @Test
    fun `a saved playback should survive serialization`() {
        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).writeObject(saved) }.toByteArray()

        expectThat(ObjectInputStream(ByteArrayInputStream(bytes)).readObject()).isEqualTo(saved)
    }

    private fun stream(url: String, isDead: Boolean = false) = CachedStream(
        url = url,
        label = "1080p",
        providerId = "provider-2",
        ownerId = "owner",
        mediaId = "show-1",
        isDead = isDead,
    )
}
