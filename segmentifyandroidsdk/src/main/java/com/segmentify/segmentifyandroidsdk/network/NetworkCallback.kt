package com.segmentify.segmentifyandroidsdk.network

import com.segmentify.segmentifyandroidsdk.model.BackendResponse
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyLogger
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

abstract class NetworkCallback<T> : Callback<T> {

    private val TOTAL_RETRIES = 3
    private val SUCCESS = "SUCCESS"
    private var retryCount = 0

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

        SegmentifyLogger.printErrorLog(response.message())
        if (call != null && !call.isCanceled && retryCount++ < TOTAL_RETRIES) {
            SegmentifyLogger.printErrorLog(": Retrying... ($retryCount out of $TOTAL_RETRIES)")
            retry(call)
        } else {
            // The error body says why (e.g. gimli's reason for a 400/401); push callbacks show it to the app.
            val errorBody = try { response.errorBody()?.string() } catch (e: Exception) { null }
            val reason = if (errorBody.isNullOrBlank()) "" else ": $errorBody"
            giveUp(SegmentifyException("Server answered with HTTP " + response.code() + reason, response.code()))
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
        giveUp(SegmentifyException("Request failed: " + t.message, null, t))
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

    private fun retry(call: Call<T>) {
        call.clone().enqueue(this)
    }

}
