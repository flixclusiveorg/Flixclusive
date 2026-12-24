package com.flixclusive.core.presentation.player

import com.flixclusive.core.presentation.player.model.CueWithTiming
import io.mockk.mockk
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly

class AppPlayerTest {
    @Test
    fun `addCue should keep the cues in order of time`() {
        val player = AppPlayer(mockk(), mockk(), mockk(), mockk())

        listOf(30L, 40L, 10L, 20L).forEach {
            player.addCue(CueWithTiming(cue = listOf("$it"), startTimeMs = it, durationMs = 5, endTimeMs = it + 5))
        }

        expectThat(player.currentCuesWithTiming.map { it.startTimeMs }).containsExactly(10L, 20L, 30L, 40L)
    }
}
