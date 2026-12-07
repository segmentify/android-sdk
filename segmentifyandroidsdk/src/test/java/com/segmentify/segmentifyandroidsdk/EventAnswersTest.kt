package com.segmentify.segmentifyandroidsdk

import com.segmentify.segmentifyandroidsdk.controller.EventController
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedEventResponseModel
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SFY-28805: how answers are read after the event controller got one send
 * path. Bodies are parsed with Gson, as Retrofit hands them over.
 */
class EventAnswersTest {

    private fun body(json: String): Any = Gson().fromJson(json, Any::class.java)

    @Test
    fun aBannerGroupAnswerThatAsksForDetailsIsRecognised() {
        val answer = body("""{"statusCode":"SUCCESS","responses":[[{"type":"sendBannerDetails"}]]}""")

        assertTrue(EventController.asksForBannerDetails(answer))
    }

    @Test
    fun otherBannerGroupAnswersDoNotAskForDetails() {
        val answers = listOf(
            """{"statusCode":"SUCCESS","responses":[[{"type":"somethingElse"}]]}""",
            """{"statusCode":"SUCCESS","responses":[[]]}""",
            """{"statusCode":"SUCCESS","responses":[]}""",
            """{"statusCode":"SUCCESS"}""",
            """{"statusCode":"FAIL","responses":[[{"type":"sendBannerDetails"}]]}""",
            """{"statusCode":"SUCCESS","responses":"none"}""",
            """{"statusCode":"SUCCESS","responses":[["text"]]}""",
            """[]"""
        )

        for (json in answers) {
            assertFalse(json, EventController.asksForBannerDetails(body(json)))
        }
        assertFalse(EventController.asksForBannerDetails(null))
    }

    @Test
    fun aFacetedSearchAnswerWithoutResultsIsAnEmptyResult() {
        for (json in listOf("""{"search":[]}""", """{"search":[[]]}""", """{}""")) {
            val answer = Gson().fromJson(json, SearchFacetedEventResponseModel::class.java)

            assertNotNull(json, EventController.reformatSearchFacetedResponse(answer))
        }
    }

    @Test
    fun aFacetedSearchAnswerGivesItsFirstResult() {
        val answer = Gson().fromJson("""{"search":[[{}]]}""", SearchFacetedEventResponseModel::class.java)

        assertEquals(answer.search!![0][0], EventController.reformatSearchFacetedResponse(answer))
    }
}
