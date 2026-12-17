package com.segmentify.segmentifyandroidsdk

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.segmentify.segmentifyandroidsdk.model.CdpEventsPayload
import com.segmentify.segmentifyandroidsdk.utils.CdpUserProfileStore
import com.segmentify.segmentifyandroidsdk.utils.ClientPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.TreeMap

/**
 * SFY-28791: the SDK's own preferences file, moved from the unnamed file
 * older versions shared with the host app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PreferencesMigrationTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    /** The file every version up to this one wrote to. */
    private val unnamed: SharedPreferences get() = context.getSharedPreferences("", Context.MODE_PRIVATE)

    private val sdkFile: SharedPreferences get() = context.getSharedPreferences("com.segmentify.sdk", Context.MODE_PRIVATE)

    @Before
    fun emptyFiles() {
        unnamed.edit().clear().commit()
        sdkFile.edit().clear().commit()
    }

    private fun writtenByTheOldVersion(vararg values: Pair<String, Any>) {
        val editor = unnamed.edit()
        for ((key, value) in values) {
            when (value) {
                is String -> editor.putString(key, value)
                is Long -> editor.putLong(key, value)
                is Int -> editor.putInt(key, value)
                is Boolean -> editor.putBoolean(key, value)
            }
        }
        editor.commit()
    }

    private fun allText(preferences: SharedPreferences): String = preferences.all.entries.joinToString { "${it.key}=${it.value}" }

    /** Everything the SDK may have written, in either file. */
    private fun onDisk(): String = "unnamed: " + allText(unnamed) + " | sdk: " + allText(sdkFile)

    @Test
    fun idsAndSessionWrittenByTheOldVersionAreReadAfterTheUpgrade() {
        writtenByTheOldVersion(
            "USER_ID" to "user-old",
            "SESSION_ID" to "session-old",
            "SAVED_DATE_FOR_SESSION_MILLIS" to 1_700_000_000_000L,
            "SESSION_KEEP_SECONDS" to 900,
            "API_URL" to "https://gandalf.segmentify.com",
            "IS_LOG_VISIBLE" to true
        )

        val preferences = ClientPreferences(context)

        assertEquals("user-old", preferences.getUserId())
        assertEquals("session-old", preferences.getSessionId())
        assertEquals(1_700_000_000_000L, preferences.getSavedDateForSession())
        assertEquals(900, preferences.getSessionKeepSeconds())
        assertEquals("https://gandalf.segmentify.com", preferences.getApiUrl())
        assertTrue(preferences.isLogVisible())
        assertEquals("the ids are in the SDK's own file: ${allText(sdkFile)}", "user-old", sdkFile.getString("USER_ID", null))
    }

    @Test
    fun newValuesGoToTheSdksOwnFile() {
        ClientPreferences(context).setUserId("user-new")

        assertEquals("user-new", sdkFile.getString("USER_ID", null))
        assertFalse("written to the unnamed file: ${allText(unnamed)}", unnamed.contains("USER_ID"))
    }

    @Test
    fun personalDataIsRemovedFromTheUnnamedFile() {
        writtenByTheOldVersion(
            "EMAIL" to "user@example.com",
            "USERNAME" to "jane",
            "SEG_USER_PROFILE" to "{\"email\":\"user@example.com\"}"
        )

        ClientPreferences(context)

        assertFalse("left in the unnamed file: ${allText(unnamed)}", allText(unnamed).contains("user@example.com"))
        assertFalse("left in the unnamed file: ${allText(unnamed)}", unnamed.contains("USERNAME"))
        assertFalse("copied to the SDK's file: ${allText(sdkFile)}", allText(sdkFile).contains("user@example.com"))
        assertFalse("copied to the SDK's file: ${allText(sdkFile)}", sdkFile.contains("USERNAME"))
    }

    @Test
    fun theHostAppsOwnValuesInTheUnnamedFileAreLeftAlone() {
        writtenByTheOldVersion("HOST_APP_SETTING" to "kept", "USER_ID" to "user-old")

        ClientPreferences(context)

        assertEquals("kept", unnamed.getString("HOST_APP_SETTING", null))
        assertFalse("copied a host value: ${allText(sdkFile)}", sdkFile.contains("HOST_APP_SETTING"))
    }

    @Test
    fun theMigrationRunsOnce() {
        writtenByTheOldVersion("USER_ID" to "user-old")
        ClientPreferences(context)

        writtenByTheOldVersion("USER_ID" to "written-later-by-the-host")

        assertEquals("user-old", ClientPreferences(context).getUserId())
    }

    @Test
    fun emailAndUsernameAreNotStored() {
        val preferences = ClientPreferences(context)

        @Suppress("DEPRECATION")
        preferences.setEmail("user@example.com")
        @Suppress("DEPRECATION")
        preferences.setUserName("jane")

        assertFalse(onDisk(), onDisk().contains("user@example.com"))
        assertFalse(onDisk(), onDisk().contains("jane"))
    }

    @Test
    fun clearingTheProfileSnapshotRemovesTheKey() {
        val preferences = ClientPreferences(context)
        preferences.setUserProfileSnapshot("snapshot")

        preferences.clearUserProfileSnapshot()

        assertFalse(onDisk(), sdkFile.contains("SEG_USER_PROFILE") || unnamed.contains("SEG_USER_PROFILE"))
    }

    // Profile snapshot

    private fun storeOver(preferences: ClientPreferences): CdpUserProfileStore {
        return CdpUserProfileStore(object : CdpUserProfileStore.ProfileSnapshotStorage {
            override fun read(): String? = preferences.getUserProfileSnapshot()
            override fun write(json: String) = preferences.setUserProfileSnapshot(json)
            override fun clear() = preferences.clearUserProfileSnapshot()
        })
    }

    /** The snapshot as versions before this one stored it: the sorted payload JSON. */
    private fun oldSnapshot(payload: CdpEventsPayload): String {
        fun sort(element: JsonElement): JsonElement = when {
            element.isJsonObject -> {
                val sorted = TreeMap<String, JsonElement>()
                for ((key, value) in element.asJsonObject.entrySet()) sorted[key] = sort(value)
                JsonObject().apply { sorted.forEach { (k, v) -> add(k, v) } }
            }
            element.isJsonArray -> JsonArray().apply { element.asJsonArray.forEach { add(sort(it)) } }
            else -> element
        }
        return sort(Gson().toJsonTree(payload)).toString()
    }

    @Test
    fun theStoredProfileSnapshotHoldsNoPersonalData() {
        val preferences = ClientPreferences(context)
        val store = storeOver(preferences)
        val payload = CdpEventsPayload(email = "user@example.com", phone = "+905550000000")

        assertTrue(store.shouldSendIdentify(payload))
        store.markIdentifySent(payload)

        assertFalse(onDisk(), onDisk().contains("user@example.com"))
        assertFalse(onDisk(), onDisk().contains("905550000000"))
        assertFalse("the same profile is still deduplicated", storeOver(ClientPreferences(context)).shouldSendIdentify(payload.copy()))
    }

    @Test
    fun aSnapshotStoredByTheOldVersionStillDeduplicatesAfterTheUpgrade() {
        val payload = CdpEventsPayload(email = "user@example.com")
        writtenByTheOldVersion("SEG_USER_PROFILE" to oldSnapshot(payload))

        val store = storeOver(ClientPreferences(context))

        assertFalse("identify sent again after the upgrade", store.shouldSendIdentify(payload))
        assertFalse(onDisk(), onDisk().contains("user@example.com"))
    }
}
