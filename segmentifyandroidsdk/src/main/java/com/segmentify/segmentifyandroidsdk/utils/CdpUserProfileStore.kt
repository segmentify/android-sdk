package com.segmentify.segmentifyandroidsdk.utils

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.model.CdpEventsPayload
import java.security.MessageDigest
import java.util.TreeMap

/**
 * Android equivalent of the web SDK's secure-user-profile-store.ts.
 *
 * Deduplicates USER_IDENTITY events: an identify is only sent when the profile
 * snapshot changed since the last successfully sent one. The last-sent snapshot
 * is persisted via [ProfileSnapshotStorage] and mirrored to an in-memory field.
 * Like the web SDK it compares sorted-key JSON, but it stores and compares a
 * SHA-256 of that JSON, so no personal data is written to disk.
 */
class CdpUserProfileStore(private val storage: ProfileSnapshotStorage) {

    interface ProfileSnapshotStorage {
        fun read(): String?
        fun write(json: String)
        fun clear()
    }

    private val gson = Gson()
    private var lastSent: String? = null
    private var inFlight: String? = null

    @Synchronized
    fun shouldSendIdentify(payload: CdpEventsPayload): Boolean {
        val incoming = canonicalize(payload)
        val baseline = storage.read() ?: lastSent

        if (incoming == baseline || incoming == inFlight) {
            return false
        }

        inFlight = incoming
        return true
    }

    @Synchronized
    fun markIdentifySent(payload: CdpEventsPayload) {
        val canonical = canonicalize(payload)
        inFlight = null
        lastSent = canonical
        storage.write(canonical)
    }

    /** Forgets what was sent: the next identify is sent whatever it holds. */
    @Synchronized
    fun reset() {
        lastSent = null
        inFlight = null
        storage.clear()
    }

    @Synchronized
    fun clearInFlightIdentify(payload: CdpEventsPayload) {
        if (inFlight == canonicalize(payload)) {
            inFlight = null
        }
    }

    /**
     * The profile as it is compared and stored: a SHA-256 of its sorted JSON,
     * so the stored value holds no personal data (SFY-28791).
     */
    private fun canonicalize(payload: CdpEventsPayload): String {
        return fingerprint(sortElement(gson.toJsonTree(payload)).toString())
    }

    private fun sortElement(element: JsonElement): JsonElement {
        return when {
            element.isJsonObject -> {
                val sorted = TreeMap<String, JsonElement>()
                for ((key, value) in element.asJsonObject.entrySet()) {
                    sorted[key] = sortElement(value)
                }
                JsonObject().apply { sorted.forEach { (k, v) -> add(k, v) } }
            }
            element.isJsonArray -> {
                JsonArray().apply { element.asJsonArray.forEach { add(sortElement(it)) } }
            }
            else -> element
        }
    }

    companion object {
        /** What is stored for a profile snapshot (SFY-28791). */
        internal fun fingerprint(canonicalJson: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(canonicalJson.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        /** Default instance backed by the SDK's private SharedPreferences. */
        val default: CdpUserProfileStore by lazy {
            CdpUserProfileStore(object : ProfileSnapshotStorage {
                override fun read(): String? =
                    SegmentifyManager.clientPreferences?.getUserProfileSnapshot()

                override fun write(json: String) {
                    SegmentifyManager.clientPreferences?.setUserProfileSnapshot(json)
                }

                override fun clear() {
                    SegmentifyManager.clientPreferences?.clearUserProfileSnapshot()
                }
            })
        }
    }
}
