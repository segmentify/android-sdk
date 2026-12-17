package com.segmentify.segmentifyandroidsdk

import com.google.gson.Gson
import com.segmentify.segmentifyandroidsdk.controller.RecommendationResponseParser
import com.segmentify.segmentifyandroidsdk.model.EventResponseModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SFY-28803: the response fixtures of docs/contract.md stay readable by this
 * SDK, so the contract and the code cannot drift apart unnoticed.
 */
class ContractFixturesTest {

    private fun fixture(name: String): EventResponseModel {
        val stream = javaClass.classLoader!!.getResourceAsStream("contract/$name.json")
            ?: throw AssertionError("missing fixture contract/$name.json")
        return stream.reader().use { Gson().fromJson(it, EventResponseModel::class.java) }
    }

    @Test
    fun theSuccessFixtureGivesItsRecommendation() {
        val response = fixture("add-events-success")

        val recommendations = RecommendationResponseParser.parse(response) { _, _ -> }

        assertEquals("SUCCESS", response.statusCode)
        assertEquals(1, recommendations.size)
        assertEquals("scn_contract_1", recommendations[0].instanceId)
        val productIds = recommendations[0].products!!.map { it.productId }.toSet()
        assertTrue("$productIds", productIds.containsAll(listOf("s1", "p1")))
    }

    @Test
    fun theRejectedFixtureCarriesOnlyItsStatusCode() {
        val response = fixture("add-events-rejected")

        assertEquals("NO_USERID", response.statusCode)
        assertTrue(RecommendationResponseParser.parse(response) { _, _ -> }.isEmpty())
    }
}
