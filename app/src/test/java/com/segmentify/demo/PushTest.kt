package com.segmentify.demo

import com.segmentify.demo.push.LinkTarget
import com.segmentify.demo.push.Push
import com.segmentify.demo.push.PushPermission
import com.segmentify.demo.push.linkTarget
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The push flow of the shared screen list: what is sent when, and which screen a tapped link opens. */
class PushTest {
    private val events = FakePushEvents()
    private val push = Push(events, knowsProduct = { it == "sku-1" })

    private fun notification(link: String? = null, vararg more: Pair<String, String?>) = SegmentifyPushPayload.from(
        mapOf("title" to "Back in stock", "message" to "Your size is here", "instanceId" to "push_1", "deeplink" to link) + more
    )

    @Test
    fun theSubscriptionIsSentOnceThePermissionAndTheTokenAreBothThere() {
        push.tokenIs("token-1")
        assertEquals("a token alone sends nothing", emptyList<String>(), events.sent)

        push.permissionIs(granted = true)

        assertEquals(listOf("PERMISSION_INFO token-1"), events.sent)
        assertEquals("token-1", push.registeredToken.value)
        assertEquals(PushPermission.GRANTED, push.permission.value)
    }

    @Test
    fun theOrderOfPermissionAndTokenDoesNotMatter() {
        push.permissionIs(granted = true)
        assertEquals(emptyList<String>(), events.sent)

        push.tokenIs("token-1")

        assertEquals(listOf("PERMISSION_INFO token-1"), events.sent)
    }

    @Test
    fun theSameTokenIsNotSentTwiceAndANewOneIs() {
        push.permissionIs(granted = true)
        push.tokenIs("token-1")
        push.tokenIs("token-1")
        push.permissionIs(granted = true)

        push.tokenIs("token-2")

        assertEquals(listOf("PERMISSION_INFO token-1", "PERMISSION_INFO token-2"), events.sent)
    }

    @Test
    fun withoutPermissionNothingIsSent() {
        push.permissionIs(granted = false)
        push.tokenIs("token-1")

        assertEquals(emptyList<String>(), events.sent)
        assertEquals(PushPermission.DENIED, push.permission.value)
        assertNull(push.registeredToken.value)
        assertEquals("Allow notifications first.", push.registerAgain())
    }

    @Test
    fun anEmptyTokenIsNotAToken() {
        push.permissionIs(granted = true)

        push.tokenIs(" ")

        assertNull(push.token.value)
        assertEquals("The device has no token yet.", push.registerAgain())
        assertEquals(emptyList<String>(), events.sent)
    }

    @Test
    fun theSubscriptionCanBeSentAgainForANewUser() {
        push.permissionIs(granted = true)
        push.tokenIs("token-1")
        events.sent.clear()

        push.clear()
        assertNull("start over forgets that it was sent", push.registeredToken.value)
        assertNull(push.registerAgain())

        assertEquals(listOf("PERMISSION_INFO token-1"), events.sent)
        assertEquals("token-1", push.registeredToken.value)
    }

    @Test
    fun aNotificationThatArrivesIsReportedAndKept() {
        val payload = notification()

        push.received(payload)

        assertEquals(listOf("VIEW push_1"), events.sent)
        assertEquals(payload, push.last.value)
        assertNull("arriving opens nothing", push.open.value)
    }

    @Test
    fun aTappedNotificationIsReportedAndItsCategoryLinkIsOpened() {
        push.tapped(notification("velamarket://category/Home"))

        assertEquals(listOf("CLICK push_1"), events.sent)
        assertEquals(LinkTarget.Category("Home"), push.open.value)
        assertNull(push.note.value)
    }

    @Test
    fun aLinkToAProductTheShopHasLoadedIsOpened() {
        push.tapped(notification("velamarket://product/sku-1"))

        assertEquals(LinkTarget.Product("sku-1"), push.open.value)
    }

    @Test
    fun aLinkToAProductTheShopHasNotLoadedIsNotOpenedAndSaysWhy() {
        push.tapped(notification("velamarket://product/sku-9"))

        assertEquals("the tap is reported all the same", listOf("CLICK push_1"), events.sent)
        assertNull(push.open.value)
        assertEquals(
            "The link names product sku-9, which the app has not loaded. The SDK cannot look a product up by its id.",
            push.note.value
        )
    }

    @Test
    fun aLinkTheAppDoesNotKnowIsNotOpenedAndSaysWhy() {
        push.tapped(notification("https://example.com/sale"))

        assertNull(push.open.value)
        assertNotNull(push.note.value)
        assertEquals(true, push.note.value?.startsWith("Not a link this app can open: https://example.com/sale."))
    }

    @Test
    fun aNotificationWithoutALinkOpensNothingAndSaysNothing() {
        push.tapped(notification("velamarket://category/Home"))
        push.opened()

        push.tapped(notification(null))

        assertNull(push.open.value)
        assertNull(push.note.value)
    }

    @Test
    fun aTappedButtonIsReportedWithItsIdAndItsOwnLinkIsOpened() {
        val actions = """[{"action":"a","title":"Shoes","deeplink":"velamarket://category/Clothing"},{"action":"b","title":"Home","deeplink":"velamarket://category/Home"}]"""
        val payload = notification("velamarket://category/Accessories", "sgmVersion" to "2", "actions" to actions)
        assertEquals("the fixture has two buttons", listOf("action0", "action1"), payload.buttons.map { it.actionId })

        push.tapped(payload, actionId = "action1")

        assertEquals(listOf("CLICK push_1 action1"), events.sent)
        assertEquals(LinkTarget.Category("Home"), push.open.value)
    }

    @Test
    fun theTestLinkOpensAScreenWithoutSendingAnything() {
        push.follow("velamarket://category/Home")

        assertEquals(LinkTarget.Category("Home"), push.open.value)
        assertEquals(emptyList<String>(), events.sent)

        push.opened()
        assertNull(push.open.value)
    }

    @Test
    fun linksAreReadLeniently() {
        assertEquals(LinkTarget.Product("sku-1"), linkTarget(" VelaMarket://product/sku-1 "))
        assertEquals(LinkTarget.Category("Home Decor"), linkTarget("velamarket://category/Home%20Decor/?utm=x"))
        assertNull(linkTarget("velamarket://product/"))
        assertNull(linkTarget("velamarket://basket/1"))
        assertNull(linkTarget("myapp://product/1"))
        assertNull(linkTarget(null))
    }
}
