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

    // setLevel, not `level =`: the app brings its own OkHttp, and OkHttp 3 has
    // no level(Level) setter (scripts/check_okhttp3_compat.sh).
    // The Authorization header (Unifonic authHeader) is never logged.
    private val basic = HttpLoggingInterceptor(logger).setLevel(HttpLoggingInterceptor.Level.BASIC)
        .also { it.redactHeader("Authorization") }
    private val withBodies = HttpLoggingInterceptor(logger).setLevel(HttpLoggingInterceptor.Level.BODY)
        .also { it.redactHeader("Authorization") }

    override fun intercept(chain: Interceptor.Chain): Response {
        return when {
            !isVisible() -> chain.proceed(chain.request())
            includeBodies() -> withBodies.intercept(chain)
            else -> basic.intercept(chain)
        }
    }
}
