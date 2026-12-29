package com.flixclusive.domain.provider.util

internal fun <T> List<T>.sortedByCrossMatchOrder(
    order: List<String>,
    idOf: (T) -> String,
): List<T> {
    val positions = order.withIndex().associate { (index, id) -> id to index }
    return sortedBy { positions[idOf(it)] ?: Int.MAX_VALUE }
}

internal fun mergeCrossMatchOrder(
    saved: List<String>,
    visible: List<String>,
): List<String> {
    val visibleIds = visible.toSet()
    val next = visible.iterator()
    return (saved + visible).distinct().map { if (it in visibleIds) next.next() else it }
}
