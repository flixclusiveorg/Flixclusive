package com.flixclusive.feature.mobile.media.util

internal fun resolveInitialSeason(
    requested: Int?,
    watched: Int?,
    available: List<Int>,
): Int = requested?.takeIf { it in available } ?: watched ?: 1
