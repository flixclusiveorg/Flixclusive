package com.flixclusive.domain.provider.util

import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class CrossMatchOrderTest {
    @Test
    fun `sort should keep install order when nothing is saved`() {
        expectThat(sort(listOf("a", "b", "c"), emptyList())).isEqualTo(listOf("a", "b", "c"))
    }

    @Test
    fun `sort should follow the saved order`() {
        expectThat(sort(listOf("a", "b", "c"), listOf("c", "a", "b"))).isEqualTo(listOf("c", "a", "b"))
    }

    @Test
    fun `sort should put unsorted providers last in install order`() {
        expectThat(sort(listOf("a", "b", "c", "d"), listOf("d", "b"))).isEqualTo(listOf("d", "b", "a", "c"))
    }

    @Test
    fun `sort should ignore ids that are not installed`() {
        expectThat(sort(listOf("a", "b"), listOf("x", "b", "a"))).isEqualTo(listOf("b", "a"))
    }

    @Test
    fun `merge should keep hidden ids in their slot`() {
        expectThat(mergeCrossMatchOrder(listOf("a", "x", "b"), listOf("b", "a"))).isEqualTo(listOf("b", "x", "a"))
    }

    @Test
    fun `merge should place new ids where they were dropped`() {
        expectThat(mergeCrossMatchOrder(listOf("a"), listOf("c", "a"))).isEqualTo(listOf("c", "a"))
    }

    @Test
    fun `merge should save the visible order when nothing is saved`() {
        expectThat(mergeCrossMatchOrder(emptyList(), listOf("b", "a"))).isEqualTo(listOf("b", "a"))
    }

    private fun sort(ids: List<String>, order: List<String>) = ids.sortedByCrossMatchOrder(order) { it }
}
