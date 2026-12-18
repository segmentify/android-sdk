package com.segmentify.segmentifyandroidsdk.network

import com.segmentify.segmentifyandroidsdk.utils.SegmentifyLogger
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestObserver
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestRecord
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Tells the app's [SegmentifyRequestObserver] about every request, once it
 * has ended. [observer] is asked when a request ends, so setting or removing
 * one applies to requests that are already on their way, such as the key
 * request config() starts. Without one the answer passes untouched.
 *
 * Nothing the observer does can change or fail the request.
 *
 * The bodies it gets have every coupon claim token masked: a token lets
 * whoever reads it claim the visitor's coupon (SFY-28188). The SDK itself
 * still reads the answer as it came.
 */
internal class RequestObserverInterceptor(private val observer: () -> SegmentifyRequestObserver?) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val startedNanos = System.nanoTime()
        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            observer()?.let { report(it, request, startedNanos, null, null, e.toString()) }
            throw e
        }
        val observer = observer() ?: return response
        // peekBody copies: the SDK still reads the body itself.
        val body = try {
            response.peekBody(SegmentifyRequestRecord.MAX_BODY_BYTES).string()
        } catch (e: Exception) {
            null
        }
        report(observer, request, startedNanos, response.code, body, null)
        return response
    }

    private fun report(
        observer: SegmentifyRequestObserver,
        request: Request,
        startedNanos: Long,
        httpStatus: Int?,
        responseBody: String?,
        error: String?
    ) {
        try {
            observer.onRequest(
                SegmentifyRequestRecord(
                    method = request.method,
                    url = request.url.toString(),
                    requestBody = bodyOf(request)?.let(::redactClaimTokens),
                    httpStatus = httpStatus,
                    responseBody = responseBody?.let(::redactClaimTokens),
                    error = error,
                    durationMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos)
                )
            )
        } catch (e: Exception) {
            SegmentifyLogger.printErrorLog("The request observer failed: $e")
        }
    }

    private fun bodyOf(request: Request): String? {
        val body = request.body ?: return null
        return try {
            val buffer = Buffer()
            body.writeTo(buffer)
            buffer.readUtf8()
        } catch (e: Exception) {
            null
        }
    }
}
