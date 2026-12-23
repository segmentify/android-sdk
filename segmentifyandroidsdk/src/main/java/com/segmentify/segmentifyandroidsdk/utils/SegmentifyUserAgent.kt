package com.segmentify.segmentifyandroidsdk.utils

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.segmentify.segmentifyandroidsdk.BuildConfig

/**
 * The `User-Agent` header of every request the SDK sends:
 *
 *     SegmentifySDK/<sdkVersion> (android; Android <osVersion>; <model>) <appId>/<appVersion>
 *
 * The backend reads the device and operating system from it (SFY-28912), so the
 * format is a contract shared with the iOS and React Native SDKs.
 */
internal object SegmentifyUserAgent {
    const val HEADER_NAME = "User-Agent"

    /** The header for this device; [init] adds the host app. */
    @Volatile
    var current: String = make(BuildConfig.SDK_VERSION, Build.VERSION.RELEASE, Build.MODEL, null, null)
        private set

    /** Adds the host app's id and version to [current]. */
    fun init(context: Context) {
        val appId = context.packageName
        val appVersion = try {
            val packageManager = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(appId, PackageManager.PackageInfoFlags.of(0)).versionName
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(appId, 0).versionName
            }
        } catch (e: Exception) {
            null
        }
        current = make(BuildConfig.SDK_VERSION, Build.VERSION.RELEASE, Build.MODEL, appId, appVersion)
    }

    fun make(sdkVersion: String?, osVersion: String?, model: String?, appId: String?, appVersion: String?): String {
        val device = StringBuilder("android; Android ")
            .append(version(osVersion).cap(MAX_OS_VERSION_LENGTH).ifEmpty { UNKNOWN })
        text(model).cap(MAX_MODEL_LENGTH).takeIf { it.isNotEmpty() }?.let { device.append("; ").append(it) }

        val header = StringBuilder("SegmentifySDK/").append(version(sdkVersion).ifEmpty { UNKNOWN })
            .append(" (").append(device).append(")")

        token(appId).cap(MAX_APP_ID_LENGTH).takeIf { it.isNotEmpty() }?.let { id ->
            header.append(' ').append(id)
            version(appVersion).cap(MAX_APP_VERSION_LENGTH).takeIf { it.isNotEmpty() }?.let { header.append('/').append(it) }
        }
        return header.toString()
    }

    private const val UNKNOWN = "unknown"
    private const val MAX_MODEL_LENGTH = 50
    private const val MAX_APP_ID_LENGTH = 100
    private const val MAX_APP_VERSION_LENGTH = 24
    private const val MAX_OS_VERSION_LENGTH = 16

    /** Printable ASCII without the characters that delimit the parts of the header. */
    private fun text(value: String?): String =
        value.orEmpty().filter { it.code in 0x20..0x7E && it !in ";()" }.trim()

    /** [text] without spaces and slashes, for the app id, which is a single token. */
    private fun token(value: String?): String = text(value).filter { it != ' ' && it != '/' }

    /** [text] as a single token for a version: no slashes, spaces become `_`. */
    private fun version(value: String?): String = text(value).replace("/", "").replace(Regex(" +"), "_")

    private fun String.cap(length: Int): String = take(length).trim()
}
