package com.segmentify.segmentifyandroidsdk.network

import com.segmentify.segmentifyandroidsdk.model.BackendResponse
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyLogger
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

abstract class NetworkCallback<T> : Callback<T> {

    private val SUCCESS = "SUCCESS"
    private var retryCount = 0

    /** Runs a retry after a delay in milliseconds. Replaced in tests. */
    internal var schedule: (delayMillis: Long, retry: () -> Unit) -> Unit = { delayMillis, retry ->
        retryExecutor.schedule(retry, delayMillis, TimeUnit.MILLISECONDS)
    }

    override fun onResponse(call: Call<T>?, response: Response<T>?) {
        if (response == null) {
            giveUp(SegmentifyException("Request ended without a response"))
            return
        }

        if (response.isSuccessful) {
            val body = response.body()
            val refusal = refusalOf(body)
            if (refusal != null) {
                // The backend answers 200 even when it refuses an event; asking again
                // would get the same answer, so this is not retried.
                giveUp(SegmentifyException("The backend refused the request: $refusal", response.code(), null, refusal))
            } else if (body != null) {
                onSuccess(body)
            } else {
                onEmptySuccess(SegmentifyException("Request successful but body is null", response.code()))
            }
            return
        }

        val error = SegmentifyException("Server answered with HTTP " + response.code(), response.code())
        if (!isWorthAskingAgain(response.code()) || !retryLater(call, error)) {
            giveUp(error)
        }
    }

    abstract fun onSuccess(response:T)

    /** Called once when the request ends without a usable response and will not be retried. */
    open fun onGiveUp() {
    }

    /**
     * A 2xx answer without a body. A give-up by default; override where the
     * request needs no body to count as done.
     */
    open fun onEmptySuccess(error: SegmentifyException) {
        giveUp(error)
    }

    /** Same moment as [onGiveUp], with the reason. Calls [onGiveUp] by default. */
    open fun onGiveUp(error: SegmentifyException) {
        onGiveUp()
    }

    override fun onFailure(call: Call<T>, t: Throwable) {
        // An IOException means the request did not get an answer: no connection,
        // a timeout. Anything else is a fault in handling the answer, and asking
        // again would end the same way.
        val error = SegmentifyException("Request failed: " + t.message, null, t)
        if (t !is IOException || !retryLater(call, error)) {
            giveUp(error)
        }
    }

    /**
     * The server could not handle the request right now: its own errors (5xx),
     * a timeout (408) or too many requests (429). Any other 4xx says the
     * request itself is wrong, and the same request would be refused again.
     */
    private fun isWorthAskingAgain(httpStatus: Int): Boolean =
        httpStatus >= 500 || httpStatus == 408 || httpStatus == 429

    /**
     * Schedules the next retry. False when there is none left, or the call was
     * canceled. [error] is what the request ends with if the retry cannot start.
     */
    private fun retryLater(call: Call<T>?, error: SegmentifyException): Boolean {
        if (call == null || call.isCanceled || retryCount >= retryDelaysMillis.size) {
            return false
        }
        val delayMillis = retryDelaysMillis[retryCount]
        retryCount++
        SegmentifyLogger.printErrorLog("Retrying in $delayMillis ms ($retryCount out of ${retryDelaysMillis.size})")
        schedule(delayMillis) { retry(call, error) }
        return true
    }

    /** The backend's statusCode when it is present and not SUCCESS. */
    private fun refusalOf(body: Any?): String? {
        val statusCode = when (body) {
            is BackendResponse -> body.statusCode
            is Map<*, *> -> body["statusCode"] as? String
            else -> null
        }
        return if (statusCode == null || statusCode == SUCCESS) null else statusCode
    }

    private fun giveUp(error: SegmentifyException) {
        SegmentifyLogger.printErrorLog(error.message.toString())
        onGiveUp(error)
    }

    /**
     * Sends the request again. When it was canceled during the wait, or cannot
     * be started, the request ends here: nothing else would report it.
     */
    private fun retry(call: Call<T>, error: SegmentifyException) {
        if (call.isCanceled) {
            giveUp(error)
            return
        }
        try {
            call.clone().enqueue(this)
        } catch (e: RuntimeException) {
            giveUp(error)
        }
    }

    internal companion object {
        /**
         * How long to wait before each retry; its size is the number of retries.
         * The waits grow so that a server in trouble is not asked again at once.
         */
        internal var retryDelaysMillis: List<Long> = listOf(500L, 1_500L, 4_500L)

        /** One daemon thread for all waits; the retry itself runs on the HTTP client's threads. */
        private val retryExecutor: ScheduledExecutorService by lazy {
            Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "segmentify-retry").apply { isDaemon = true }
            }
        }
    }

}