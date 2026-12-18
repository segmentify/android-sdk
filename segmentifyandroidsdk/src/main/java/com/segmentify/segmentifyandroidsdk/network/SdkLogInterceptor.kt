package com.segmentify.segmentifyandroidsdk.network

import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor

/**
 * Logs a request only while [isVisible] says so. Both flags are asked for
 * every request, so SegmentifyManager.logStatus takes effect at once.
 *
 * Without [includeBodies] only the request line and the response status are
 * logged: bodies carry the user's e-mail, phone and ids (SFY-28793). With
 * them, the claim token of a coupon campaign is masked: it lets anyone claim
 * the visitor's coupon (SFY-28188).
 */
internal class SdkLogInterceptor(
    private val isVisible: () -> Boolean,
    private val includeBodies: () -> Boolean = { false },
    logger: HttpLoggingInterceptor.Logger = HttpLoggingInterceptor.Logger.DEFAULT
) : Interceptor {

    // setLevel, not `level =`: the app brings its own OkHttp, and OkHttp 3 has
    // no level(Level) setter (scripts/check_okhttp3_compat.sh).
    private val redacting = object : HttpLoggingInterceptor.Logger {
        override fun log(message: String) {
            logger.log(redactClaimTokens(message))
        }
    }

    private val basic = HttpLoggingInterceptor(redacting).setLevel(HttpLoggingInterceptor.Level.BASIC)
    private val withBodies = HttpLoggingInterceptor(redacting).setLevel(HttpLoggingInterceptor.Level.BODY)

    override fun intercept(chain: Interceptor.Chain): Response {
        return when {
            !isVisible() -> chain.proceed(chain.request())
            includeBodies() -> withBodies.intercept(chain)
            else -> basic.intercept(chain)
        }
    }
}

// The closing quote may be missing: the request observer cuts long bodies, possibly inside a token.
private val CLAIM_TOKEN = Regex("(\"claimToken\"\\s*:\\s*)\"(?:[^\"\\\\]|\\\\.)*(?:\"|\\\\?$)")

/**
 * The line with the value of every JSON "claimToken" field replaced by
 * "<redacted>", also when the text ends inside the value. For the SDK's log
 * and for the bodies the request observer gets.
 */
internal fun redactClaimTokens(line: String): String =
    if (line.contains("claimToken")) line.replace(CLAIM_TOKEN, "$1\"<redacted>\"") else line

