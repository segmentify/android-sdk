package com.segmentify.segmentifyandroidsdk.utils

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson

/**
 * The SDK's preferences file. Writes are applied in the background, so none
 * of them blocks the calling thread.
 */
abstract class PreferencesManager(targetContext: Context) {
    private val emptyString = ""
    private val preferenceName: String = FILE_NAME
    protected val targetPreferences: SharedPreferences = targetContext.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
    private val gson = Gson()

    companion object {
        /** Before SFY-28791 the SDK wrote to the unnamed file, which the host app can share. */
        internal const val FILE_NAME = "com.segmentify.sdk"
    }

    fun clearKey(key: String) {
        targetPreferences.edit().remove(key).apply()
    }

    fun getBooleanValue(key: String): Boolean {
        return targetPreferences.getBoolean(key, false)
    }

    fun getBooleanValue(key: String, defaultValue: Boolean): Boolean {
        return targetPreferences.getBoolean(key, defaultValue)
    }

    fun getFloat(key: String): Float {
        return targetPreferences.getFloat(key, 0f)
    }

    fun getInt(key: String): Int {
        return targetPreferences.getInt(key, 0)
    }

    fun getInt(key: String, defaultValue: Int): Int {
        return targetPreferences.getInt(key, defaultValue)
    }

    fun getLong(key: String): Long {
        return targetPreferences.getLong(key, 0)
    }

    fun getPreferenceName(): String {
        return preferenceName
    }

    fun getString(key: String): String? {
        return getString(key, emptyString)
    }

    fun getString(key: String, defaultValue: String): String? {
        return targetPreferences.getString(key, defaultValue)
    }

    /** Returns true: the value is applied in memory at once and written in the background. */
    fun putBoolean(key: String, value: Boolean): Boolean {
        targetPreferences.edit().putBoolean(key, value).apply()
        return true
    }

    /** Returns true: the value is applied in memory at once and written in the background. */
    fun putFloat(key: String, targetValue: Float): Boolean {
        targetPreferences.edit().putFloat(key, targetValue).apply()
        return true
    }

    /** Returns true: the value is applied in memory at once and written in the background. */
    fun putInt(key: String, targetValue: Int): Boolean {
        targetPreferences.edit().putInt(key, targetValue).apply()
        return true
    }

    /** Returns true: the value is applied in memory at once and written in the background. */
    fun putLong(key: String, targetValue: Long): Boolean {
        targetPreferences.edit().putLong(key, targetValue).apply()
        return true
    }

    /** Same as [putLong]; kept for callers that write on every event. */
    fun putLongInBackground(key: String, targetValue: Long) {
        putLong(key, targetValue)
    }

    fun putObject(key: String, targetObject: Any) {
        putString(key, gson.toJson(targetObject))
    }

    fun putString(keys: Array<String>, values: Array<String>) {
        val targetEditor = targetPreferences.edit()
        var counter = 0
        for (key in keys) {
            targetEditor.putString(key, values[counter++])
        }
        targetEditor.apply()
    }

    fun putString(key: String, value: String?) {
        val targetEditor = targetPreferences.edit()
        targetEditor.putString(key, value)
        targetEditor.apply()
    }


}