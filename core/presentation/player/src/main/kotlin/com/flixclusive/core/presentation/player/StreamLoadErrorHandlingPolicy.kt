package com.flixclusive.core.presentation.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

@OptIn(UnstableApi::class)
internal class StreamLoadErrorHandlingPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val error = loadErrorInfo.exception
        val isRetriedByHttpClient = error is HttpDataSource.HttpDataSourceException &&
            error !is HttpDataSource.InvalidResponseCodeException &&
            error.type == HttpDataSource.HttpDataSourceException.TYPE_OPEN

        return if (isRetriedByHttpClient) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
    }
}
