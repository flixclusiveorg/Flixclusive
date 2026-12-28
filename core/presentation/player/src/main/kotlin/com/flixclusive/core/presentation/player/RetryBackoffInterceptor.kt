package com.flixclusive.core.presentation.player

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

private const val MAX_RETRIES = 2
private const val INITIAL_BACKOFF_MS = 1_000L

internal class RetryBackoffInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var retries = 0

        while (true) {
            try {
                return chain.proceed(chain.request())
            } catch (e: IOException) {
                if (retries == MAX_RETRIES || chain.call().isCanceled()) throw e

                Thread.sleep(INITIAL_BACKOFF_MS shl retries)
                if (chain.call().isCanceled()) throw e

                retries++
            }
        }
    }
}
