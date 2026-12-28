package com.flixclusive.feature.mobile.media.util

import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class InitialSeasonTest {
    private val available = listOf(1, 2, 3, 4)

    @Test
    fun `a requested season wins over the watched one`() {
        expectThat(resolveInitialSeason(requested = 3, watched = 2, available = available)).isEqualTo(3)
    }

    @Test
    fun `a requested season the show does not have falls back to the watched one`() {
        expectThat(resolveInitialSeason(requested = 9, watched = 2, available = available)).isEqualTo(2)
    }

    @Test
    fun `a requested season the show does not have falls back to the first one when nothing was watched`() {
        expectThat(resolveInitialSeason(requested = 9, watched = null, available = available)).isEqualTo(1)
    }

    @Test
    fun `specials can be requested when the show has them`() {
        expectThat(resolveInitialSeason(requested = 0, watched = 2, available = listOf(0, 1, 2))).isEqualTo(0)
    }

    @Test
    fun `without a request the watched season is kept even if it is not listed`() {
        expectThat(resolveInitialSeason(requested = null, watched = 7, available = available)).isEqualTo(7)
    }

    @Test
    fun `without a request or watch progress the first season is picked`() {
        expectThat(resolveInitialSeason(requested = null, watched = null, available = listOf(2, 3))).isEqualTo(1)
    }
}
