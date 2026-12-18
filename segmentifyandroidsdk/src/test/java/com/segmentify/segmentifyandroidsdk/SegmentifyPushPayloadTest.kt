package com.segmentify.segmentifyandroidsdk

import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushAction
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushButton
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentifyPushPayloadTest {

    private fun fixture(name: String): Map<String, String> {
        val stream = javaClass.classLoader!!.getResourceAsStream("push-fixtures/$name")
        val json = JsonParser.parseString(stream.bufferedReader().use { it.readText() }).asJsonObject
        return json.entrySet()
            .filter { it.value.isJsonPrimitive }
            .associate { it.key to it.value.asString }
    }

    @Test
    fun parsesV2AndLegacyIdentically() {
        val legacy = SegmentifyPushPayload.from(fixture("legacy-android.json"))
        val v2 = SegmentifyPushPayload.from(fixture("v2-full.json"))

        assertEquals(legacy, v2.copy(sgmVersion = null, tag = null, userId = null))
        assertEquals("2", v2.sgmVersion)
        assertEquals("summer-sale", v2.tag)
        assertEquals("user-1", v2.userId)
    }

    @Test
    fun parsesLegacyKeys() {
        val payload = SegmentifyPushPayload.from(fixture("legacy-android.json"))

        assertNull(payload.sgmVersion)
        assertFalse(payload.isV2)
        assertEquals("Summer sale", payload.title)
        assertEquals("Up to 50% off", payload.message)
        assertEquals("https://cdn.example.com/sale.png", payload.image)
        assertEquals("https://cdn.example.com/logo.png", payload.icon)
        assertEquals("https://shop.example.com/sale", payload.redirectUrl)
        assertEquals("app://sale-android", payload.deeplink)
        assertEquals("ins-1", payload.instanceId)
        assertEquals("api-key", payload.apiKey)
        assertEquals("https://dc.example.com", payload.dataCenterUrl)
        assertEquals(
            listOf(SegmentifyPushAction(action = "action0", title = "Open", redirectUrl = "https://shop.example.com/open")),
            payload.actions
        )
        assertEquals(listOf("https://shop.example.com/open?_sgm_campaign=ins-1"), payload.actionUrls)
    }

    @Test
    fun v2PayloadIsMarkedAsV2() {
        assertTrue(SegmentifyPushPayload.from(fixture("v2-full.json")).isV2)
    }

    @Test
    fun unknownKeysAreIgnored() {
        val withUnknown = fixture("v2-full.json") + mapOf("futureKey" to "value")

        assertEquals(SegmentifyPushPayload.from(fixture("v2-full.json")), SegmentifyPushPayload.from(withUnknown))
    }

    @Test
    fun malformedActionsGiveEmptyList() {
        val payload = SegmentifyPushPayload.from(fixture("malformed-actions.json"))

        assertEquals(emptyList<SegmentifyPushAction>(), payload.actions)
        assertEquals(emptyList<String>(), payload.actionUrls)
        assertEquals("Summer sale", payload.title)
    }

    // SFY-24754: actionUrls[n] is the link of the n-th button, so no entry is skipped.
    @Test
    fun actionUrlsKeepTheirPositionsWithEmptyEntriesForNonUrls() {
        val payload = SegmentifyPushPayload.from(mapOf("actionUrls" to "[\"https://a.example.com\", 1, null, \"\", {\"x\":1}, \"https://b.example.com\"]"))

        assertEquals(listOf("https://a.example.com", "", "", "", "", "https://b.example.com"), payload.actionUrls)
    }

    private fun withButtons(actions: String, actionUrls: String? = null): SegmentifyPushPayload =
        SegmentifyPushPayload.from(listOfNotNull("instanceId" to "ins-1", "actions" to actions, actionUrls?.let { "actionUrls" to it }).toMap())

    @Test
    fun buttonsAreNumberedByPositionAndLeadToDeeplinkThenTrackedLinkThenRedirect() {
        val payload = withButtons(
            """[{"action":"action0","title":"View","redirectUrl":"https://shop.example.com/view","deeplink":"app://view"},""" +
                """{"action":"action1","title":"Shop Now","redirectUrl":"https://shop.example.com/shop"}]""",
            """["https://shop.example.com/view?_sgm_campaign=ins-1","https://shop.example.com/shop?_sgm_campaign=ins-1"]"""
        )

        assertEquals(
            listOf(
                SegmentifyPushButton("action0", "View", "app://view"),
                SegmentifyPushButton("action1", "Shop Now", "https://shop.example.com/shop?_sgm_campaign=ins-1")
            ),
            payload.buttons
        )
    }

    @Test
    fun aButtonWithoutTrackedLinkLeadsToItsRedirectUrl() {
        val payload = withButtons("""[{"action":"action0","title":"View","redirectUrl":"https://shop.example.com/view"}]""", """[""]""")

        assertEquals(listOf(SegmentifyPushButton("action0", "View", "https://shop.example.com/view")), payload.buttons)
    }

    // The backend drops an incomplete first button before it builds both lists,
    // so the only button sent is the panel's second one: it is shown as action0,
    // the identifier iOS gives the single button of segmentify_1.
    @Test
    fun theOnlyButtonSentIsAction0WhateverThePanelCalledIt() {
        val payload = withButtons(
            """[{"action":"action1","title":"Shop Now","redirectUrl":"https://shop.example.com/shop"}]""",
            """["https://shop.example.com/shop?_sgm_campaign=ins-1"]"""
        )

        assertEquals(listOf(SegmentifyPushButton("action0", "Shop Now", "https://shop.example.com/shop?_sgm_campaign=ins-1")), payload.buttons)
    }

    @Test
    fun atMostTwoButtonsAndAnUntitledOneIsLeftOutWithoutRenumberingTheOther() {
        val three = withButtons(
            """[{"action":"a","title":"One","redirectUrl":"https://e.com/1"},{"action":"b","title":"Two","redirectUrl":"https://e.com/2"},""" +
                """{"action":"c","title":"Three","redirectUrl":"https://e.com/3"}]"""
        )
        assertEquals(listOf("action0", "action1"), three.buttons.map { it.actionId })

        val untitledFirst = withButtons("""[{"action":"a","redirectUrl":"https://e.com/1"},{"action":"b","title":"Two","redirectUrl":"https://e.com/2"}]""")
        assertEquals(listOf(SegmentifyPushButton("action1", "Two", "https://e.com/2")), untitledFirst.buttons)
    }

    // SFY-24754: gimli does not require `action`; dropping such an item would shift the tracked links.
    @Test
    fun anActionWithoutANameKeepsItsPositionAndItsTrackedLink() {
        val payload = withButtons(
            """[{"title":"View","redirectUrl":"https://e.com/1"},{"action":"action1","title":"Shop","redirectUrl":"https://e.com/2"}]""",
            """["https://t.example.com/1","https://t.example.com/2"]"""
        )

        assertEquals(listOf("action0", "action1"), payload.actions.map { it.action })
        assertEquals(
            listOf(
                SegmentifyPushButton("action0", "View", "https://t.example.com/1"),
                SegmentifyPushButton("action1", "Shop", "https://t.example.com/2")
            ),
            payload.buttons
        )
    }

    @Test
    fun aPushWithoutActionsHasNoButtons() {
        assertEquals(emptyList<SegmentifyPushButton>(), SegmentifyPushPayload.from(mapOf("instanceId" to "ins-1")).buttons)
        assertEquals(emptyList<SegmentifyPushButton>(), withButtons("not-json").buttons)
    }

    @Test
    fun buttonIdsAreTheIosActionIdentifiers() {
        assertEquals(listOf("action0", "action1"), SegmentifyPushPayload.ACTION_IDS)
    }

    @Test
    fun missingActionsGiveEmptyList() {
        assertEquals(emptyList<SegmentifyPushAction>(), SegmentifyPushPayload.from(mapOf("title" to "Sale")).actions)
    }

    @Test
    fun emptyMapDoesNotThrow() {
        val payload = SegmentifyPushPayload.from(fixture("empty.json"))

        assertEquals("", payload.title)
        assertEquals("", payload.message)
        assertNull(payload.instanceId)
        assertNull(payload.targetUrl)
        assertNull(payload.icon)
        assertEquals(emptyList<SegmentifyPushAction>(), payload.actions)
        assertEquals(emptyList<String>(), payload.actionUrls)
    }

    @Test
    fun emptyV2ValuesAreTreatedAsMissing() {
        val payload = SegmentifyPushPayload.from(fixture("v2-minimal.json"))

        assertNull(payload.instanceId)
        assertNull(payload.deeplink)
        assertNull(payload.tag)
        assertNull(payload.targetUrl)
        assertEquals(emptyList<SegmentifyPushAction>(), payload.actions)
    }

    @Test
    fun deeplinkIsTheTargetUrl() {
        assertEquals("app://sale-android", SegmentifyPushPayload.from(fixture("v2-full.json")).targetUrl)
    }

    @Test
    fun emptyDeeplinkFallsBackToRedirectUrl() {
        val payload = SegmentifyPushPayload.from(fixture("v2-full.json") + mapOf("deeplink" to ""))

        assertEquals("https://shop.example.com/sale", payload.targetUrl)
    }
}
