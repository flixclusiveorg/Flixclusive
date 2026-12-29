package com.flixclusive.feature.mobile.search

import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isNull

class SearchProviderSelectionTest {
    @Test
    fun `the selected provider should be kept while it is available`() {
        expectThat(getSearchProviderId("second", setOf("first", "second"))).isEqualTo("second")
    }

    @Test
    fun `the first provider should be used when none is selected or the selected one is gone`() {
        expectThat(getSearchProviderId(selectedId = null, setOf("first", "second"))).isEqualTo("first")
        expectThat(getSearchProviderId("removed", setOf("first", "second"))).isEqualTo("first")
    }

    @Test
    fun `no provider should be used when none is available`() {
        expectThat(getSearchProviderId("removed", emptySet())).isNull()
    }
}
