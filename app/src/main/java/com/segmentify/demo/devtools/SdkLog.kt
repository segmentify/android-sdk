package com.segmentify.demo.devtools

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** How one SDK call ended, as far as the app was told. */
enum class SdkCallState { WAITING, ANSWERED, FAILED, SENT }

/**
 * One call the demo made to the SDK.
 *
 * [SENT] is for calls the SDK gives no callback for (basket, user and
 * interaction events): the app cannot know whether they arrived.
 */
data class SdkCall(
    val id: Long,
    val name: String,
    val detail: String,
    val startedAtMillis: Long,
    val state: SdkCallState,
    val result: String? = null,
    val tookMillis: Long? = null
)

/**
 * What the developer drawer shows: the SDK calls this app made, newest first.
 *
 * It records calls and their callbacks, not HTTP requests: the SDK has no
 * hook that lets an app see its requests, retries or response bodies.
 */
class SdkLog(private val capacity: Int = 200, private val now: () -> Long = System::currentTimeMillis) {
    private val state = MutableStateFlow<List<SdkCall>>(emptyList())
    private var nextId = 1L

    val calls: StateFlow<List<SdkCall>> = state

    /** Records a call that will be answered later; returns its id for [answered] or [failed]. */
    @Synchronized
    fun started(name: String, detail: String = ""): Long = add(name, detail, SdkCallState.WAITING)

    /** Records a call the SDK reports nothing back for. */
    @Synchronized
    fun sent(name: String, detail: String = ""): Long = add(name, detail, SdkCallState.SENT)

    fun answered(id: Long, result: String) = finish(id, SdkCallState.ANSWERED, result)

    fun failed(id: Long, error: String) = finish(id, SdkCallState.FAILED, error)

    fun clear() = state.update { emptyList() }

    private fun add(name: String, detail: String, callState: SdkCallState): Long {
        val id = nextId++
        val call = SdkCall(id, name, detail, now(), callState)
        state.update { (listOf(call) + it).take(capacity) }
        return id
    }

    /** Only a waiting call can be finished, and only once: the first answer stands. */
    private fun finish(id: Long, callState: SdkCallState, result: String) {
        val finishedAt = now()
        state.update { calls ->
            calls.map { call ->
                if (call.id == id && call.state == SdkCallState.WAITING) {
                    call.copy(state = callState, result = result, tookMillis = finishedAt - call.startedAtMillis)
                } else {
                    call
                }
            }
        }
    }
}
