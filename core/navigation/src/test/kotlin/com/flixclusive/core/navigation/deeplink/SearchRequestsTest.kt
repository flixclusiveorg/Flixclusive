package com.flixclusive.core.navigation.deeplink

import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isNull

class SearchRequestsTest {
    private val searchRequests = SearchRequests()

    @Test
    fun `a request should stay until it is consumed`() {
        expectThat(searchRequests.query.value).isNull()

        searchRequests.request("first")
        expectThat(searchRequests.query.value).isEqualTo("first")

        searchRequests.consume()
        expectThat(searchRequests.query.value).isNull()
    }

    @Test
    fun `a newer request should replace a waiting one`() {
        searchRequests.request("first")
        searchRequests.request("second")

        expectThat(searchRequests.query.value).isEqualTo("second")
    }

    @Test
    fun `the same query should be accepted again once consumed`() {
        searchRequests.request("first")
        searchRequests.consume()
        searchRequests.request("first")

        expectThat(searchRequests.query.value).isEqualTo("first")
    }
}
