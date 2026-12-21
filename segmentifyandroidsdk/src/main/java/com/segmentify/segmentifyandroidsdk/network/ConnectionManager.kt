package com.segmentify.segmentifyandroidsdk.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.network.Factories.CouponFactory
import com.segmentify.segmentifyandroidsdk.network.Factories.EventFactory
import com.segmentify.segmentifyandroidsdk.network.Factories.PushFactory
import com.segmentify.segmentifyandroidsdk.network.Factories.UserSessionFactory
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyUserAgent
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * The SDK's HTTP client and Retrofit services.
 *
 * Nothing here reads the configuration when the object is created, so it can
 * be touched before SegmentifyManager.config. Each service is looked up for
 * the URL configured at the moment of the call: a service used before its URL
 * is configured fails with a [SegmentifyException], and a changed URL gets a
 * new service.
 */
object ConnectionManager {

    internal const val NOT_CONFIGURED = "SegmentifyManager.config must be called before sending events"
    internal const val PUSH_NOT_CONFIGURED = "SegmentifyManager.setPushConfig must be called before sending push events"

    /** Analytics calls give up within seconds rather than hold a connection for a minute. */
    private const val TIMEOUT_SECONDS = 15L

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            // The SDK's headers first, so that the log shows the request as it is sent.
            .addInterceptor(Interceptor { chain -> withSdkHeaders(chain) })
            .addInterceptor(RequestObserverInterceptor { SegmentifyManager.requestObserver })
            .addInterceptor(
                SdkLogInterceptor(
                    isVisible = { SegmentifyManager.clientPreferences?.isLogVisible() == true },
                    includeBodies = { SegmentifyManager.logBodies }
                )
            )
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    /**
     * The client of the coupon endpoints (SFY-28188): the same headers
     * (Origin, User-Agent), timeouts, threads and connections as [client],
     * without its log and request observer. Claim and refresh bodies carry
     * the claim token and the coupon code, which must never be logged or
     * handed on, whatever SegmentifyManager.logStatus says.
     */
    private val couponClient: OkHttpClient by lazy {
        val builder = client.newBuilder()
        builder.interceptors().clear()
        builder.networkInterceptors().clear()
        builder.addInterceptor(Interceptor { chain -> withSdkHeaders(chain) }).build()
    }

    /** Retrofit services by type and base URL. */
    private val services = ConcurrentHashMap<String, Any>()

    private fun withSdkHeaders(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val withHeaders = try {
            val builder = request.newBuilder()
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "application/json")
                .header(SegmentifyUserAgent.HEADER_NAME, SegmentifyUserAgent.current)
            SegmentifyManager.configModel.subDomain?.let { builder.addHeader("Origin", it) }
            builder.build()
        } catch (e: Exception) {
            Log.d("addHeader", "Error", e)
            request
        }
        return chain.proceed(withHeaders)
    }

    private fun <T : Any> service(baseUrl: String?, type: Class<T>, notConfigured: String, httpClient: OkHttpClient = client): T {
        if (baseUrl.isNullOrBlank()) {
            throw SegmentifyException(notConfigured)
        }
        val service = services.getOrPut(type.name + " " + baseUrl) {
            Retrofit.Builder()
                .baseUrl(baseUrl)
                .addConverterFactory(GsonConverterFactory.create())
                .client(httpClient)
                .build()
                .create(type)
        }
        return type.cast(service)
    }

    fun getUserSessionFactory(): UserSessionFactory {
        return service(SegmentifyManager.clientPreferences?.getApiUrl(), UserSessionFactory::class.java, NOT_CONFIGURED)
    }

    fun getEventFactory(): EventFactory {
        return service(SegmentifyManager.clientPreferences?.getApiUrl(), EventFactory::class.java, NOT_CONFIGURED)
    }

    /** The coupon claim endpoints, on the events' base URL; nothing of them is logged. */
    internal fun getCouponFactory(): CouponFactory {
        return service(SegmentifyManager.clientPreferences?.getApiUrl(), CouponFactory::class.java, NOT_CONFIGURED, couponClient)
    }

    internal fun getCouponClient(): OkHttpClient {
        return couponClient
    }

    fun getPushFactory(): PushFactory {
        return service(SegmentifyManager.configModel.dataCenterUrlPush, PushFactory::class.java, PUSH_NOT_CONFIGURED)
    }

    /**
     * Services follow the configured URLs on their own; this only drops the
     * ones built so far. Kept because it is public.
     */
    fun rebuildServices() {
        services.clear()
    }

    fun getSyncClient(): OkHttpClient {
        return client
    }

    fun isOnline(context: Context): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
