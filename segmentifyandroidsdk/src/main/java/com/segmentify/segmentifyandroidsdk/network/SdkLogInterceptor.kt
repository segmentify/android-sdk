package com.segmentify.segmentifyandroidsdk.network

import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor

/**
 * Logs a request only while [isVisible] says so. Both flags are asked for
 * every request, so SegmentifyManager.logStatus takes effect at once.
 *
 * Without [includeBodies] only the request line and the response status are
 * logged: bodies carry the user's e-mail, phone and ids (SFY-28793).
 */
internal class SdkLogInterceptor(
    private val isVisible: () -> Boolean,
    private val includeBodies: () -> Boolean = { false },
    logger: HttpLoggingInterceptor.Logger = HttpLoggingInterceptor.Logger.DEFAULT
) : Interceptor {

    private val basic = HttpLoggingInterceptor(logger).apply { level = HttpLoggingInterceptor.Level.BASIC }
    private val withBodies = HttpLoggingInterceptor(logger).apply { level = HttpLoggingInterceptor.Level.BODY }

    override fun intercept(chain: Interceptor.Chain): Response {
        return when {
            !isVisible() -> chain.proceed(chain.request())
            includeBodies() -> withBodies.intercept(chain)
            else -> basic.intercept(chain)
        }
    }
}
