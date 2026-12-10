package com.segmentify.segmentifyandroidsdk.utils

import android.content.Context
import android.content.SharedPreferences

class ClientPreferences(context: Context) : PreferencesManager(context) {


    private val USER_NAME = "USERNAME"
    private val EMAIL = "EMAIL"
    private val USER_ID = "USER_ID"
    private val SESSION_ID = "SESSION_ID"
    private val IS_LOG_VISIBLE = "IS_LOG_VISIBLE"
    private val API_URL = "API_URL"
    private val SAVED_DATE_FOR_SESSION_MILLIS = "SAVED_DATE_FOR_SESSION_MILLIS"
    private val SESSION_KEEP_SECONDS = "SESSION_KEEP_SECONDS"
    private val PUSH_CAMPAIGN_ID = "PUSH_CAMPAIGN_ID"
    private val PUSH_CAMPAIGN_PRODUCT_ID = "PUSH_CAMPAIGN_PRODUCT_ID"
    private val USER_PROFILE_SNAPSHOT = "SEG_USER_PROFILE"
    private val MIGRATED_FROM_UNNAMED_FILE = "MIGRATED_FROM_UNNAMED_FILE"

    init {
        migrateFromTheUnnamedFile(context.getSharedPreferences("", Context.MODE_PRIVATE))
    }

    /**
     * Versions before SFY-28791 wrote to the unnamed preferences file. Copies
     * the SDK's values from it once, so user and session ids survive the
     * upgrade, and removes the personal data the SDK left there. The other
     * keys have generic names (USER_ID, API_URL, ...) that the host app may
     * use in the same file, so they stay where they are.
     */
    private fun migrateFromTheUnnamedFile(unnamed: SharedPreferences) {
        if (targetPreferences.getBoolean(MIGRATED_FROM_UNNAMED_FILE, false)) {
            return
        }
        val old = unnamed.all
        val editor = targetPreferences.edit()
        for (key in listOf(USER_ID, SESSION_ID, API_URL, PUSH_CAMPAIGN_ID, PUSH_CAMPAIGN_PRODUCT_ID)) {
            (old[key] as? String)?.let { editor.putString(key, it) }
        }
        (old[IS_LOG_VISIBLE] as? Boolean)?.let { editor.putBoolean(IS_LOG_VISIBLE, it) }
        (old[SAVED_DATE_FOR_SESSION_MILLIS] as? Long)?.let { editor.putLong(SAVED_DATE_FOR_SESSION_MILLIS, it) }
        (old[SESSION_KEEP_SECONDS] as? Int)?.let { editor.putInt(SESSION_KEEP_SECONDS, it) }
        (old[USER_PROFILE_SNAPSHOT] as? String)?.takeIf { it.isNotBlank() }?.let {
            editor.putString(USER_PROFILE_SNAPSHOT, CdpUserProfileStore.fingerprint(it))
        }
        editor.putBoolean(MIGRATED_FROM_UNNAMED_FILE, true)
        // Once, and before anything reads the ids: written now.
        editor.commit()

        unnamed.edit().remove(EMAIL).remove(USER_NAME).remove(USER_PROFILE_SNAPSHOT).commit()
    }

    fun getApiUrl(): String {
        return getString(API_URL, "") ?: ""
    }

    fun setApiUrl(apiUrl: String) {
        putString(API_URL, apiUrl)
    }

    /** Removes everything that says who the user is; see SegmentifyManager.resetIdentity. */
    fun clearIdentity() {
        for (key in listOf(USER_ID, SESSION_ID, SAVED_DATE_FOR_SESSION_MILLIS, PUSH_CAMPAIGN_ID, PUSH_CAMPAIGN_PRODUCT_ID)) {
            clearKey(key)
        }
    }

    fun getUserId(): String {
        return getString(USER_ID, "") ?: ""
    }

    fun setUserId(userId: String) {
        putString(USER_ID, userId)
    }

    fun getSessionId(): String {
        return getString(SESSION_ID, "") ?: ""
    }

    fun setSessionId(userId: String) {
        putString(SESSION_ID, userId)
    }

    fun isLogVisible(): Boolean {
        return getBooleanValue(IS_LOG_VISIBLE, false)
    }

    fun setLogVisible(isLogVisible: Boolean) {
        putBoolean(IS_LOG_VISIBLE, isLogVisible)
    }

    fun getSavedDateForSession(): Long? {
        return getLong(SAVED_DATE_FOR_SESSION_MILLIS)
    }

    fun setSavedDateforSession(date: Long) {
        putLong(SAVED_DATE_FOR_SESSION_MILLIS, date)
    }

    /**
     * Stores a new session, and with [userId] a new user, together with the
     * moment the session ends. One write: a reader on another thread sees
     * either none of it or all of it, never a session id without its end,
     * which [com.segmentify.segmentifyandroidsdk.controller.SessionWindow]
     * would take for an expired session and erase.
     */
    fun startSession(userId: String?, sessionId: String, until: Long) {
        // As it was written before, in three steps: the tests come first.
        if (userId != null) {
            setUserId(userId)
        }
        setSessionId(sessionId)
        extendSessionUntil(until)
    }
        editor.putString(SESSION_ID, sessionId).putLong(SAVED_DATE_FOR_SESSION_MILLIS, until).apply()
    }

    /** Moves the end of the session; written on every event, so not on the calling thread. */
    fun extendSessionUntil(date: Long) {
        putLongInBackground(SAVED_DATE_FOR_SESSION_MILLIS, date)
    }

    fun getSessionKeepSeconds(): Int {
        return getInt(SESSION_KEEP_SECONDS, 86400)
    }

    fun setSessionKeepSeconds(sessionKeepSeconds: Int) {
        putInt(SESSION_KEEP_SECONDS, sessionKeepSeconds)
    }

    @Deprecated("The SDK no longer stores the e-mail address; this does nothing.")
    fun setEmail(email: String) {
    }

    @Deprecated("The SDK no longer stores the username; this does nothing.")
    fun setUserName(userName: String) {
    }

    fun setPushCampaignId(instanceId: String) {
        putString(PUSH_CAMPAIGN_ID, instanceId)
    }

    fun setPushCampaignProductId(productId: String) {
        putString(PUSH_CAMPAIGN_PRODUCT_ID, productId)
    }

    fun getUserProfileSnapshot(): String? {
        val snapshot = getString(USER_PROFILE_SNAPSHOT, "")
        return if (snapshot.isNullOrBlank()) null else snapshot
    }

    fun setUserProfileSnapshot(snapshot: String) {
        putString(USER_PROFILE_SNAPSHOT, snapshot)
    }

    fun clearUserProfileSnapshot() {
        clearKey(USER_PROFILE_SNAPSHOT)
    }

}