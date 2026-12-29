package com.flixclusive.feature.mobile.player.util.extensions

import com.flixclusive.model.media.common.tv.Episode

internal fun Episode.isSameEpisode(other: Episode): Boolean = season == other.season && number == other.number
