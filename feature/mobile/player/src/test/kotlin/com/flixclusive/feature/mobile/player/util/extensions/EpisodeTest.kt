package com.flixclusive.feature.mobile.player.util.extensions

import com.flixclusive.model.media.common.tv.Episode
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isFalse
import strikt.assertions.isTrue

class EpisodeTest {
    private val listed = Episode(id = "e2", title = "Second", season = 1, number = 2, isReleased = true)

    @Test
    fun `an episode without its id or details should still match`() {
        val playing = Episode(id = "", season = 1, number = 2, isReleased = true)

        expectThat(playing.isSameEpisode(listed)).isTrue()
    }

    @Test
    fun `another number or season should not match`() {
        expectThat(listed.copy(number = 3).isSameEpisode(listed)).isFalse()
        expectThat(listed.copy(season = 2).isSameEpisode(listed)).isFalse()
    }
}
