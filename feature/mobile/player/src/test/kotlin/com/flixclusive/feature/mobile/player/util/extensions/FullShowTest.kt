package com.flixclusive.feature.mobile.player.util.extensions

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Season
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import strikt.assertions.isNull
import strikt.assertions.isSameInstanceAs

class FullShowTest {
    private val released = Season.Partial(id = "s1", number = 1, isReleased = true, episodeCount = 1)
    private val unreleased = Season.Partial(id = "s2", number = 2, isReleased = false, episodeCount = 1)
    private val show = show()
    private val partial = PartialMedia(
        type = MediaType.SHOW,
        id = "show-1",
        title = "Show",
        providerId = "provider-1",
        posterImage = null,
    )

    @Test
    fun `only released seasons of a full show should be available`() {
        expectThat(show.releasedSeasons()).containsExactly(released)
        expectThat(partial.releasedSeasons()).isEmpty()
        expectThat((null as MediaMetadata?).releasedSeasons()).isEmpty()
    }

    @Test
    fun `the show should load once loading is possible`() = runTest {
        val canLoad = MutableStateFlow(false)
        var requests = 0
        val result = async {
            awaitFullShow(partial, canLoad) {
                requests++
                show
            }
        }
        advanceUntilIdle()
        expectThat(requests).isEqualTo(0)
        expectThat(result.isCompleted).isFalse()

        canLoad.value = true
        advanceUntilIdle()

        expectThat(requests).isEqualTo(1)
        expectThat(result.await()).isSameInstanceAs(show)
    }

    @Test
    fun `a failed load should stop after a few tries and start again after reconnecting`() = runTest {
        val canLoad = MutableStateFlow(true)
        var requests = 0
        var response: MediaMetadata? = null
        val result = async {
            awaitFullShow(partial, canLoad) {
                requests++
                response
            }
        }
        advanceUntilIdle()
        expectThat(requests).isEqualTo(3)
        expectThat(result.isCompleted).isFalse()

        response = show
        canLoad.value = false
        advanceUntilIdle()
        canLoad.value = true
        advanceUntilIdle()

        expectThat(requests).isEqualTo(4)
        expectThat(result.await()).isSameInstanceAs(show)
    }

    @Test
    fun `a show with another identity should be ignored`() = runTest {
        expectThat(awaitFullShow(partial, flowOf(true)) { show }).isSameInstanceAs(show)

        expectThat(awaitFullShow(partial, flowOf(true)) { show(providerId = "provider-2") }).isNull()
        expectThat(awaitFullShow(partial, flowOf(true)) { show(id = "show-2") }).isNull()
        expectThat(awaitFullShow(partial, flowOf(true)) { partial }).isNull()
    }

    private fun show(id: String = "show-1", providerId: String = "provider-1") = Show(
        id = id,
        title = "Show",
        providerId = providerId,
        posterImage = null,
        seasons = listOf(released, unreleased),
        totalEpisodes = 2,
        totalSeasons = 2,
    )
}
