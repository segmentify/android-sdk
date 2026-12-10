package com.segmentify.segmentifyandroidsdk

import android.content.SharedPreferences
import com.segmentify.segmentifyandroidsdk.controller.SessionWindow
import com.segmentify.segmentifyandroidsdk.utils.ClientPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * SFY-28805: the ids a key request brings are stored while the app may be
 * sending an event on another thread. That event checks whether the stored
 * session is still running, and erases a session id that has no end yet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionStartTest {

    @Test
    fun anEventThatChecksTheSessionWhileItIsBeingStoredDoesNotEraseIt() {
        val preferences = ClientPreferences(RuntimeEnvironment.getApplication())
        // What an event on another thread does, at the earliest moment it can see the new session id.
        // On the main thread a listener runs inside the write, which is that moment.
        val anEventChecksTheSession = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "SESSION_ID") {
                SessionWindow.activeSessionId(preferences)
            }
        }
        preferences.targetPreferences.registerOnSharedPreferenceChangeListener(anEventChecksTheSession)

        SessionWindow.start(preferences, "user-1", "session-1")

        assertEquals("session-1", preferences.getSessionId())
        assertEquals("user-1", preferences.getUserId())
        assertEquals("session-1", SessionWindow.activeSessionId(preferences))
        preferences.targetPreferences.unregisterOnSharedPreferenceChangeListener(anEventChecksTheSession)
    }

    @Test
    fun aNewSessionForAKnownUserKeepsTheUserId() {
        val preferences = ClientPreferences(RuntimeEnvironment.getApplication())
        SessionWindow.start(preferences, "user-1", "session-1")

        SessionWindow.start(preferences, null, "session-2")

        assertEquals("user-1", preferences.getUserId())
        assertEquals("session-2", SessionWindow.activeSessionId(preferences))
    }
}
